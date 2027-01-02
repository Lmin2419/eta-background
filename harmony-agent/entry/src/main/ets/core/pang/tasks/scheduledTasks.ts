// Ported from data/model/ScheduledTaskModels.kt and agent/scheduler/ @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { notificationFailure,permissionNotice } from './taskNotificationAccess';
import { networkName,readableNetwork,wifiFailure,wifiNotice,WifiUnavailable } from './wifiSchedule';
import { Schedule, defaultSchedule, nextRun, shouldRun, checkChain } from './schedule';
import { ProfileStorage } from '../../profiles';
import { RunControl } from '../../types';
import { ReasoningEffort } from '../../eta/protocol/providerTypes';
import { RunReport, RunTask, ScheduleHost } from './taskRun';
export { textTaskRunner } from './taskRun';

// ScheduledTaskRepository.finishRun trims each task's run log independently.
const RUN_HISTORY=100;
const MAX_CONSECUTIVE_FAILURES=5;
export interface TaskDraft {
  id:string;name:string;prompt:string;schedule:Schedule;enabled:boolean;
  profileId:string;model:string;then:string;remind:boolean;timeout:number;
  delivery?:'always'|'on_change'|'silent';session?:'isolated'|'dedicated';
  progress?:boolean;webTools?:boolean;mcpTools?:boolean;
  followDefault?:boolean;effort?:ReasoningEffort;
}
export interface TaskRecord {
  duration?:number;catchUp?:boolean;conversationId?:string;outcome?:'deliver'|'no_change';model?:string;
  at:number;source:'manual'|'timer'|'chain'|'wifi';status:'running'|'completed'|'failed'|'stopped'|'skipped';summary:string;output?:string;
}
/** Android archives the answer separately from the short timeline / chain
 * summary. Preserve the full response locally even for a single task. */
