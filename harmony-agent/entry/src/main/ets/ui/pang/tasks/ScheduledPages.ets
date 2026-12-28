// Ported from ui/screens/scheduled/{ScheduledTasksScreen,ScheduledTaskDetailScreen,ScheduledTaskEditorScreen}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { ScheduleSnapshot, emptyTasks, newTask, ScheduledTask, TaskDraft, TaskRecord, taskLabel } from '../../../core/pang/tasks/scheduledTasks';
import { Schedule, triggers, dateLabel, timeLabel, parseTime, parseDateTime } from '../../../core/pang/tasks/schedule';
import { PangShapes as R, PangTypography as T } from '../../../core/eta/pangTokens';
import { PersonalReminderBox } from './PersonalReminderBox';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { renderKey } from '../../../core/eta/renderKey';

interface ModelOption {id:string;model:string;label:string;}
@Component
export struct ScheduledPages{
  controller?:FoundationController;
  name:string='';
  argument:string='';
  @State private data:ScheduleSnapshot=emptyTasks();
  @State private task:TaskDraft=newTask();
  @State private plan:Schedule=newTask().schedule;
  @State private time:string='09:00';
  @State private once:string='';
  @State private interval:string='60';
  @State private timeout:string='300';
  @State private start:string='23:00';
  @State private end:string='07:30';
  @State private windowMinutes:string='180';
  @State private error:ResourceStr='';
  @State private busy:boolean=false;
  @State private models:ModelOption[]=[];
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    const service=this.controller?.ports.scheduled;
    if(!service){this.error=$r('app.string.port_task_missing');return;}
    this.unsubscribe=service.observe(()=>{this.data=service.snapshot();});
    if(this.name!=='ScheduledTaskEditor')return;
    const profiles=this.controller?.ports.profiles.document;
    const options:ModelOption[]=[];
    for(const p of profiles?.profiles||[]){
      if(p.isEnabled===false||(p.isBuiltIn&&!p.hasApiKey))continue;
      for(const model of p.models||[]){
        const info=p.metadata?.find(m=>m.id===model);
        if(info?.enabled!==false)options.push({id:p.id,model:model,label:p.name+' · '+(info?.name||model)});
      }
    }
    this.models=options;
    const row=this.current();
    if(row)this.task=row;
    else if(this.argument)this.error=$r('app.string.port_task_removed');
    else{
      const first=options.find(m=>m.id===profiles?.selectedId)||options[0];
      if(first){this.task.profileId=first.id;this.task.model=first.model;}
    }
    this.plan=this.task.schedule;
    this.time=timeLabel(this.plan.hour*60+this.plan.minute);this.once=dateLabel(this.plan.once);
    this.interval=String(this.plan.interval);this.timeout=String(this.task.timeout);
    this.start=timeLabel(this.plan.start);this.end=timeLabel(this.plan.end);this.windowMinutes=String(this.plan.window);
  }
  aboutToDisappear():void{this.unsubscribe?.();this.unsubscribe=undefined;}
  private current():ScheduledTask|undefined{return this.data.tasks.find(t=>t.id===this.argument);}
  private next(task:ScheduledTask):ResourceStr{
    if(task.failures>=5)return $r('app.string.port_task_failed_paused');
    if(!task.enabled)return $r('app.string.port_task_paused');
    if(!task.next)return $r('app.string.port_task_ended');
    return task.alarm!==undefined?$r('app.string.port_task_alarm',dateLabel(task.next)):$r('app.string.port_task_next',dateLabel(task.next));
  }
  private status(record:TaskRecord):ResourceStr{
    switch(record.status){
      case 'completed':return $r('app.string.port_task_complete',dateLabel(record.at));
      case 'running':return $r('app.string.port_task_running',dateLabel(record.at));
      case 'stopped':return $r('app.string.port_task_stopped',dateLabel(record.at));
      case 'skipped':return $r('app.string.port_task_skipped',dateLabel(record.at));
      default:return $r('app.string.port_task_failed',dateLabel(record.at));
    }
  }
  private modelIndex():number{return this.models.findIndex(m=>m.id===this.task.profileId&&m.model===this.task.model);}
  private successors():ScheduledTask[]{return this.data.tasks.filter(t=>t.id!==this.task.id);}
  private successorLabels():SelectOption[]{
    const options:SelectOption[]=[{value:$r('app.string.scheduled_chain_none')}];
    for(const t of this.successors())options.push({value:t.name});
    return options;
  }
  private async save():Promise<void>{
    if(this.busy||!this.controller?.ports.scheduled)return;
    this.busy=true;this.error='';
    try{
      if(this.argument&&!this.current()){this.error=$r('app.string.port_task_removed');return;}
      if(!this.task.name.trim()||!this.task.prompt.trim()){this.error=$r('app.string.pang_scheduled_missing_fields');return;}
      if(this.modelIndex()<0){this.error=$r('app.string.port_task_add_model');return;}
      if(this.plan.kind==='once')this.plan.once=parseDateTime(this.once);
      else if(this.plan.kind==='interval')this.plan.interval=Number(this.interval);
      else if(this.plan.kind!=='cron'){
        const mins=parseTime(this.time);this.plan.hour=Math.floor(mins/60);this.plan.minute=mins%60;
      }
      if(this.plan.quiet){this.plan.start=parseTime(this.start);this.plan.end=parseTime(this.end);}
      if(this.plan.catchUp)this.plan.window=Number(this.windowMinutes);
      this.task.timeout=Number(this.timeout);this.task.schedule=this.plan;
      await this.controller.ports.scheduled.save(this.task);
      if(this.unsubscribe)this.controller.back();
    }catch(e){this.error=(e as Error).message;}
    finally{this.busy=false;}
  }
  private async toggle(task:ScheduledTask,on:boolean):Promise<void>{
    if(this.busy)return;this.busy=true;this.error='';
    try{await this.controller?.ports.scheduled?.toggle(task.id,on);}
    catch(e){this.error=(e as Error).message;}finally{this.busy=false;}
  }
  private async remove():Promise<void>{
    this.busy=true;
    try{await this.controller?.ports.scheduled?.remove(this.argument);if(this.unsubscribe)this.controller?.back();}
    catch(_){this.error=$r('app.string.port_task_stop_first');}finally{this.busy=false;}
  }
  private confirmRemove(task:ScheduledTask):void{
    this.getUIContext().showAlertDialog({title:$r('app.string.scheduled_action_delete_task'),message:$r('app.string.port_schedule_delete',task.name),
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_delete'),action:()=>{void this.remove();}}});
  }
  @Builder private label(title:ResourceStr){
    Text(title).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%')
  }
  @Builder private note(value:ResourceStr){
    Text(value).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary')).width('100%')
  }
  @Builder private warning(){
    if(this.error||this.data.error){
      Text(this.error||this.data.error).fontSize(T.Subhead).fontColor($r('app.color.miuix_error')).width('100%').id('scheduled-error')
    }
  }
  @Builder private limitations(){
    this.note($r('app.string.port_task_help'))
  }
  @Builder private row(task:ScheduledTask){
    Row({space:12}){
      Column({space:6}){
        this.label(task.name)
        this.note(taskLabel(task))
        this.note(this.next(task))
      }.layoutWeight(1).onClick(()=>this.controller?.openLinePage('ScheduledTaskDetail',task.id))
      Toggle({type:ToggleType.Switch,isOn:task.enabled}).enabled(!this.busy&&this.data.active!==task.id)
        .onChange((v:boolean)=>{void this.toggle(task,v);})
    }.width('100%').padding(16).backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
  }
  @Builder private list(){
    Text($r('app.string.scheduled_all_tasks',this.data.tasks.filter((t:ScheduledTask)=>t.enabled).length,this.data.tasks.length))
      .fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%').id('scheduled-count')
    if(this.data.tasks.length===0&&this.data.loaded){
      Button($r('app.string.route_scheduled_task_new')).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button')).id('scheduled-first').height(48).width('100%')
        .onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor'))
    }
    ForEach(this.data.tasks,(t:ScheduledTask)=>{this.row(t)},(t:ScheduledTask)=>renderKey(t.id,t))
    if(this.controller?.ports.reminders){PersonalReminderBox({service:this.controller?.ports.reminders})}
    this.limitations()
  }
  @Builder private record(r:TaskRecord){
    Column({space:8}){
      this.note(this.status(r))
      if(r.output||r.summary){Text(r.output||r.summary).fontSize(T.Callout).width('100%').copyOption(CopyOptions.InApp).fontColor($r('app.color.pang_text_primary'))}
    }.width('100%').padding(16).backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
  }
  @Builder private detail(t:ScheduledTask){
    this.row(t)
    Column({space:8}){
      this.note($r('app.string.scheduled_field_prompt'))
      this.label(t.prompt)
      this.note(t.model)
      if(t.then){this.note($r('app.string.port_task_then',this.data.tasks.find((item:ScheduledTask)=>item.id===t.then)?.name||''))}
    }.width('100%').padding(16).backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
    Button(this.data.active===t.id?$r('app.string.scheduled_action_stop'):$r('app.string.scheduled_action_run_now')).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
      .enabled(!this.busy&&(!this.data.active||this.data.active===t.id)).id('scheduled-run').height(48).width('100%')
      .onClick(()=>{
        if(this.data.active===t.id)this.controller?.ports.scheduled?.stop();
        else this.controller?.ports.scheduled?.run(t.id).catch(()=>{this.error=$r('app.string.port_task_log_failed');});
      })
    this.label($r('app.string.scheduled_detail_section_timeline'))
    if(!t.history.length){this.note($r('app.string.scheduled_detail_timeline_empty'))}
    ForEach(t.history,(r:TaskRecord)=>{this.record(r)},(r:TaskRecord,index:number)=>renderKey(String(index),r))
    Button($r('app.string.scheduled_action_delete_task')).fontColor($r('app.color.miuix_error')).backgroundColor(Color.Transparent)
      .id('scheduled-delete').enabled(!this.busy&&this.data.active!==t.id).onClick(()=>this.confirmRemove(t))
  }
  @Builder private toggleField(title:ResourceStr,value:boolean,change:(v:boolean)=>void){
    Row(){
      Text(title).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      Toggle({type:ToggleType.Switch,isOn:value}).onChange(change)
    }.width('100%').height(48)
  }
  @Builder private editor(){
    Column({space:10}){
      this.label($r('app.string.scheduled_editor_name_label'))
      TextInput({text:this.task.name,placeholder:$r('app.string.scheduled_editor_name_label')}).maxLength(80).id('scheduled-name')
        .onChange((v:string)=>{this.task.name=v;})
      this.label($r('app.string.scheduled_field_prompt'))
      TextArea({text:this.task.prompt,placeholder:$r('app.string.scheduled_ed_prompt_label')}).height(100).maxLength(8000).id('scheduled-prompt')
        .onChange((v:string)=>{this.task.prompt=v;})
      this.label($r('app.string.scheduled_field_model'))
      if(this.models.length){
        Select(this.models.map((m:ModelOption):SelectOption=>{return {value:m.label};}))
          .selected(this.modelIndex()).value(this.models[this.modelIndex()]?.label||$r('app.string.port_model_choose')).width('100%')
          .onSelect((i:number)=>{this.task.profileId=this.models[i].id;this.task.model=this.models[i].model;})
      }else{this.note($r('app.string.port_model_enable'))}
    }.padding(16).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
    Column({space:10}){
      this.toggleField($r('app.string.scheduled_detail_enable_schedule_title'),this.task.enabled,(v:boolean)=>{this.task.enabled=v;})
      Select([{value:$r('app.string.scheduled_trigger_once')},{value:$r('app.string.scheduled_trigger_daily')},
        {value:$r('app.string.scheduled_trigger_weekdays')},{value:$r('app.string.scheduled_trigger_weekly')},
        {value:$r('app.string.scheduled_trigger_interval')},{value:$r('app.string.scheduled_trigger_cron')}])
        .width('100%').selected(triggers.indexOf(this.plan.kind)).id('scheduled-kind').value([$r('app.string.port_once'),$r('app.string.port_daily'),$r('app.string.port_weekdays'),$r('app.string.port_weekly'),$r('app.string.port_interval'),'Cron'][triggers.indexOf(this.plan.kind)])
        .onSelect((i:number)=>{this.plan.kind=triggers[i];})
      if(this.plan.kind==='once'){
        this.note($r('app.string.port_datetime'))
        TextInput({text:this.once}).id('scheduled-once').accessibilityText($r('app.string.port_datetime')).onChange((v:string)=>{this.once=v;})
      }else if(this.plan.kind==='interval'){
        this.note($r('app.string.port_interval_range'))
        TextInput({text:this.interval}).id('scheduled-interval').accessibilityText($r('app.string.port_interval_range')).type(InputType.Number).onChange((v:string)=>{this.interval=v;})
      }else if(this.plan.kind==='cron'){
        this.note($r('app.string.scheduled_ed_cron_label'))
        TextInput({text:this.plan.cron}).id('scheduled-cron').accessibilityText($r('app.string.scheduled_ed_cron_label')).maxLength(120).onChange((v:string)=>{this.plan.cron=v;})
      }else{
        this.note($r('app.string.port_time'))
        TextInput({text:this.time}).id('scheduled-time').accessibilityText($r('app.string.port_time')).onChange((v:string)=>{this.time=v;})
        if(this.plan.kind==='weekly'){
          Row({space:4}){
            ForEach([1,2,3,4,5,6,7],(day:number)=>{
              Button([$r('app.string.port_day_0'),$r('app.string.port_day_1'),$r('app.string.port_day_2'),$r('app.string.port_day_3'),$r('app.string.port_day_4'),$r('app.string.port_day_5'),$r('app.string.port_day_6')][day-1]).fontSize(T.Subhead).layoutWeight(1).height(40)
                .fontColor(this.plan.days.includes(day)?$r('app.color.miuix_primary'):$r('app.color.pang_text_secondary'))
                .backgroundColor(this.plan.days.includes(day)?$r('app.color.pang_surface_sunken'):Color.Transparent)
                .onClick(()=>{this.plan.days=this.plan.days.includes(day)?this.plan.days.filter((v:number)=>v!==day):this.plan.days.concat(day).sort();})
            })
          }.width('100%')
        }
      }
      this.toggleField($r('app.string.port_remind_next'),this.task.remind,(v:boolean)=>{this.task.remind=v;})
      this.note($r('app.string.port_remind_note'))
      this.toggleField($r('app.string.scheduled_ed_quiet_hours'),this.plan.quiet,(v:boolean)=>{this.plan.quiet=v;})
      if(this.plan.quiet){
        Row({space:8}){
          TextInput({text:this.start}).id('scheduled-start').accessibilityText($r('app.string.scheduled_ed_quiet_hours')).layoutWeight(1).onChange((v:string)=>{this.start=v;})
          Text('–').fontColor($r('app.color.pang_text_secondary'))
          TextInput({text:this.end}).id('scheduled-end').accessibilityText($r('app.string.scheduled_ed_quiet_hours')).layoutWeight(1).onChange((v:string)=>{this.end=v;})
        }
      }
      this.toggleField($r('app.string.port_catchup'),this.plan.catchUp,(v:boolean)=>{this.plan.catchUp=v;})
      if(this.plan.catchUp){
        this.note($r('app.string.port_catchup_range'))
        TextInput({text:this.windowMinutes}).id('scheduled-windowMinutes').accessibilityText($r('app.string.port_catchup_range')).type(InputType.Number).onChange((v:string)=>{this.windowMinutes=v;})
      }
      this.label($r('app.string.scheduled_ed_timeout'))
      this.note($r('app.string.port_task_timeout'))
      TextInput({text:this.timeout}).id('scheduled-timeout').accessibilityText($r('app.string.scheduled_ed_timeout')).type(InputType.Number).onChange((v:string)=>{this.timeout=v;})
      if(this.successors().length){
        this.label($r('app.string.scheduled_chain_then'))
        Select(this.successorLabels()).width('100%').selected(this.successors().findIndex((t:ScheduledTask)=>t.id===this.task.then)+1)
          .value(this.successors().find((t:ScheduledTask)=>t.id===this.task.then)?.name||$r('app.string.scheduled_chain_none'))
          .onSelect((i:number)=>{this.task.then=this.successors()[i-1]?.id||'';})
        this.note($r('app.string.port_task_chain'))
      }
    }.padding(16).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
    this.limitations()
  }
  @Builder private actions(){
    if(this.name==='ScheduledTasks'){
      Button('+').width(48).height(48).fontSize(T.Title2).fontColor($r('app.color.miuix_primary')).backgroundColor(Color.Transparent)
        .accessibilityText($r('app.string.route_scheduled_task_new')).id('scheduled-new').enabled(this.data.loaded)
        .onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor'))
    }else if(this.name==='ScheduledTaskDetail'){
      Button($r('app.string.action_edit')).fontSize(T.Callout).fontColor($r('app.color.miuix_primary')).backgroundColor(Color.Transparent)
        .id('scheduled-edit').enabled(!!this.current()&&this.data.active!==this.argument).onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor',this.argument))
    }else{
      Button($r('app.string.action_save')).fontSize(T.Callout).fontColor($r('app.color.miuix_primary')).backgroundColor(Color.Transparent)
        .id('scheduled-save').enabled(!this.busy&&this.data.loaded).onClick(()=>{void this.save();})
    }
  }
  @Builder private body(){
    Column(){
      this.warning()
      Scroll(){
        Column({space:12}){
          if(this.name==='ScheduledTasks'){this.list()}
          else if(this.name==='ScheduledTaskEditor'){this.editor()}
          else if(this.current()){
            ForEach(this.data.tasks.filter((t:ScheduledTask)=>t.id===this.argument),(t:ScheduledTask)=>{
              this.detail(t)
            },(t:ScheduledTask)=>renderKey(t.id+'-'+this.data.active,t))
          }
          else{this.note($r('app.string.scheduled_detail_missing'))}
        }.padding(16).width('100%')
      }.width('100%').layoutWeight(1).align(Alignment.Top)
    }.width('100%').height('100%')
  }
  build(){
    MiuixScaffoldPage({title:this.name==='ScheduledTasks'?$r('app.string.route_scheduled_tasks'):this.name==='ScheduledTaskDetail'?$r('app.string.route_scheduled_task_detail'):
      this.argument?$r('app.string.route_scheduled_task_edit'):$r('app.string.route_scheduled_task_new'),pageColor:$r('app.color.pang_grouped_canvas'),
      onBack:()=>this.controller?.back(),actions:()=>{this.actions();},content:()=>{this.body();}})
  }
}
