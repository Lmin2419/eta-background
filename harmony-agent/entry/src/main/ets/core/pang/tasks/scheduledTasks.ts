// Ported from data/model/ScheduledTaskModels.kt and agent/scheduler/ @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { Schedule, defaultSchedule, nextRun, shouldRun, checkChain, timeLabel } from './schedule';
import { ProfileRepository, ProfileStorage } from '../../profiles';
import { OpenAIClient, HttpTransport } from '../../model';
import { foundationReasoningConfig } from '../../eta/foundationReasoningConfig';
import { modelRoute } from '../../eta/catalogRouting';
import { redactSecrets } from '../../conversations';
import { RunControl } from '../../types';

// ScheduledTaskRepository.finishRun trims each task's run log independently.
const RUN_HISTORY=100;
export interface TaskDraft {
  id:string;name:string;prompt:string;schedule:Schedule;enabled:boolean;
  profileId:string;model:string;then:string;remind:boolean;timeout:number;
}
export interface TaskRecord {
  at:number;source:'manual'|'timer'|'chain';status:'running'|'completed'|'failed'|'stopped'|'skipped';summary:string;output?:string;
}
/** Android archives the answer separately from the short timeline / chain
 * summary. Preserve the full response locally even for a single task. */
function taskSummary(output:string):string{
  const plain=output.replace(/```[\s\S]*?```/g,' ').replace(/[#>*`]+/g,' ').replace(/\s+/g,' ').trim();
  return plain.slice(0,220).replace(/[\ud800-\udbff]$/,'')||'已完成执行';
}
export interface ScheduledTask extends TaskDraft{
  next:number|null;alarm?:number;failures:number;history:TaskRecord[];
}
export interface AlarmPort{
  publish(when:number,title:string,userAction:boolean):Promise<number>;
  cancel(id:number):Promise<void>;
}
export interface ScheduleSnapshot {tasks:ScheduledTask[];loaded:boolean;error:string;active:string;}
export function emptyTasks():ScheduleSnapshot{return {tasks:[],loaded:false,error:'',active:''};}
export function newTask(now=Date.now()):TaskDraft{
  return {id:'',name:'',prompt:'',schedule:defaultSchedule(now),enabled:true,profileId:'',model:'',then:'',remind:false,timeout:300};
}
export function taskLabel(task:TaskDraft):string{
  const s=task.schedule;
  const kind={once:'一次性',daily:'每天',weekdays:'工作日',weekly:'每周',cron:'Cron',interval:'间隔'}[s.kind];
  if(s.kind==='interval')return '每 '+s.interval+' 分钟';
  if(s.kind==='cron')return kind+' '+s.cron;
  if(s.kind==='once')return kind;
  return kind+(s.kind==='weekly'?s.days.map(i=>'一二三四五六日'[i-1]).join('、'):'')+' '+timeLabel(s.hour*60+s.minute);
}
type RunTask=(task:ScheduledTask,previous:string,control:RunControl,abort:(cancel:()=>void)=>void)=>Promise<string>;
export function textTaskRunner(profiles:ProfileRepository,transport:()=>HttpTransport):RunTask{
  return async(task,previous,control,abort)=>{
    const p=profiles.document.profiles.find(p=>p.id===task.profileId);
    if(!p||p.isEnabled===false||!p.models?.includes(task.model)||p.metadata?.find(m=>m.id===task.model)?.enabled===false)
      throw Error('模型已停用或删除');
    const routed=modelRoute(p,task.model),apiKey=await profiles.key(p);
    control.check();
    const config=foundationReasoningConfig(p,task.model,{thinkingEnabled:true,autoCompactionEnabled:false});
    const io=transport();abort(()=>io.cancel());
    try{
      // Timed requests are isolated text conversations without tools.
      const client=new OpenAIClient({...routed,...config,apiKey,model:task.model,screenshots:false},io,[]);
      const text=task.prompt+(previous?'\n\n上一步的结果\n'+previous:'');
      const reply=await client.complete([{role:'user',content:text}],control);
      if(reply.finishReason!=='stop'||typeof reply.message.content!=='string'||!reply.message.content.trim())throw Error('未得到完整文本');
      return redactSecrets(reply.message.content,[apiKey,...Object.values(p.extraHeaders||{})]);
    }finally{io.cancel();}
  };
}
function copy<T>(value:T):T{return JSON.parse(JSON.stringify(value));}
export class ScheduledTasks {
  private state=emptyTasks();
  private listeners=new Set<()=>void>();
  private queue:Promise<void>=Promise.resolve();
  private visible=false;
  private timer:ReturnType<typeof setTimeout>|undefined;
  private stopRun:(()=>void)|undefined;
  constructor(private storage:ProfileStorage,private uuid:()=>string,private runText:RunTask,
    private alarm?:AlarmPort,private now:()=>number=Date.now){}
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
  async load():Promise<void>{
    try{
      const raw=await this.storage.read(),tasks:ScheduledTask[]=raw?JSON.parse(raw):[];
      if(!Array.isArray(tasks))throw Error('无效任务');
      checkChain(tasks);let changed=false;
      for(const task of tasks){
        if(!task.id||typeof task.prompt!=='string'||!Array.isArray(task.history)||!task.schedule)throw Error('无效任务');
        if(task.history.some(row=>!row||(row.output!==undefined&&typeof row.output!=='string')))throw Error('无效任务记录');
        if(task.history[0]?.status==='running'){
          task.history[0].status='stopped';task.history[0].summary='上次运行被中断，未重复执行';changed=true;
        }
      }
      if(changed)await this.storage.write(JSON.stringify(tasks));
      this.state={tasks,active:'',error:'',loaded:true};this.changed();this.arm();
    }catch(_){this.state.error='任务记录加载失败，请重新启动';this.changed();}
  }
  foreground(visible:boolean):void{
    this.visible=visible;
    if(!visible)this.stop();
    this.arm();
  }
  private arm():void{
    clearTimeout(this.timer);
    if(!this.visible||!this.state.loaded||this.state.active)return;
    let due=Infinity;
    for(const task of this.state.tasks)if(task.enabled&&task.next!==null)due=Math.min(due,task.next);
    if(!Number.isFinite(due))return;
    this.timer=setTimeout(()=>{void this.checkDue().catch(()=>{this.state.error='任务保存失败，未继续执行';this.changed();});},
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
    catch(_){this.state.error='未能撤销旧系统提醒，请检查系统通知';this.changed();}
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
      if(!next&&draft.enabled)throw Error('没有未来的执行时间，请检查日期与免打扰时段');
      const item:ScheduledTask={...draft,id:old?.id||this.uuid(),next:draft.enabled?next:null,history:old?.history||[],failures:0,alarm:undefined};
      const tasks=old?rows.map(t=>t.id===old.id?item:t):[...rows,item];
      checkChain(tasks);
      this.state.error='';
      item.alarm=await this.publish(item,true);
      try{await this.write(tasks);}catch(_){await this.cancelAlarm(item.alarm);throw Error('任务保存失败');}
      await this.cancelAlarm(old?.alarm);
      return item.id;
    });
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
  async run(id:string,source:TaskRecord['source']='manual',previous='',depth=1):Promise<void>{
    if(depth>5)throw Error('任务链超过限制');
    const task=await this.serial(async()=>{
      if(!this.visible||this.state.active)return;
      const tasks=this.snapshot().tasks,t=tasks.find(t=>t.id===id),now=this.now();
      if(!t||source!=='manual'&&!t.enabled)return;
      if(source==='timer'&&(t.next===null||t.next>now))return;
      const skip=source==='timer'&&!shouldRun(t.schedule,t.next!,now);
      const record:TaskRecord={at:now,source,status:skip?'skipped':'running',summary:skip?'错过补跑窗口或处于免打扰时段':''};
      t.history=[record,...t.history].slice(0,RUN_HISTORY);
      let missing=false;
      if(source==='timer'){
        t.next=nextRun(t.schedule,now);t.enabled=t.next!==null;t.alarm=undefined;
        try{t.alarm=await this.publish(t,false);}catch(_){missing=true;}
      }
      try{await this.write(tasks);}catch(e){if(source==='timer')await this.cancelAlarm(t.alarm);throw e;}
      if(missing){this.state.error='下次系统提醒设置失败，请检查通知权限';this.changed();}
      if(skip)return;
      this.state.active=id;this.changed();this.arm();return t;
    });
    if(!task)return;
    const control=new RunControl();let abort=()=>{},timedOut=false,stopped=false;
    const stop=new Promise<never>((_,reject)=>{
      this.stopRun=()=>{stopped=true;control.stop();abort();reject(Error('已停止'));};
    });
    const timeout=setTimeout(()=>{timedOut=true;this.stop();},task.timeout*1000);
    let summary='',output='',status:TaskRecord['status']='completed';
    try{
      if(!this.visible)this.stop();
      output=await Promise.race([stop,this.runText(task,previous,control,cancel=>{abort=cancel;})]);
      summary=taskSummary(output);
    }catch(_){
      status=stopped&&!timedOut?'stopped':'failed';
      summary=timedOut?'运行超时':stopped?'运行已停止':'任务执行失败，请检查模型、密钥和网络';
    }finally{clearTimeout(timeout);this.stopRun=undefined;}
    try{
      await this.serial(async()=>{
        const tasks=this.snapshot().tasks,t=tasks.find(t=>t.id===id)!;
        t.history[0]={...t.history[0],status,summary,...(status==='completed'&&output!==summary?{output}:{})};
        t.failures=status==='failed'?t.failures+1:0;
        if(t.failures>=5){t.enabled=false;t.next=null;t.alarm=undefined;}
        await this.write(tasks);
        if(t.failures>=5)await this.cancelAlarm(task.alarm);
      });
    }finally{this.state.active='';this.changed();this.arm();}
    if(status==='completed'&&task.then&&this.visible)await this.run(task.then,'chain',summary,depth+1);
  }
}