function taskSummary(output:string):string{
  const plain=output.replace(/```[\s\S]*?```/g,' ').replace(/[#>*`]+/g,' ').replace(/\s+/g,' ').trim();
  return plain.slice(0,220).replace(/[\ud800-\udbff]$/,'')||'已完成执行';
}
export interface ScheduledTask extends TaskDraft{
  memo?:string;dedicatedId?:string;lastWifiAt?:number;
  next:number|null;alarm?:number;failures:number;autoPaused?:boolean;history:TaskRecord[];
}
export interface AlarmPort{
  publish(when:number,title:string,userAction:boolean):Promise<number>;
  cancel(id:number):Promise<void>;
}
export interface ScheduleSnapshot {readFailures?:number;notificationsOff?:boolean;progress?:string;tasks:ScheduledTask[];loaded:boolean;error:string;active:string;}
export function emptyTasks():ScheduleSnapshot{return {tasks:[],loaded:false,error:'',active:''};}
export function newTask(now=Date.now()):TaskDraft{
  return {id:'',name:'',prompt:'',schedule:defaultSchedule(now),enabled:true,profileId:'',model:'',then:'',remind:false,timeout:300,delivery:'always',session:'isolated'};
}
function copy<T>(value:T):T{return JSON.parse(JSON.stringify(value));}
// The RDB stores the full list as a document. Validate every record before
// reconciling an interrupted run, starting a timer or requesting a Wi-Fi event.
// Preferences added after the first version of the document are optional.
function validateTask(task:ScheduledTask):void{
  if(!task||[task.id,task.name,task.prompt,task.model,task.profileId].some(value=>typeof value!=='string'||!value.trim())||
    typeof task.then!=='string'||typeof task.enabled!=='boolean'||typeof task.remind!=='boolean'||
    !Number.isSafeInteger(task.failures)||task.failures<0||!Number.isInteger(task.timeout)||task.timeout<30||task.timeout>1800||
    task.next!==null&&!Number.isSafeInteger(task.next)||task.alarm!==undefined&&(!Number.isSafeInteger(task.alarm)||task.alarm<0))
    throw Error('Invalid scheduled task');
  const plan=task.schedule;
  if(!plan||typeof plan.quiet!=='boolean'||typeof plan.catchUp!=='boolean'||!Array.isArray(plan.days)||
    !Number.isFinite(plan.once)||typeof plan.cron!=='string'||plan.kind==='wifi'&&task.next!==null||
    [plan.charging,task.webTools,task.mcpTools,task.progress,task.followDefault,task.autoPaused].some(value=>value!==undefined&&typeof value!=='boolean')||
    [task.dedicatedId,task.memo,plan.ssid].some(value=>value!==undefined&&typeof value!=='string')||
    task.lastWifiAt!==undefined&&!Number.isSafeInteger(task.lastWifiAt)||
    task.delivery!==undefined&&!['always','on_change','silent'].includes(task.delivery)||
    task.session!==undefined&&!['isolated','dedicated'].includes(task.session))
    throw Error('Invalid scheduled settings');
  if(!Array.isArray(task.history)||task.history.some(row=>!row||!Number.isSafeInteger(row.at)||typeof row.summary!=='string'||
    !['completed','failed','running','stopped','skipped'].includes(row.status)||!['manual','timer','chain','wifi'].includes(row.source)||
    [row.output,row.conversationId,row.model].some(value=>value!==undefined&&typeof value!=='string')))
    throw Error('Invalid scheduled history');
}
export class ScheduledTasks {
  private state=emptyTasks();
  private listeners=new Set<()=>void>();
  private queue:Promise<void>=Promise.resolve();
  private visible=false;
  private tipSeen=false;
  private timer:ReturnType<typeof setTimeout>|undefined;
  private stopRun:(()=>void)|undefined;
  private unlisten?:()=>void;
  private wifiSubscription=0;
  constructor(private storage:ProfileStorage,private uuid:()=>string,private runText:RunTask,
    private alarm?:AlarmPort,private now:()=>number=Date.now,private host:ScheduleHost={}){}
  /** Linux Previewer mocks resourceManager.getStringSync. Preview labels are
   * injected only by the preview host and never persisted as settings. */
  sampleText(key:string):string{return this.host.labels?.[key]||'';}
  private warning(stage:string,message:string):void{
    this.host.log?.('scheduled.'+stage);
    this.state.error=message;this.changed();
  }
  async currentWifi():Promise<string>{
    try{
      return readableNetwork(await this.host.wifi?.());
    }catch(cause){
      const reason=wifiFailure(cause);
      this.host.log?.('scheduled.wifi.read.'+reason);
      throw Error(wifiNotice(reason));
    }
  }
  private listenWifi():void{
    if(!this.visible||!this.state.loaded||!this.state.tasks.some(t=>t.enabled&&t.schedule.kind==='wifi'&&networkName(t.schedule.ssid))){
      this.wifiSubscription++;
      const off=this.unlisten;this.unlisten=undefined;
      try{off?.();}catch(_){this.host.log?.('scheduled.wifi.unsubscribe');}
      return;
    }
    if(this.unlisten||!this.host.listen)return;
    const generation=++this.wifiSubscription;
    const failed=(reason:WifiUnavailable='failed')=>{
      if(generation===this.wifiSubscription)this.warning('wifi.listen.'+reason,wifiNotice(reason));
    };
    try{
      this.unlisten=this.host.listen(ssid=>{
        if(generation!==this.wifiSubscription)return;
        void this.wifiConnected(ssid).catch(()=>this.warning('wifi.trigger','任务保存失败，未继续执行'));
      },failed);
    }catch(cause){failed(wifiFailure(cause));}
  }
  async wifiConnected(ssid:string):Promise<void>{
    if(!ssid||!this.visible)return;
    const matches=this.state.tasks.filter(t=>t.enabled&&t.schedule.kind==='wifi'&&networkName(t.schedule.ssid)===ssid);
    for(const t of matches)await this.run(t.id,'wifi','',1,ssid);
  }
  get running():boolean{return !!this.state.active;}
  snapshot():ScheduleSnapshot{return copy(this.state);}
  observe(fn:()=>void):()=>void{this.listeners.add(fn);fn();return ()=>{this.listeners.delete(fn);};}
  private changed():void{for(const fn of this.listeners)fn();}
  private serial<T>(work:()=>Promise<T>):Promise<T>{
    const pending=this.queue.then(work);
    this.queue=pending.then(()=>{},()=>{});
    return pending;
  }
  private async write(tasks:ScheduledTask[]):Promise<void>{
    await this.storage.write(JSON.stringify(tasks));
    this.state.tasks=tasks;this.changed();this.arm();
  }
  load():Promise<void>{
    return this.serial(async()=>{
      if(this.state.active)return;
      let stage='read';
      try{
        const intro=this.host.prepareIntro?.().catch(()=>this.host.log?.('scheduled.visit.read'));
        const raw=await this.storage.read();
        await intro;
        if(typeof raw!=='string')throw Error('Missing schedule data');
        stage='decode';
        const tasks:ScheduledTask[]=raw?JSON.parse(raw):[];
        if(!Array.isArray(tasks))throw Error('Invalid task list');
        for(const task of tasks)validateTask(task);
        if(new Set(tasks.map(task=>task.id)).size!==tasks.length)throw Error('Duplicate scheduled task');
        checkChain(tasks);
        const now=this.now();
        let changed=false;
        for(const task of tasks){
          // Older documents inferred the message from a counter. Preserve it for
          // those paused plans, but track the reason independently from now on.
          if(task.autoPaused===undefined)task.autoPaused=!task.enabled&&task.failures>=MAX_CONSECUTIVE_FAILURES;
          // Apply the same calendar and trigger checks as the editor, but never
          // replace a saved deadline that is eligible for catch-up.
          const next=nextRun(task.schedule,now);
          if(task.enabled&&task.next===null&&task.schedule.kind!=='wifi'){
            task.next=next;
            if(next===null&&task.schedule.kind==='once')task.enabled=false;
            changed=changed||next!==null||!task.enabled;
          }
          for(const row of task.history)if(row.status==='running'){
            row.status='failed';row.summary=row.summary.trim()||'上次运行被中断，未重复执行';
            row.duration=Math.max(0,now-row.at);changed=true;
          }
        }
        stage='reconcile';
        if(changed)await this.storage.write(JSON.stringify(tasks));
        this.state={...emptyTasks(),tasks,loaded:true,notificationsOff:this.state.notificationsOff};
        this.changed();this.arm();
      }catch(_){
        this.state={...emptyTasks(),readFailures:(this.state.readFailures||0)+1,notificationsOff:this.state.notificationsOff};
        this.arm();
        this.warning('load.'+stage,'任务记录加载失败，请重新启动');
      }
    });
  }
  firstVisit():boolean{
    if(this.tipSeen)return false;
    this.tipSeen=true;
    try{
      return this.host.firstVisit?.()??true;
    }catch(_){this.host.log?.('scheduled.visit.read');return true;}
  }
  private healthGeneration=0;
  async checkHealth():Promise<void>{
    if(!this.host.checkNotifications){this.refreshHealth();return;}
    const generation=++this.healthGeneration;
    let enabled:boolean|undefined;
    try{enabled=await this.host.checkNotifications();}catch(_){enabled=undefined;}
    if(this.healthGeneration===generation)this.updateHealth(enabled);
  }
  refreshHealth():void{
    if(!this.host.notificationsEnabled)return;
    this.healthGeneration++;
    try{this.updateHealth(this.host.notificationsEnabled());}catch(_){this.updateHealth(undefined);}
  }
  private updateHealth(enabled:boolean|undefined):void{
    try{
      if(typeof enabled!=='boolean')throw Error('unavailable');
      const off=!enabled;
      if(this.state.error==='NOTIFICATION_CHECK'||(enabled&&this.state.error===permissionNotice)){
        this.state.error='';this.state.notificationsOff=off;this.changed();
      }else if(this.state.notificationsOff!==off){this.state.notificationsOff=off;this.changed();}
    }catch(_){
      if(!this.state.error)this.warning('notification.check','NOTIFICATION_CHECK');
      else this.host.log?.('scheduled.notification.check');
    }
  }
  async openNotifications():Promise<void>{
    if(!this.host.openNotifications)return;
    try{await this.host.openNotifications();await this.checkHealth();}
    catch(error){this.warning('notification.settings',notificationFailure(error));}
  }
  foreground(visible:boolean):void{
    this.visible=visible;
    if(!visible){this.healthGeneration++;this.stop();}else void this.checkHealth();
    this.arm();
  }
  private arm():void{
    clearTimeout(this.timer);this.listenWifi();
    if(!this.visible||!this.state.loaded||this.state.active)return;
    let due=Infinity;
    for(const task of this.state.tasks)if(task.enabled&&task.next!==null)due=Math.min(due,task.next);
    if(!Number.isFinite(due))return;
    this.timer=setTimeout(()=>{void this.checkDue().catch(()=>{this.warning('due','任务保存失败，未继续执行');});},
      Math.max(100,Math.min(60000,due-this.now())));
  }
  async checkDue():Promise<void>{
    if(!this.visible||this.state.active)return;
    const due=this.state.tasks.find(t=>t.enabled&&t.next!==null&&t.next<=this.now());
    if(due)await this.run(due.id,'timer');else this.arm();
  }
  private async cancelAlarm(id?:number):Promise<void>{
    if(id===undefined)return;
    try{await this.alarm?.cancel(id);}
    catch(_){this.warning('cancelAlarm','未能撤销旧系统提醒，请检查系统通知');}
  }
  private async publish(task:ScheduledTask,userAction:boolean):Promise<number|undefined>{
    if(!task.remind||!task.enabled||!task.next)return undefined;
    if(!this.alarm)throw Error('此环境不支持系统提醒');
    return this.alarm.publish(task.next,task.name,userAction);
  }
  async toggle(id:string,enabled:boolean):Promise<void>{
    const current=this.state.tasks.find(t=>t.id===id);
    if(!current)throw Error('任务已删除');
    await this.save({...current,enabled});
  }
  save(input:TaskDraft):Promise<string>{
    const draft=copy(input);
    return this.serial(async()=>{
      if(!this.state.loaded)throw Error('任务未加载');
      const rows=this.snapshot().tasks,old=rows.find(t=>t.id===draft.id);
      if(draft.id&&!old)throw Error('任务已被删除');
      if(old&&this.state.active===old.id)throw Error('请先停止任务');
      draft.name=draft.name.trim();draft.prompt=draft.prompt.trim();
      if(!draft.name||draft.name.length>80||!draft.prompt||draft.prompt.length>8000)throw Error('请填写任务名称与指令');
      if(!draft.model||!draft.profileId)throw Error('请先在模型提供商设置中添加并启用模型');
      if(!Number.isInteger(draft.timeout)||draft.timeout<30||draft.timeout>1800)throw Error('最长运行时间为 30 至 1800 秒');
      const next=nextRun(draft.schedule,this.now());
      if(!next&&draft.enabled&&draft.schedule.kind!=='wifi')throw Error('没有未来的执行时间，请检查日期与免打扰时段');
      if(draft.schedule.kind==='wifi')draft.remind=false;
      else{delete draft.schedule.ssid;delete draft.schedule.cooldown;}
      const item:ScheduledTask={...draft,memo:old?.memo,dedicatedId:old?.dedicatedId,
        lastWifiAt:old?.schedule.ssid===draft.schedule.ssid?old?.lastWifiAt:undefined,id:old?.id||this.uuid(),next:draft.enabled?next:null,history:old?.history||[],
        failures:draft.enabled?0:old?.failures??0,autoPaused:!draft.enabled&&old?.autoPaused===true,alarm:undefined};
      const tasks=old?rows.map(t=>t.id===old.id?item:t):[...rows,item];
      checkChain(tasks);
      this.state.error='';
      try{item.alarm=await this.publish(item,true);}catch(e){this.host.log?.('scheduled.alarm.publish');throw e;}
      if(item.enabled&&(item.delivery!=='silent'||item.progress)&&this.host.permission&&item.alarm===undefined&&(!old||old.delivery!==item.delivery||old.progress!==item.progress||!old.enabled&&item.enabled)){
        const userAction=(!!item.progress&&!old?.progress)||
          (old?.delivery==='silent'&&item.delivery!=='silent');
        try{
          const granted=await this.host.permission(userAction);
          // The list already displays the disabled-notifications row after a
          // passive check. Keep the explicit refusal visible after saving.
          if(!granted&&(userAction||!this.host.notificationsEnabled))this.warning('notification.disabled',permissionNotice);
        }catch(error){this.warning('notification.request',notificationFailure(error));}
        await this.checkHealth();
      }
      try{await this.write(tasks);}catch(_){this.host.log?.('scheduled.save');await this.cancelAlarm(item.alarm);throw Error('任务保存失败');}
      await this.cancelAlarm(old?.alarm);
      return item.id;
    });
  }
  clearMemo(id:string):Promise<void>{
    return this.serial(async()=>{
      const tasks=this.snapshot().tasks,t=tasks.find(t=>t.id===id);
      if(!t)throw Error('任务已删除');
      if(this.state.active===id)throw Error('请先停止任务');
      t.memo='';
      try{await this.write(tasks);}
      catch(_){this.host.log?.('scheduled.memo.clear');throw Error('任务保存失败');}
    });
  }
  async stopAndRemove(id:string):Promise<void>{
    if(this.state.active===id){
      await new Promise<void>(resolve=>{
        const complete=()=>{
          if(this.state.active===id)return;
          this.listeners.delete(complete);resolve();
        };
        this.listeners.add(complete);this.stop();
      });
    }
    try{await this.remove(id);}
    catch(e){this.host.log?.('scheduled.remove');throw e;}
  }
  remove(id:string):Promise<void>{
    return this.serial(async()=>{
      const old=this.state.tasks.find(t=>t.id===id);if(!old)return;
      if(this.state.active===id)throw Error('请先停止运行');
      await this.write(this.state.tasks.filter(t=>t.id!==id).map(t=>t.then===id?{...t,then:''}:t));
      await this.cancelAlarm(old.alarm);
    });
  }
  stop():void{this.stopRun?.();}
  async run(id:string,source:TaskRecord['source']='manual',previous='',depth=1,ssid='',started?:()=>void):Promise<void>{
    if(depth>5)throw Error('任务链超过限制');
    let stopRequested=false;
    const task=await this.serial(async()=>{
      if(!this.visible||this.state.active)return;
      const tasks=this.snapshot().tasks,t=tasks.find(t=>t.id===id),now=this.now();
      if(!t||source!=='manual'&&!t.enabled)return;
      if(source==='timer'&&(t.next===null||t.next>now))return;
      if(source==='wifi'){
        if(!ssid||t.schedule.kind!=='wifi'||networkName(t.schedule.ssid)!==ssid)return;
        if(t.lastWifiAt!==undefined&&now-t.lastWifiAt<(t.schedule.cooldown??30)*60000)return;
      }
      let charging=true,unknownPower=false;
      if(source!=='manual'&&t.schedule.charging){
        try{
          const value=this.host.charging?.();
          if(typeof value!=='boolean')throw Error('unavailable');
          charging=value;
        }catch(_){this.host.log?.('scheduled.charging.read');charging=false;unknownPower=true;}
      }
      const skip=!charging||source==='timer'&&!shouldRun(t.schedule,t.next!,now)||source==='wifi'&&!shouldRun(t.schedule,now,now);
      if(source==='wifi'&&!skip)t.lastWifiAt=now;
      const record:TaskRecord={at:now,source,status:skip?'skipped':'running',summary:unknownPower?'CHARGE_UNKNOWN':!charging?'未在充电，已跳过本次运行':skip?'错过补跑窗口或处于免打扰时段':''};
      if(source==='timer'&&t.next!==null&&now-t.next>120000&&!skip)record.catchUp=true;
      t.history=[record,...t.history].slice(0,RUN_HISTORY);
      let missing=false;
      if(source==='timer'){
        t.next=nextRun(t.schedule,now);t.enabled=t.next!==null;t.alarm=undefined;
        try{t.alarm=await this.publish(t,false);}catch(_){missing=true;}
      }
      try{await this.write(tasks);}catch(e){if(source==='timer')await this.cancelAlarm(t.alarm);throw e;}
      if(missing){this.warning('alarm.reschedule','下次系统提醒设置失败，请检查通知权限');}
      if(skip)return;
      // Publish the cancellation hook before notifying observers. A user may
      // remove the task while its running record is committed but before the
      // transport is constructed.
      this.stopRun=()=>{stopRequested=true;};
      this.state.active=id;this.changed();this.arm();return t;
    });
    if(!task)return;
    const control=new RunControl();let abort=()=>{},timedOut=false,stopped=false;
    const stop=new Promise<never>((_,reject)=>{
      this.stopRun=()=>{stopped=true;control.stop();abort();reject(Error('已停止'));};
    });
    const timeout=setTimeout(()=>{timedOut=true;this.stop();},task.timeout*1000);
    const report:RunReport={progress:text=>{
      if(this.state.active!==id||stopped||this.stopRun===undefined||this.state.progress===text)return;
      this.state.progress=text;this.changed();
    }};
    let summary='',output='',status:TaskRecord['status']='completed';
    try{
      if(stopRequested){this.stop();await stop;}
      started?.();
      if(task.progress&&this.host.notify){
        const shown=Promise.resolve().then(()=>this.host.notify?.(task,true)).catch(error=>{
          this.warning('notification.progress',notificationFailure(error));
        });
        await Promise.race([stop,shown]);
      }
      if(!this.visible)this.stop();
      if(stopped)await stop;
      output=await Promise.race([stop,this.runText(task,previous,control,cancel=>{abort=cancel;},report)]);
      summary=report.summary||taskSummary(output);
    }catch(_){
      status=stopped&&!timedOut?'stopped':'failed';
      if(status==='failed')this.host.log?.(timedOut?'scheduled.timeout':'scheduled.request');
      summary=timedOut?'运行超时':stopped?'运行已停止':'任务执行失败，请检查模型、密钥和网络';
    }finally{clearTimeout(timeout);this.stopRun=undefined;}
    try{
      await this.serial(async()=>{
        const tasks=this.snapshot().tasks,t=tasks.find(t=>t.id===id)!;
        let conversationId:string|undefined;
        if(status==='completed'&&this.host.chats){
          try{
            conversationId=await this.host.chats.appendScheduledResult(
              t.session==='dedicated'?t.dedicatedId||'':'',t.name,report.profileId||t.profileId,
              report.model||t.model,t.prompt,output,t.history[0].at);
            if(t.session==='dedicated')t.dedicatedId=conversationId;
          }catch(_){this.warning('archive','对话归档失败，请从任务详情查看结果');}
        }
        if(status==='completed'&&report.memo!==undefined)t.memo=report.memo;
        t.history[0]={...t.history[0],status,summary,duration:Math.max(0,this.now()-t.history[0].at),conversationId,model:report.model||t.model,outcome:report.outcome,...(status==='completed'&&output!==summary?{output}:{})};
        // A manual stop is neither a successful retry nor a model failure.
        if(status==='completed'){t.failures=0;t.autoPaused=false;}
        if(status==='failed')t.failures++;
        const pause=status==='failed'&&t.enabled&&t.failures>=MAX_CONSECUTIVE_FAILURES;
        if(pause){t.autoPaused=true;t.enabled=false;t.next=null;t.alarm=undefined;}
        await this.write(tasks);
        if(pause)await this.cancelAlarm(task.alarm);
      });
    }catch(e){this.host.log?.('scheduled.finish');throw e;}
    finally{
      if(task.progress&&this.host.dismiss){
        try{await this.host.dismiss();}catch(_){this.host.log?.('scheduled.notification.dismiss');}
      }
      this.state.progress='';this.state.active='';this.changed();this.arm();
    }
    const finished=this.state.tasks.find(t=>t.id===id);
    if(finished&&status!=='stopped'&&task.delivery!=='silent'&&
       !(status==='completed'&&task.delivery==='on_change'&&report.outcome==='no_change')){
      try{await this.host.notify?.(finished,false);}catch(error){this.warning('notification.result',notificationFailure(error));}
    }
    if(status==='completed'&&task.then&&this.visible)await this.run(task.then,'chain',summary,depth+1);
  }
}
