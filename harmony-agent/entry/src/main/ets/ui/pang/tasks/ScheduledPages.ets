// Ported from ui/screens/scheduled/{ScheduledTasksScreen,ScheduledTaskDetailScreen,ScheduledTaskEditorScreen}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { i18n } from '@kit.LocalizationKit';
import { scheduleDayShortName, toggleScheduleDay } from '../../../core/pang/tasks/scheduleWeekdays';
import { FoundationController } from '../../../core/foundation/controller';
import { ScheduleSnapshot, emptyTasks, newTask, ScheduledTask, TaskDraft, TaskRecord } from '../../../core/pang/tasks/scheduledTasks';
import { Schedule, Trigger, dateLabel, timeLabel, parseTime, parseDateTime } from '../../../core/pang/tasks/schedule';
import { EtaControlDefaults as C } from '../../../core/eta/tokens';
import { PangShapes as R, PangSpacing as G, PangTypography as T } from '../../../core/eta/pangTokens';
import { schedulerWarning,taskRecordText } from './TaskNotices';
import { PersonalReminderBox } from './PersonalReminderBox';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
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
  @State private reminderError:ResourceStr='';
  @State private busy:boolean=false;
  @State private dismissedNotice:string='';
  @State private models:ModelOption[]=[];
  @State private modelPickerOpen:boolean=false;
  @State private triggerPickerOpen:boolean=false;
  private triggerKinds:Trigger[]=['daily','weekdays','weekly','interval','once','cron'];
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    const service=this.controller?.ports.scheduled;
    if(!service){this.error=$r('app.string.port_task_missing');return;}
    this.unsubscribe=service.observe(()=>{
      this.data=service.snapshot();
      if(this.data.error!==this.dismissedNotice)this.dismissedNotice='';
    });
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
  private scheduleTitle(task:ScheduledTask):ResourceStr{
    const plan=task.schedule;
    const time=timeLabel(plan.hour*60+plan.minute);
    switch(plan.kind){
      case 'once':return $r('app.string.scheduled_summary_once',dateLabel(plan.once));
      case 'daily':return $r('app.string.scheduled_summary_daily',time);
      case 'weekdays':return $r('app.string.scheduled_summary_weekdays',time);
      case 'weekly':{
        const dayLabels:Resource[]=[$r('app.string.port_day_0'),$r('app.string.port_day_1'),$r('app.string.port_day_2'),
          $r('app.string.port_day_3'),$r('app.string.port_day_4'),$r('app.string.port_day_5'),$r('app.string.port_day_6')];
        const manager=this.getUIContext().getHostContext()?.resourceManager;
        let language=this.controller?.ports.language?.()||'default';
        if(language==='default'){
          try{language=i18n.System.getSystemLanguage()||'zh';}
          catch(_){language='zh';}
        }
        const days=plan.days.map((day:number):string=>{
          const label=dayLabels[day-1];
          let short='';
          if(label&&manager){
            try{short=manager.getStringSync(label.id)||'';}
            catch(_){return scheduleDayShortName(day,language,'');}
          }
          return scheduleDayShortName(day,language,short);
        }).join(' ');
        return $r('app.string.scheduled_summary_weekly',days,time);
      }
      case 'interval':return $r('app.string.scheduled_summary_interval',plan.interval);
      case 'cron':return $r('app.string.scheduled_summary_cron',plan.cron);
    }
    return '';
  }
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
    }catch(e){this.error=schedulerWarning(e instanceof Error?e.message:'');}
    finally{this.busy=false;}
  }
  private async toggle(task:ScheduledTask,on:boolean):Promise<void>{
    if(this.busy)return;this.busy=true;this.error='';
    try{await this.controller?.ports.scheduled?.toggle(task.id,on);}
    catch(e){this.error=schedulerWarning(e instanceof Error?e.message:'');}finally{this.busy=false;}
  }
  private async remove():Promise<void>{
    this.busy=true;
    try{await this.controller?.ports.scheduled?.remove(this.argument);if(this.unsubscribe)this.controller?.back();}
    catch(_){this.error=$r('app.string.port_task_stop_first');}finally{this.busy=false;}
  }
  private confirmRemove(task:ScheduledTask):void{
    this.getUIContext().showAlertDialog({title:$r('app.string.scheduled_action_delete_task'),message:$r('app.string.port_schedule_delete',task.name),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_delete'),fontColor:$r('app.color.miuix_error'),action:()=>{void this.remove();}}});
  }
  @Builder private label(title:ResourceStr){
    Text(title).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%')
  }
  @Builder private note(value:ResourceStr){
    Text(value).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary')).width('100%')
  }
  @Builder private warning(){
    // Keep the fields under the user's fingers stationary, even after a failed
    // save at the bottom of a long editor. A full-height warning container
    // would intercept taps on the form and the back button behind it.
    if(this.reminderError!==''||this.error!==''||(this.data.error!==''&&this.data.error!==this.dismissedNotice)){
      Column(){
        Row({space:G.Sm}){
          Text(this.reminderError||this.error||schedulerWarning(this.data.error))
            .fontSize(T.Subhead).fontColor($r('app.color.miuix_error')).layoutWeight(1)
            .id(this.reminderError!==''?'reminder-error':'scheduled-error')
          Button({type:ButtonType.Circle}){
            Image($r('app.media.ic_rounded_close')).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')
          }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
            .accessibilityText($r('app.string.action_close')).id(this.reminderError!==''?'reminder-error-close':'scheduled-error-close')
            .onClick(()=>{
              if(this.reminderError!=='')this.reminderError='';
              else{this.error='';this.dismissedNotice=this.data.error;}
            })
        }.width('100%').constraintSize({maxWidth:G.ConversationMaxWidth}).padding({left:G.Lg,right:G.Xs,top:G.Xs,bottom:G.Xs})
          .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md)
      }.width('100%').position({left:0,bottom:0}).padding({left:G.Lg,right:G.Lg,bottom:G.Lg})
    }
  }
  @Builder private limitations(){
    this.note($r('app.string.port_task_help'))
  }
  @Builder private row(task:ScheduledTask){
    Row({space:12}){
      Column({space:6}){
        this.label(task.name)
        this.note(this.scheduleTitle(task))
        this.note(this.next(task))
      }.layoutWeight(1).onClick(()=>this.controller?.openLinePage('ScheduledTaskDetail',task.id))
      Toggle({type:ToggleType.Switch,isOn:task.enabled}).accessibilityText(task.name)
        .selectedColor($r('app.color.eta_settings_primary')).switchPointColor($r('app.color.miuix_on_primary'))
        .width(C.SwitchWidth).height(C.SwitchHeight).borderRadius(C.SwitchHeight/2).backgroundColor($r('app.color.miuix_secondary_variant'))
        .responseRegion({x:(C.SwitchWidth-G.MinTouchTarget)/2,y:(C.SwitchHeight-G.MinTouchTarget)/2,width:G.MinTouchTarget,height:G.MinTouchTarget}).enabled(!this.busy&&this.data.active!==task.id)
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
    if(this.controller?.ports.reminders){
      PersonalReminderBox({service:this.controller?.ports.reminders,onWarning:(message:ResourceStr)=>{this.reminderError=message;}})
    }
    this.limitations()
  }
  @Builder private record(r:TaskRecord){
    Column({space:8}){
      this.note(this.status(r))
      if(r.output||r.summary){Text(taskRecordText(r)).fontSize(T.Callout).width('100%').copyOption(CopyOptions.InApp).fontColor($r('app.color.pang_text_primary'))}
    }.width('100%').padding(G.Lg).backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
      .margin({bottom:G.Lg})
  }
  @Builder private information(icon:Resource,title:ResourceStr,value:ResourceStr){
    Row({space:G.Lg}){
      EtaPreferenceIcon({icon:icon})
      Column({space:G.Xxs}){
        this.label(title)
        Text(value).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight).width('100%')
          .fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.InApp)
      }.layoutWeight(1)
    }.width('100%').constraintSize({minHeight:G.RowWithSummaryMinHeight})
      .padding({left:G.Lg,right:G.Lg,top:G.Md,bottom:G.Md})
  }
  @Builder private actionIcon(icon:Resource){
    EtaPreferenceIcon({icon:icon})
  }
  @Builder private detailControls(t:ScheduledTask){
    EtaSwitchPreference({controlId:'scheduled-enabled',title:this.scheduleTitle(t),summary:this.next(t),
      checked:t.enabled,isEnabled:!this.busy&&this.data.active!==t.id,hasLeading:true,
      startAction:()=>{this.actionIcon($r('app.media.pang_symbol_schedule'))},
      onCheckedChange:(enabled:boolean)=>{void this.toggle(t,enabled);}})
    if(t.then){
      EtaPreferenceDivider()
      this.information($r('app.media.ic_rounded_schedule'),$r('app.string.scheduled_chain_then'),
        this.data.tasks.find((item:ScheduledTask)=>item.id===t.then)?.name||$r('app.string.port_task_removed'))
    }
    EtaPreferenceDivider()
    EtaArrowPreference({controlId:'scheduled-run',isEnabled:!this.busy&&(!this.data.active||this.data.active===t.id),
      title:this.data.active===t.id?$r('app.string.scheduled_action_stop'):$r('app.string.scheduled_action_run_now'),
      summary:this.data.active===t.id?$r('app.string.scheduled_action_stop_summary'):$r('app.string.pang_schedule_run_summary'),
      hasLeading:true,startAction:()=>{this.actionIcon(this.data.active===t.id?$r('app.media.ic_rounded_stop'):$r('app.media.ic_rounded_play_arrow'))},
      onAction:()=>{
        if(this.data.active===t.id)this.controller?.ports.scheduled?.stop();
        else this.controller?.ports.scheduled?.run(t.id).catch(()=>{this.error=$r('app.string.port_task_log_failed');});
      }})
  }
  @Builder private configuration(t:ScheduledTask){
    this.information($r('app.media.pang_symbol_chat'),$r('app.string.scheduled_field_prompt'),t.prompt)
    EtaPreferenceDivider()
    this.information($r('app.media.ic_rounded_cloud'),$r('app.string.scheduled_field_model'),t.model)
    EtaPreferenceDivider()
    this.information($r('app.media.ic_rounded_notifications'),$r('app.string.scheduled_detail_field_notify_session'),
      t.alarm!==undefined?$r('app.string.pang_scheduled_with_alarm'):$r('app.string.pang_scheduled_no_alarm'))
    EtaPreferenceDivider()
    this.information($r('app.media.ic_rounded_tune'),$r('app.string.scheduled_detail_field_capabilities'),
      $r('app.string.pang_scheduled_foreground_text',t.timeout))
  }
  @Builder private emptyTimeline(){
    Column(){this.note($r('app.string.scheduled_detail_timeline_empty'))}.padding(G.Lg)
  }
  @Builder private detail(t:ScheduledTask){
    EtaPreferenceGroup({content:()=>{this.detailControls(t)}})
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_detail_section_config')})
    EtaPreferenceGroup({content:()=>{this.configuration(t)}})
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_detail_section_timeline')})
    if(!t.history.length){
      EtaPreferenceGroup({content:()=>{this.emptyTimeline()}})
    }
    ForEach(t.history,(r:TaskRecord)=>{this.record(r)},(r:TaskRecord,index:number)=>renderKey(String(index),r))
    Column(){
      Button({type:ButtonType.Normal}){
        Row({space:G.Lg}){
          EtaPreferenceIcon({icon:$r('app.media.ic_rounded_delete_outline')})
          Text($r('app.string.scheduled_action_delete_task')).fontSize(T.RowTitle).fontColor($r('app.color.miuix_error')).layoutWeight(1)
          Image($r('app.media.ic_miuix_basic_arrow_right')).width(G.Sm).height(G.Md).fillColor($r('app.color.eta_preference_arrow')).accessibilityLevel('no')
        }.width('100%')
      }.id('scheduled-delete').width('100%').constraintSize({minHeight:G.RowMinHeight}).borderRadius(R.Lg)
        .backgroundColor($r('app.color.pang_canvas')).accessibilityText($r('app.string.scheduled_action_delete_task'))
        .padding({left:G.Lg,right:G.Lg,top:G.Md,bottom:G.Md})
        .enabled(!this.busy&&this.data.active!==t.id).onClick(()=>this.confirmRemove(t))
    }.padding({left:G.Lg,right:G.Lg,bottom:G.Lg}).width('100%')
  }
  @Builder private toggleField(title:Resource,value:boolean,change:(v:boolean)=>void){
    Row(){
      Text(title).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      Toggle({type:ToggleType.Switch,isOn:value}).accessibilityText(title)
        .selectedColor($r('app.color.eta_settings_primary')).switchPointColor($r('app.color.miuix_on_primary'))
        .width(C.SwitchWidth).height(C.SwitchHeight).borderRadius(C.SwitchHeight/2).backgroundColor($r('app.color.miuix_secondary_variant'))
        .responseRegion({x:(C.SwitchWidth-G.MinTouchTarget)/2,y:(C.SwitchHeight-G.MinTouchTarget)/2,width:G.MinTouchTarget,height:G.MinTouchTarget})
        .onChange(change)
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget})
  }
  @Builder private modelChoices(){
    Menu(){
      ForEach(this.models,(option:ModelOption,index:number)=>{
        MenuItem({content:option.label}).id('scheduled-model-'+index).selected(index===this.modelIndex())
          .accessibilityText(option.label)
          .onClick(()=>{
            this.modelPickerOpen=false;
            this.task.profileId=option.id;
            this.task.model=option.model;
          })
      },(option:ModelOption)=>renderKey(option.id,option.model))
    }
  }
  private triggerTitle(kind:Trigger):Resource{
    switch(kind){
      case 'once':return $r('app.string.scheduled_trigger_once');
      case 'daily':return $r('app.string.scheduled_trigger_daily');
      case 'weekdays':return $r('app.string.scheduled_trigger_weekdays');
      case 'weekly':return $r('app.string.scheduled_trigger_weekly');
      case 'interval':return $r('app.string.scheduled_trigger_interval');
      case 'cron':return $r('app.string.scheduled_trigger_cron');
    }
    return $r('app.string.schedule_trigger_kind');
  }
  @Builder private triggerChoices(){
    Menu(){
      ForEach(this.triggerKinds,(kind:Trigger)=>{
        MenuItem({content:this.triggerTitle(kind)}).id('scheduled-kind-'+kind).selected(kind===this.plan.kind)
          .accessibilityText(this.triggerTitle(kind))
          .onClick(()=>{
            this.triggerPickerOpen=false;
            this.plan.kind=kind;
            this.error='';
          })
      },(kind:Trigger)=>kind)
    }
  }
  private toggleWeekday(day:number):void{
    const next=toggleScheduleDay(this.plan.days,day);
    if(!next){this.error=$r('app.string.pang_task_issue_day');return;}
    this.plan.days=next;
    this.error='';
  }
  // EtaWeekdayPicker.kt @ bc970716 uses short visible labels and full spoken names.
  @Builder private weekday(day:number){
    Button({type:ButtonType.Normal}){
      Text([$r('app.string.port_day_0'),$r('app.string.port_day_1'),$r('app.string.port_day_2'),$r('app.string.port_day_3'),$r('app.string.port_day_4'),$r('app.string.port_day_5'),$r('app.string.port_day_6')][day-1])
        .fontSize(T.Footnote).textAlign(TextAlign.Center).width(38).height(38).borderRadius(19)
        .fontColor(this.plan.days.includes(day)?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary'))
        .backgroundColor(this.plan.days.includes(day)?$r('app.color.pang_primary_button'):$r('app.color.pang_control_fill'))
    }.id('scheduled-weekday-'+day).width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0)
      .borderRadius(R.Md).backgroundColor(Color.Transparent).accessibilitySelected(this.plan.days.includes(day))
      .accessibilityText([$r('app.string.pang_schedule_monday'),$r('app.string.pang_schedule_tuesday'),$r('app.string.pang_schedule_wednesday'),
        $r('app.string.pang_schedule_thursday'),$r('app.string.pang_schedule_friday'),$r('app.string.pang_schedule_saturday'),$r('app.string.pang_schedule_sunday')][day-1])
      .onClick(()=>this.toggleWeekday(day))
  }
  @Builder private editor(){
    Column({space:10}){
      this.label($r('app.string.scheduled_editor_name_label'))
      TextInput({text:this.task.name,placeholder:$r('app.string.scheduled_editor_name_label')}).constraintSize({minHeight:G.MinTouchTarget}).maxLength(80).id('scheduled-name').accessibilityText($r('app.string.scheduled_editor_name_label'))
        .onChange((v:string)=>{this.task.name=v;this.error='';})
      this.label($r('app.string.scheduled_field_prompt'))
      TextArea({text:this.task.prompt,placeholder:$r('app.string.scheduled_ed_prompt_label')}).height('100fp').constraintSize({minHeight:100}).maxLength(8000).id('scheduled-prompt').accessibilityText($r('app.string.scheduled_field_prompt'))
        .onChange((v:string)=>{this.task.prompt=v;this.error='';})
      if(this.models.length){
        EtaArrowPreference({controlId:'scheduled-model',title:$r('app.string.scheduled_field_model'),
          summary:this.models[this.modelIndex()]?.label||$r('app.string.port_model_choose'),holding:this.modelPickerOpen,
          onAction:()=>{this.modelPickerOpen=!this.modelPickerOpen;}})
          .bindMenu(this.modelPickerOpen,this.modelChoices,{onDisappear:()=>{this.modelPickerOpen=false;}})
      }else{
        this.label($r('app.string.scheduled_field_model'))
        this.note($r('app.string.port_model_enable'))
      }
    }.padding(16).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
    Column({space:10}){
      this.toggleField($r('app.string.scheduled_detail_enable_schedule_title'),this.task.enabled,(v:boolean)=>{this.task.enabled=v;})
      EtaArrowPreference({controlId:'scheduled-kind',title:$r('app.string.schedule_trigger_kind'),
        summary:this.triggerTitle(this.plan.kind),holding:this.triggerPickerOpen,
        onAction:()=>{this.triggerPickerOpen=!this.triggerPickerOpen;}})
        .bindMenu(this.triggerPickerOpen,this.triggerChoices,{onDisappear:()=>{this.triggerPickerOpen=false;}})
      if(this.plan.kind==='once'){
        this.note($r('app.string.port_datetime'))
        TextInput({text:this.once}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-once').accessibilityText($r('app.string.port_datetime')).onChange((v:string)=>{this.once=v;})
      }else if(this.plan.kind==='interval'){
        this.note($r('app.string.port_interval_range'))
        TextInput({text:this.interval}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-interval').accessibilityText($r('app.string.port_interval_range')).type(InputType.Number).onChange((v:string)=>{this.interval=v;})
      }else if(this.plan.kind==='cron'){
        this.note($r('app.string.scheduled_ed_cron_label'))
        TextInput({text:this.plan.cron}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-cron').accessibilityText($r('app.string.scheduled_ed_cron_label')).maxLength(120).onChange((v:string)=>{this.plan.cron=v;})
      }else{
        if(this.plan.kind==='weekly'){
          Flex({wrap:FlexWrap.Wrap}){
            ForEach([1,2,3,4,5,6,7],(day:number)=>{this.weekday(day)})
          }.width('100%')
        }
        this.note($r('app.string.port_time'))
        TextInput({text:this.time}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-time').accessibilityText($r('app.string.port_time')).onChange((v:string)=>{this.time=v;})
      }
      this.toggleField($r('app.string.port_remind_next'),this.task.remind,(v:boolean)=>{this.task.remind=v;})
      this.note($r('app.string.port_remind_note'))
      this.toggleField($r('app.string.scheduled_ed_quiet_hours'),this.plan.quiet,(v:boolean)=>{this.plan.quiet=v;})
      if(this.plan.quiet){
        Row({space:8}){
          TextInput({text:this.start}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-start').accessibilityText($r('app.string.pang_schedule_quiet_start')).layoutWeight(1).onChange((v:string)=>{this.start=v;})
          Text('–').fontColor($r('app.color.pang_text_secondary'))
          TextInput({text:this.end}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-end').accessibilityText($r('app.string.pang_schedule_quiet_end')).layoutWeight(1).onChange((v:string)=>{this.end=v;})
        }
      }
      this.toggleField($r('app.string.port_catchup'),this.plan.catchUp,(v:boolean)=>{this.plan.catchUp=v;})
      if(this.plan.catchUp){
        this.note($r('app.string.port_catchup_range'))
        TextInput({text:this.windowMinutes}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-windowMinutes').accessibilityText($r('app.string.port_catchup_range')).type(InputType.Number).onChange((v:string)=>{this.windowMinutes=v;})
      }
      this.label($r('app.string.scheduled_ed_timeout'))
      this.note($r('app.string.port_task_timeout'))
      TextInput({text:this.timeout}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-timeout').accessibilityText($r('app.string.scheduled_ed_timeout')).type(InputType.Number).onChange((v:string)=>{this.timeout=v;})
      if(this.successors().length){
        this.label($r('app.string.scheduled_chain_then'))
        Select(this.successorLabels()).width('100%').constraintSize({minHeight:G.MinTouchTarget}).accessibilityText($r('app.string.scheduled_chain_then')).selected(this.successors().findIndex((t:ScheduledTask)=>t.id===this.task.then)+1)
          .value(this.successors().find((t:ScheduledTask)=>t.id===this.task.then)?.name||$r('app.string.scheduled_chain_none'))
          .onSelect((i:number)=>{this.task.then=this.successors()[i-1]?.id||'';})
        this.note($r('app.string.port_task_chain'))
      }
    }.padding(16).width('100%').backgroundColor($r('app.color.pang_canvas')).borderRadius(R.Md)
    this.limitations()
  }
  @Builder private actions(){
    if(this.name==='ScheduledTasks'){
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_add')).width(G.Xxl).height(G.Xxl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
        .accessibilityText($r('app.string.route_scheduled_task_new')).id('scheduled-new').enabled(this.data.loaded)
        .onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor'))
    }else if(this.name==='ScheduledTaskDetail'){
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_edit')).width(G.Xxl).height(G.Xxl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
        .accessibilityText($r('app.string.action_edit')).id('scheduled-edit').enabled(!!this.current()&&this.data.active!==this.argument).onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor',this.argument))
    }else{
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_check')).width(G.Xxl).height(G.Xxl)
          .fillColor(!this.busy&&this.data.loaded?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary')).accessibilityLevel('no')
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
        .id('scheduled-save').accessibilityText($r('app.string.action_save')).enabled(!this.busy&&this.data.loaded).onClick(()=>{void this.save();})
    }
  }
  @Builder private body(){
    Column(){
      Column({space:this.name==='ScheduledTaskDetail'?0:G.Md}){
          if(this.name==='ScheduledTasks'){this.list()}
          else if(this.name==='ScheduledTaskEditor'){this.editor()}
          else if(this.current()){
            ForEach(this.data.tasks.filter((t:ScheduledTask)=>t.id===this.argument),(t:ScheduledTask)=>{
              this.detail(t)
            },(t:ScheduledTask)=>renderKey(t.id+'-'+this.data.active,t))
          }
          else{this.note($r('app.string.scheduled_detail_missing'))}
      }.padding(this.name==='ScheduledTaskDetail'?0:G.Lg).width('100%')
    }.width('100%')
  }
  build(){
    MiuixScaffoldPage({title:this.name==='ScheduledTasks'?$r('app.string.route_scheduled_tasks'):this.name==='ScheduledTaskDetail'?this.current()?.name||$r('app.string.route_scheduled_task_detail'):
      this.argument?$r('app.string.route_scheduled_task_edit'):$r('app.string.route_scheduled_task_new'),compactTitle:this.name==='ScheduledTaskDetail'||this.name==='ScheduledTaskEditor',pageColor:$r('app.color.pang_grouped_canvas'),
      onBack:()=>this.controller?.back(),actions:()=>{this.actions();},content:()=>{this.body();},overlayContent:()=>{this.warning();}})
  }
}
