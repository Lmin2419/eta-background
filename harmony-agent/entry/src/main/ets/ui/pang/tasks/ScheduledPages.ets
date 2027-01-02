// Ported from ui/screens/scheduled/{ScheduledTasksScreen,ScheduledTaskDetailScreen,ScheduledTaskEditorScreen}.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { presetDraft, schedulePreset, schedulePresets } from '../../../core/pang/tasks/schedulePresets';
import { DesktopConfirmDialog } from '../desktop/DesktopConfirmDialog';
import { ScheduleInlineDateTime } from '../base/ScheduleInlineDateTime';
import { operationCancelled } from '../../../core/operationCancellation';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { ReasoningEffort } from '../../../core/eta/protocol/providerTypes';
import { foundationReasoningChoices } from '../../../core/eta/foundationReasoningConfig';
import { EtaOverlayDropdownPreference, EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { i18n } from '@kit.LocalizationKit';
import { editedSchedule, previewSchedule, ScheduleFields, SchedulePreview } from '../../../core/pang/tasks/scheduleEditor';
import { scheduleDayShortName, toggleScheduleDay } from '../../../core/pang/tasks/scheduleWeekdays';
import { FoundationController } from '../../../core/foundation/controller';
import { openScheduledArchive } from '../../../core/pang/tasks/scheduledArchive';
import { activeTask,taskProgress,ScheduleSnapshot, emptyTasks, newTask, ScheduledTask, TaskDraft, TaskRecord } from '../../../core/pang/tasks/scheduledTasks';
import { Schedule, Trigger, dateLabel, timeLabel } from '../../../core/pang/tasks/schedule';
import { EtaControlDefaults as C } from '../../../core/eta/tokens';
import { PangShapes as R, PangSpacing as G, PangTypography as T } from '../../../core/eta/pangTokens';
import { ScheduleTimeline, deliveryPolicy, sessionPolicy, runState, runStamp } from './ScheduleTimeline';
import { schedulerWarning,taskRecordText,taskReadFailure } from './TaskNotices';
import { PersonalReminderBox } from './PersonalReminderBox';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference, EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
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
  @State private firstVisit:boolean=false;
  @State private toggleRevision:number=0;
  @State private showingLive:boolean=false;
  @State private liveAt:number=0;
  @State private task:TaskDraft=newTask();
  @State private plan:Schedule=newTask().schedule;
  @State private time:string='09:00';
  @State private once:string='';
  @State private interval:string='60';
  private timeoutChoices:number[]=[120,300,600,900,1800];
  private intervalChoices:number[]=[15,30,60,120,240,360,720];
  private cooldownChoices:number[]=[5,15,30,60,180];
  private primary:ModelOption|undefined;
  @State private wifiBusy:boolean=false;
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
  @State private successorPickerOpen:boolean=false;
  private triggerKinds:Trigger[]=['daily','weekdays','weekly','interval','once','cron','wifi'];
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    const service=this.controller?.ports.scheduled;
    if(!service){this.error=$r('app.string.port_task_missing');return;}
    this.unsubscribe=service.observe(()=>{
      this.data=service.snapshot();
      if(this.data.error!==this.dismissedNotice)this.dismissedNotice='';
    });
    if(this.name==='ScheduledTasks'){
      this.firstVisit=service.firstVisit();void service.checkHealth();
    }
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
    const selected=profiles?.profiles.find(p=>p.id===profiles?.selectedId);
    this.primary=options.find(m=>m.id===selected?.id&&m.model===selected?.model);

    const row=this.current();
    if(row)this.task=row;
    else if(this.argument&&!this.argument.startsWith('turn:')&&!schedulePreset(this.argument))this.error=$r('app.string.port_task_removed');
    else{
      if(this.argument.startsWith('turn:')){
        const prompt=this.controller?.taskPrompt(this.argument.slice(5));
        if(!prompt)this.error=$r('app.string.turn_no_prompt');
        else{this.task.prompt=prompt.slice(0,8000);this.task.name=prompt.split(/\r?\n/)[0].slice(0,24);}
      }
      const key=schedulePreset(this.argument);
      if(key){
        const manager=this.getUIContext().getHostContext()?.resourceManager;
        try{
          const name=service.sampleText('scheduled_preset_'+key+'_name')||manager?.getStringSync(this.presetName(key).id);
          const prompt=service.sampleText('scheduled_preset_'+key+'_prompt')||manager?.getStringSync(this.presetPrompt(key).id);
          if(!name||!prompt)throw Error('resources');
          this.task=presetDraft(key,name,prompt);
        }catch(_){this.controller?.log('ui','scheduled.preset.read');this.error=$r('app.string.pang_task_issue_load');}
      }
      this.task.schedule.interval=120;
      this.task.followDefault=!!this.primary;
      const first=this.primary||options[0];
      if(first){this.task.profileId=first.id;this.task.model=first.model;}
    }
    if(this.task.followDefault&&this.primary){
      this.task.profileId=this.primary.id;this.task.model=this.primary.model;
    }
    this.plan=this.task.schedule;
    this.time=timeLabel(this.plan.hour*60+this.plan.minute);this.once=dateLabel(this.plan.once);
    this.interval=String(this.plan.interval);
    if(!this.intervalChoices.includes(this.plan.interval))this.intervalChoices.push(this.plan.interval);
    if(!this.timeoutChoices.includes(this.task.timeout))this.timeoutChoices.push(this.task.timeout);
    if(!this.cooldownChoices.includes(this.plan.cooldown??30))this.cooldownChoices.push(this.plan.cooldown??30);
    this.start=timeLabel(this.plan.start);this.end=timeLabel(this.plan.end);this.windowMinutes=String(this.plan.window);
  }
  private confirmation:CustomDialogController|undefined;
  aboutToDisappear():void{
    this.confirmation?.close();this.confirmation=undefined;
    this.unsubscribe?.();this.unsubscribe=undefined;
  }
  private current():ScheduledTask|undefined{return this.data.tasks.find(t=>t.id===this.argument);}
  private scheduleTitle(task:TaskDraft):ResourceStr{
    const plan=task.schedule;
    const time=timeLabel(plan.hour*60+plan.minute);
    switch(plan.kind){
      case 'wifi':return $r('app.string.scheduled_schedule_wifi',plan.ssid||'');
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
      case 'interval':
        if(plan.interval<60)return $r('app.string.scheduled_summary_interval',plan.interval);
        if(plan.interval%60)return $r('app.string.scheduled_interval_hours_minutes',Math.floor(plan.interval/60),plan.interval%60);
        return $r('app.plural.scheduled_interval_hours',plan.interval/60,plan.interval/60);
      case 'cron':return $r('app.string.scheduled_summary_cron',plan.cron);
    }
    return '';
  }
  private next(task:ScheduledTask):ResourceStr{
    if(activeTask(this.data,task.id))return $r('app.string.pang_task_running_here');
    if(task.autoPaused)return $r('app.string.port_task_failed_paused');
    if(!task.enabled)return $r('app.string.port_task_paused');
    if(task.schedule.kind==='wifi')return this.waitingForWifi(task.schedule.cooldown??30);
    if(!task.next)return $r('app.string.port_task_ended');
    return task.alarm!==undefined?$r('app.string.port_task_alarm',dateLabel(task.next)):$r('app.string.port_task_next',dateLabel(task.next));
  }
  private waitingForWifi(minutes:number):Resource{
    const hours=minutes>0&&minutes%60===0,value=hours?minutes/60:minutes;
    const sample=this.controller?.ports.scheduled?.sampleText(hours?'scheduled_cooldown_hours':'scheduled_cooldown_minutes');
    try{
      const time=sample?sample.replace('%1$d',String(value)):
        this.getUIContext().getHostContext()?.resourceManager.getStringSync(this.duration(minutes).id,value);
      if(time)return $r('app.string.scheduled_event_waiting',time);
    }catch(_){this.controller?.log('ui','scheduled.wifi.wait');}
    return this.duration(minutes);
  }
  private modelIndex():number{return this.models.findIndex(m=>m.id===this.task.profileId&&m.model===this.task.model);}
  private successors():ScheduledTask[]{return this.data.tasks.filter(t=>t.id!==this.task.id);}
  private fields():ScheduleFields{
    return {plan:this.plan,once:this.once,interval:this.interval,time:this.time,start:this.start,end:this.end,
      windowMinutes:this.windowMinutes};
  }
  private previewLabel(preview:SchedulePreview):Resource{
    if(this.plan.kind==='wifi')return preview.issue?schedulerWarning(preview.issue):this.wifiPreview(this.plan);
    return preview.at===null?$r('app.string.pang_schedule_check_time'):$r('app.string.scheduled_next_run_prefix',dateLabel(preview.at));
  }
  private nextValue(at:number):ResourceStr{
    const now=Date.now(),then=new Date(at),today=new Date(now);
    const time=timeLabel(then.getHours()*60+then.getMinutes());
    if(at-now<=60000)return $r('app.string.scheduled_next_run_soon');
    if(then.toDateString()===today.toDateString()){
      const minutes=Math.floor((at-now)/60000);
      if(minutes<60){
        try{
          const label=this.getUIContext().getHostContext()?.resourceManager.getIntPluralStringValueSync(
            $r('app.plural.scheduled_next_run_in_minutes').id,minutes,minutes,time);
          if(label)return label;
        }catch(_){this.controller?.log('ui','scheduled.preview.minutes');}
      }
      return $r('app.string.scheduled_next_run_today',time);
    }
    today.setDate(today.getDate()+1);
    if(then.toDateString()===today.toDateString())return $r('app.string.scheduled_next_run_tomorrow',time);
    today.setDate(today.getDate()+1);
    if(then.toDateString()===today.toDateString())return $r('app.string.scheduled_next_run_day_after_tomorrow',time);
    return $r('app.string.scheduled_date_time_short',then.getMonth()+1,then.getDate(),time);
  }
  private currentPreview():SchedulePreview{return previewSchedule(this.fields(),Date.now());}
  @Builder private nextRunHint(){
    // Reserve the same two text lines for both the next time and a validation
    // error. Full validation details remain on the save warning and screen reader.
    if(this.currentPreview().at!==null){
      Text(){
        Span($r('app.string.scheduled_next_run_prefix',''))
        Span(this.nextValue(this.currentPreview().at??Date.now()))
      }.fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight)
        .fontColor($r('app.color.pang_text_secondary')).height('40fp').width('100%').id('scheduled-preview')
    }else{
      Text(this.previewLabel(this.currentPreview())).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight)
      .fontColor(this.currentPreview().issue!==''||this.currentPreview().at===null&&this.plan.kind!=='wifi'?$r('app.color.miuix_error'):$r('app.color.pang_text_secondary'))
      .height('40fp').width('100%').id('scheduled-preview')
      .accessibilityText(this.currentPreview().at===null&&this.plan.kind!=='wifi'?(this.currentPreview().issue?schedulerWarning(this.currentPreview().issue):$r('app.string.pang_task_issue_next')):this.previewLabel(this.currentPreview()))
    }
  }
  @Builder private successorChoices(){
    Menu(){
      MenuItem({content:$r('app.string.scheduled_chain_none')}).id('scheduled-then-none').selected(!this.task.then)
        .accessibilityText($r('app.string.scheduled_chain_none'))
        .onClick(()=>{this.successorPickerOpen=false;this.task.then='';this.error='';})
      ForEach(this.successors(),(task:ScheduledTask,index:number)=>{
        MenuItem({content:task.name}).id('scheduled-then-'+index).selected(task.id===this.task.then)
          .accessibilityText(task.name).onClick(()=>{this.successorPickerOpen=false;this.task.then=task.id;this.error='';})
      },(task:ScheduledTask)=>renderKey(task.id,task.name))
    }
  }
  private async save():Promise<void>{
    if(this.busy||!this.controller?.ports.scheduled)return;
    this.busy=true;this.error='';
    try{
      if(this.argument&&!this.argument.startsWith('turn:')&&!schedulePreset(this.argument)&&!this.current()){this.error=$r('app.string.port_task_removed');return;}
      if(!this.task.name.trim()||!this.task.prompt.trim()){this.error=$r('app.string.pang_scheduled_missing_fields');return;}
      if(this.modelIndex()<0){this.error=$r('app.string.port_task_add_model');return;}
      hideKeyboard(this.getUIContext());
      this.task.schedule=editedSchedule(this.fields());
      await this.controller.ports.scheduled.save(this.task);
      if(this.unsubscribe)this.controller.back();
    }catch(e){if(!operationCancelled(e))this.error=schedulerWarning(e instanceof Error?e.message:'');}
    finally{this.busy=false;}
  }
  private async toggle(task:ScheduledTask,on:boolean):Promise<void>{
    if(this.busy)return;this.busy=true;this.error='';
    try{await this.controller?.ports.scheduled?.toggle(task.id,on);}
    catch(e){
      this.toggleRevision++;
      if(operationCancelled(e))return;
      this.controller?.log('ui','scheduled.toggle');
      this.toast($r('app.string.scheduled_toggle_failed'));
      this.error=schedulerWarning(e instanceof Error?e.message:'');
    }finally{this.busy=false;}
  }
  private async remove():Promise<void>{
    this.busy=true;
    try{await this.controller?.ports.scheduled?.stopAndRemove(this.argument);if(this.unsubscribe)this.controller?.back();}
    catch(e){if(!operationCancelled(e))this.error=schedulerWarning(e instanceof Error?e.message:'');}finally{this.busy=false;}
  }
  private confirmRemove(task:ScheduledTask):void{
    this.confirmation=new CustomDialogController({
      builder:DesktopConfirmDialog({prefix:'scheduled-remove',title:$r('app.string.scheduled_action_delete_task'),
        summary:$r('app.string.scheduled_delete_dialog_message',task.name),action:$r('app.string.action_delete'),
        confirm:():void=>{if(this.current()?.id===task.id)void this.remove();}}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.confirmation.open();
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
    if(this.reminderError!==''||this.error!==''||(this.data.error!==''&&this.data.error!==this.dismissedNotice&&!(this.name==='ScheduledTasks'&&this.data.readFailures))){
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
  @Builder private taskMeta(task:ScheduledTask){
    if(activeTask(this.data,task.id)||task.autoPaused){
      Text(this.next(task)).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary'))
    }else if(task.history.length&&task.history[0].status!=='completed'){
      Text(){
        Span(runStamp(task.history[0].at))
        Span(' · ')
        Span(runState(task.history[0]))
        if(task.history[0].summary){
          Span(' · ')
          Span(taskRecordText(task.history[0]))
        }
      }.fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary'))
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
    }else{
      Row(){
        Text(this.scheduleTitle(task)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          .lineHeight(T.FootnoteLineHeight).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        Text(){
          Span(' · ')
          Span(deliveryPolicy(task))
          if(task.enabled&&task.next){
            Span(' · ')
            Span($r('app.string.scheduled_meta_next_run',''))
            Span(this.nextValue(task.next))
          }
        }.fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
      }.width('100%')
    }
  }
  @Builder private row(task:ScheduledTask){
    Row({space:G.Md}){
      Column({space:G.Xxs}){
        Text(task.name||$r('app.string.scheduled_untitled')).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight)
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
          .width('100%')
        this.taskMeta(task)
      }.layoutWeight(1).alignItems(HorizontalAlign.Start).constraintSize({minHeight:G.MinTouchTarget})
        .justifyContent(FlexAlign.Center).accessibilityDescription(!task.history.length&&task.enabled?
          $r('app.string.scheduled_status_awaiting_first_run'):!task.enabled?$r('app.string.scheduled_status_paused'):runState(task.history[0]))
        .onClick(()=>this.controller?.openLinePage('ScheduledTaskDetail',task.id))
      Toggle({type:ToggleType.Switch,isOn:task.enabled}).accessibilityText(task.name)
        .selectedColor($r('app.color.eta_settings_primary')).switchPointColor($r('app.color.miuix_on_primary'))
        .width(C.SwitchWidth).height(C.SwitchHeight).borderRadius(C.SwitchHeight/2).backgroundColor($r('app.color.miuix_secondary_variant'))
        .responseRegion({x:(C.SwitchWidth-G.MinTouchTarget)/2,y:(C.SwitchHeight-G.MinTouchTarget)/2,width:G.MinTouchTarget,height:G.MinTouchTarget}).enabled(!this.busy&&!activeTask(this.data,task.id))
        .onChange((v:boolean)=>{void this.toggle(task,v);})
    }.width('100%').padding({left:G.Lg,right:G.Lg,top:9,bottom:9})
  }
  private presetName(key:string):Resource{
    switch(key){
      case 'evening_briefing':return $r('app.string.scheduled_preset_evening_briefing_name');
      case 'morning_digest':return $r('app.string.scheduled_preset_morning_digest_name');
      case 'web_watcher':return $r('app.string.scheduled_preset_web_watcher_name');
      default:return $r('app.string.scheduled_preset_weekly_review_name');
    }
  }
  private presetPrompt(key:string):Resource{
    switch(key){
      case 'evening_briefing':return $r('app.string.scheduled_preset_evening_briefing_prompt');
      case 'morning_digest':return $r('app.string.scheduled_preset_morning_digest_prompt');
      case 'web_watcher':return $r('app.string.scheduled_preset_web_watcher_prompt');
      default:return $r('app.string.scheduled_preset_weekly_review_prompt');
    }
  }
  private presetTitle(key:string):Resource{
    switch(key){
      case 'evening_briefing':return $r('app.string.scheduled_preset_evening_briefing_title');
      case 'morning_digest':return $r('app.string.scheduled_preset_morning_digest_title');
      case 'web_watcher':return $r('app.string.scheduled_preset_web_watcher_title');
      default:return $r('app.string.scheduled_preset_weekly_review_title');
    }
  }
  private presetSubtitle(key:string):Resource{
    switch(key){
      case 'evening_briefing':return $r('app.string.scheduled_preset_evening_briefing_subtitle');
      case 'morning_digest':return $r('app.string.scheduled_preset_morning_digest_subtitle');
      case 'web_watcher':return $r('app.string.scheduled_preset_web_watcher_subtitle');
      default:return $r('app.string.scheduled_preset_weekly_review_subtitle');
    }
  }
  @Builder private presets(){
    ForEach(schedulePresets,(key:string,index:number)=>{
      if(index>0){EtaPreferenceDivider({hasLeading:false})}
      Row({space:G.Xxl}){
        Column({space:G.Xxs}){
          Text(this.presetTitle(key)).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight)
            .fontColor($r('app.color.pang_text_primary')).width('100%')
          Text(){
            Span(this.scheduleTitle(presetDraft(key,'','')))
            Span(' · ')
            Span(this.presetSubtitle(key))
          }.fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
        }.layoutWeight(1)
        Image($r('app.media.ic_miuix_basic_arrow_right')).width(G.Sm).height(14).fillColor($r('app.color.pang_text_secondary'))
          .accessibilityLevel('no')
      }.padding({left:G.Lg,right:G.Lg,top:G.Md,bottom:G.Md}).width('100%')
        .id('scheduled-preset-'+key).accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON)
        .onClick(()=>{this.controller?.openLinePage('ScheduledTaskEditor','preset:'+key);})
    },(key:string)=>key)
  }
  @Builder private healthIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_warning'),color:$r('app.color.eta_preference_orange')})
  }
  @Builder private healthAction(){
    Text($r('app.string.scheduled_health_notification_action')).fontSize(T.Subhead).fontWeight(FontWeight.Medium)
      .lineHeight(T.SubheadLineHeight+'fp').width('100%').fontColor($r('app.color.pang_text_primary'))
      .id('scheduled-health-action')
  }
  @Builder private health(){
    EtaArrowPreference({controlId:'scheduled-notifications',hasLeading:true,hasBottom:true,
      title:$r('app.string.scheduled_health_notification_title'),
      summary:$r('app.string.layout_scheduled_ed_health_notification_summary'),
      startAction:()=>{this.healthIcon()},bottomAction:()=>{this.healthAction()},
      onAction:()=>{void this.controller?.ports.scheduled?.openNotifications();}})
  }
  @Builder private taskRows(){
    ForEach(this.data.tasks,(t:ScheduledTask,index:number)=>{
      if(index>0){EtaPreferenceDivider({hasLeading:false})}
      this.row(t)
    },(t:ScheduledTask,index:number)=>renderKey(t.id+'-'+index+'-'+activeTask(this.data,t.id)+'-'+this.toggleRevision,t))
  }
  @Builder private plans(){
    if(this.firstVisit){
      Text($r('app.string.hig_schedule_tip')).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight)
        .fontColor($r('app.color.pang_text_secondary')).id('scheduled-intro-tip').width('100%')
        .padding({top:G.Sm,bottom:G.Sm,left:32,right:32})
    }
    if(this.data.notificationsOff){
      EtaPreferenceGroup({content:()=>{this.health()}})
    }
    if(this.data.tasks.length===0&&this.data.loaded){
      Text($r('app.string.layout_scheduled_intro')).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight)
        .fontColor($r('app.color.pang_text_secondary')).width('100%').padding({left:32,right:32,top:G.Sm,bottom:G.Sm})
        .id('scheduled-first').accessibilityRole(AccessibilityRoleType.BUTTON)
        .accessibilityText($r('app.string.route_scheduled_task_new')).onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor'))
        .responseRegion({x:0,y:-6,width:'100%',height:48})
    }else if(this.data.tasks.length){
      Text($r('app.string.scheduled_all_tasks',this.data.tasks.filter((t:ScheduledTask)=>t.enabled).length,this.data.tasks.length))
        .fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_tertiary'))
        .width('100%').id('scheduled-count').padding({left:32,right:32,bottom:G.Sm,top:4})
      EtaPreferenceGroup({content:()=>{this.taskRows()}})
    }
    Text($r('app.string.scheduled_quick_start')).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
      .fontColor($r('app.color.pang_text_secondary')).width('100%')
      .padding({left:G.Xxxl,right:G.Xxxl,top:G.Xs,bottom:G.Sm})
    EtaPreferenceGroup({content:()=>{this.presets()}})
    if(this.data.tasks.length){
      Text($r('app.string.layout_scheduled_intro')).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight)
        .fontColor($r('app.color.pang_text_secondary')).width('100%').padding({left:32,right:32,bottom:G.Lg})
    }
  }
  private async retryRead():Promise<void>{
    const service=this.controller?.ports.scheduled;
    if(this.busy||!service||!this.data.readFailures)return;
    this.busy=true;
    try{await service.load();await service.checkHealth();}
    finally{this.busy=false;}
  }
  @Builder private list(){
    if(this.data.readFailures){
      Column({space:G.Md}){
        Text(taskReadFailure(this.data.readFailures)).fontSize(T.Subhead).fontColor($r('app.color.miuix_error'))
          .width('100%').id('scheduled-load-error')
        Button($r('app.string.action_retry')).fontSize(T.Body).constraintSize({minHeight:G.MinTouchTarget})
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
          .id('scheduled-load-retry').enabled(!this.busy).onClick(()=>{void this.retryRead();})
      }.width('100%').padding(G.Lg)
    }else{this.plans()}
    if(this.controller?.ports.reminders){
      PersonalReminderBox({service:this.controller?.ports.reminders,onWarning:(message:ResourceStr)=>{this.reminderError=message;}})
    }
    if(this.data.tasks.length){this.limitations()}
  }
  private toast(message:Resource):void{
    if(!this.unsubscribe)return;
    try{this.getUIContext().getPromptAction().showToast({message});}
    catch(_){this.controller?.log('ui','scheduled.toast');}
  }
  private async clearMemo():Promise<void>{
    if(this.busy||!this.controller?.ports.scheduled)return;
    this.busy=true;this.error='';
    try{
      await this.controller.ports.scheduled.clearMemo(this.argument);
      this.toast($r('app.string.scheduled_toast_memo_cleared'));
    }catch(e){this.error=schedulerWarning(e instanceof Error?e.message:'');}
    finally{this.busy=false;}
  }
  private confirmMemo():void{
    const taskId=this.argument;
    this.confirmation=new CustomDialogController({
      builder:DesktopConfirmDialog({prefix:'scheduled-memo',title:$r('app.string.scheduled_clear_memo_dialog_title'),
        summary:$r('app.string.scheduled_clear_memo_dialog_message'),action:$r('app.string.scheduled_action_clear'),
        confirm:():void=>{if(this.current()?.id===taskId)void this.clearMemo();}}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.confirmation.open();
  }
  private async runOrStop(task:ScheduledTask,running:boolean):Promise<void>{
    const service=this.controller?.ports.scheduled;
    if(!service||!this.current()){this.toast($r('app.string.scheduled_toast_task_not_found'));return;}
    if(running){
      if(activeTask(service.snapshot(),task.id)){
        service.stop(task.id);this.toast($r('app.string.scheduled_toast_stopping'));
      }
      return;
    }
    if(activeTask(service.snapshot(),task.id)){this.toast($r('app.string.scheduled_toast_already_running'));return;}
    try{
      let launched=false;
      await service.run(task.id,'manual','',1,'',()=>{
        launched=true;this.toast($r('app.string.pang_task_manual_started'));
      });
      if(!launched)this.toast(this.current()?$r('app.string.scheduled_toast_already_running'):$r('app.string.scheduled_toast_task_not_found'));
    }catch(error){if(!operationCancelled(error)){this.controller?.log('ui','scheduled.manual.run');this.error=$r('app.string.port_task_log_failed');}}
  }
  private modelName(task:ScheduledTask):ResourceStr{
    if(task.followDefault)return $r('app.string.scheduled_model_follow_default');
    const profile=this.controller?.ports.profiles.document.profiles.find(p=>p.id===task.profileId);
    const model=profile?.metadata?.find(m=>m.id===task.model);
    if(profile&&profile.isEnabled!==false&&profile.models?.includes(task.model)&&model?.enabled!==false)
      return profile.name+' / '+(model?.name||task.model);
    return $r('app.string.scheduled_model_unavailable_fallback');
  }
  private async openResult(run:TaskRecord):Promise<void>{
    if(run.status==='running'&&activeTask(this.data,this.argument)){
      this.liveAt=run.at;this.showingLive=true;return;
    }
    this.showingLive=false;
    if(!await openScheduledArchive(this.controller,run.conversationId)&&this.unsubscribe){
      // The original run stays visible. Its conversation may have been removed independently.
      this.toast($r('app.string.scheduled_run_no_conversation'));
    }
  }
  @Builder private livePanel(){
    Scroll(){
      Column({space:G.Md}){
        ForEach(this.data.tasks.filter((t:ScheduledTask)=>t.id===this.argument),(t:ScheduledTask)=>{
          Text(t.prompt).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
          ForEach(t.history.filter((r:TaskRecord)=>r.at===this.liveAt),(r:TaskRecord)=>{
            Text(runState(r)).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
            if(r.status==='running'){
              if(taskProgress(this.data,this.argument)){
                Text(taskProgress(this.data,this.argument)).width('100%').fontSize(T.Body).copyOption(CopyOptions.InApp)
                  .fontColor($r('app.color.pang_text_primary')).id('scheduled-current-output')
              }else{LoadingProgress().width(32).height(32)}
              Button($r('app.string.scheduled_action_stop')).id('scheduled-live-stop')
                .onClick(()=>{void this.runOrStop(t,true);})
            }else{
              Text(taskRecordText(r)).width('100%').fontSize(T.Body).copyOption(CopyOptions.InApp)
                .fontColor($r('app.color.pang_text_primary'))
              if(r.conversationId){
                Button($r('app.string.scheduled_timeline_tap_conversation')).onClick(()=>{void this.openResult(r);})
              }
            }
          },(r:TaskRecord)=>renderKey(String(r.at),r))
        },(t:ScheduledTask)=>renderKey(t.id,t.history[0]))
      }.width('100%').padding(G.Lg)
    }.width('100%').constraintSize({maxHeight:560}).align(Alignment.Top)
  }
  @Builder private timeline(t:ScheduledTask){
    ForEach(t.history,(r:TaskRecord,i:number)=>{
      if(i>0){EtaPreferenceDivider({hasLeading:false})}
      ScheduleTimeline({run:r,runIndex:i,live:r.status==='running'&&activeTask(this.data,t.id),
        onOpen:(run:TaskRecord)=>{void this.openResult(run);}})
    },(r:TaskRecord,i:number)=>renderKey(String(i),r))
  }
  @Builder private memo(t:ScheduledTask){
    Column(){this.note(t.memo?.slice(0,1200)||'')}.padding(G.Lg).width('100%').id('scheduled-memo')
    EtaPreferenceDivider({hasLeading:false})
    EtaArrowPreference({controlId:'scheduled-clear-memo',title:$r('app.string.scheduled_action_clear_memo'),
      isEnabled:!activeTask(this.data,t.id)&&!this.busy,onAction:()=>this.confirmMemo()})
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
      checked:t.enabled,isEnabled:!this.busy&&!activeTask(this.data,t.id),hasLeading:true,
      startAction:()=>{this.actionIcon($r('app.media.pang_symbol_schedule'))},
      onCheckedChange:(enabled:boolean)=>{void this.toggle(t,enabled);}})
    if(t.then){
      EtaPreferenceDivider()
      this.information($r('app.media.ic_rounded_schedule'),
        $r('app.string.scheduled_chain_detail',this.data.tasks.find((item:ScheduledTask)=>item.id===t.then)?.name||''),
        $r('app.string.scheduled_chain_hint',5))
    }
    if(t.autoPaused){
      EtaPreferenceDivider()
      this.information($r('app.media.ic_rounded_schedule'),$r('app.string.scheduled_auto_paused_title'),
        $r('app.string.port_task_failed_paused'))
    }
    EtaPreferenceDivider()
    EtaArrowPreference({controlId:'scheduled-run',isEnabled:!this.busy,
      title:activeTask(this.data,t.id)?$r('app.string.scheduled_action_stop'):$r('app.string.scheduled_action_run_now'),
      summary:activeTask(this.data,t.id)?$r('app.string.scheduled_action_stop_summary'):$r('app.string.pang_schedule_run_summary'),
      hasLeading:true,startAction:()=>{this.actionIcon(activeTask(this.data,t.id)?$r('app.media.ic_rounded_stop'):$r('app.media.ic_rounded_play_arrow'))},
      onAction:()=>{void this.runOrStop(t,activeTask(this.data,t.id));}})
  }
  @Builder private badgeSummary(t:ScheduledTask,tools:boolean){
    Row({space:G.Lg}){
      EtaPreferenceIcon({icon:tools?$r('app.media.ic_rounded_tune'):$r('app.media.ic_rounded_notifications')})
      Column({space:G.Xxs}){
        this.label(tools?$r('app.string.scheduled_detail_field_capabilities'):$r('app.string.scheduled_detail_field_notify_session'))
        Text(){
          if(!tools){
            Span(deliveryPolicy(t))
            Span(' · ')
            Span(t.progress?$r('app.string.scheduled_progress_badge_show_full'):$r('app.string.scheduled_progress_badge_silent'))
            Span(' · ')
            Span(sessionPolicy(t))
          }else{
            if(!t.mcpTools&&!t.webTools){Span($r('app.string.scheduled_cap_none'))}
            if(t.webTools){Span($r('app.string.scheduled_cap_short_browser'))}
            if(t.webTools&&t.mcpTools){Span(' · ')}
            if(t.mcpTools){Span($r('app.string.scheduled_ed_cap_mcp'))}
          }
        }.fontSize(T.Subhead).lineHeight(T.SubheadLineHeight).width('100%').fontColor($r('app.color.pang_text_secondary'))
      }.layoutWeight(1)
    }.width('100%').constraintSize({minHeight:G.RowWithSummaryMinHeight})
      .padding({left:G.Lg,right:G.Lg,top:G.Md,bottom:G.Md})
  }
  @Builder private configuration(t:ScheduledTask){
    this.information($r('app.media.pang_symbol_chat'),$r('app.string.scheduled_field_prompt'),t.prompt)
    EtaPreferenceDivider()
    this.information($r('app.media.ic_rounded_cloud'),$r('app.string.scheduled_field_model'),this.modelName(t))
    EtaPreferenceDivider()
    this.badgeSummary(t,false)
    EtaPreferenceDivider()
    this.badgeSummary(t,true)
  }
  @Builder private emptyTimeline(){
    Column(){this.note($r('app.string.scheduled_detail_timeline_empty'))}.padding(G.Lg)
  }
  @Builder private detail(t:ScheduledTask){
    EtaPreferenceGroup({content:()=>{this.detailControls(t)}})
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_detail_section_config')})
    EtaPreferenceGroup({content:()=>{this.configuration(t)}})
    if(t.memo?.trim()){
      EtaPreferenceGroupTitle({title:$r('app.string.scheduled_detail_memo_title_with_hint')})
      EtaPreferenceGroup({content:()=>{this.memo(t)}})
    }
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_detail_section_timeline')})
    if(!t.history.length){
      EtaPreferenceGroup({content:()=>{this.emptyTimeline()}})
    }else{
      EtaPreferenceGroup({content:()=>{this.timeline(t)}})
        .bindSheet($$this.showingLive,this.livePanel,{height:SheetSize.FIT_CONTENT,title:{title:t.name}})
    }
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
        .enabled(!this.busy).onClick(()=>this.confirmRemove(t))
    }.padding({left:G.Lg,right:G.Lg,bottom:G.Lg}).width('100%')
  }
  @Builder private modelChoices(){
    Menu(){
      if(this.primary){
        MenuItem({content:$r('app.string.scheduled_model_follow_default_named',this.primary.label)})
          .id('scheduled-model-default').selected(!!this.task.followDefault)
          .onClick(()=>{if(this.primary)this.chooseModel(this.primary,true);})
      }
      ForEach(this.models,(option:ModelOption,index:number)=>{
        MenuItem({content:option.label}).id('scheduled-model-'+index).selected(!this.task.followDefault&&index===this.modelIndex())
          .accessibilityText(option.label)
          .onClick(()=>{
            this.chooseModel(option,false);
          })
      },(option:ModelOption)=>renderKey(option.id,option.model))
    }
  }
  private triggerTitle(kind:Trigger):Resource{
    switch(kind){
      case 'wifi':return $r('app.string.scheduled_trigger_wifi');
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
  private chooseModel(option:ModelOption,follow:boolean):void{
    this.modelPickerOpen=false;
    this.task.profileId=option.id;this.task.model=option.model;this.task.followDefault=follow;
    if(this.task.effort&&!this.efforts().includes(this.task.effort))this.task.effort=undefined;
    this.error='';
  }
  private efforts():ReasoningEffort[]{
    const profile=this.controller?.ports.profiles.document.profiles.find(p=>p.id===this.task.profileId);
    return profile?foundationReasoningChoices(profile,this.task.model):[];
  }
  private effortLabel(value:ReasoningEffort):Resource{
    switch(value){
      case 'off':return $r('app.string.eta_effort_off');
      case 'default':return $r('app.string.scheduled_effort_model_default');
      case 'minimal':return $r('app.string.eta_effort_minimal');
      case 'low':return $r('app.string.eta_effort_low');
      case 'medium':return $r('app.string.eta_effort_medium');
      case 'high':return $r('app.string.eta_effort_high');
      case 'xhigh':return $r('app.string.eta_effort_xhigh');
      case 'max':return $r('app.string.eta_effort_max');
    }
  }
  private effortItems():EtaDropdownItem[]{
    const items:EtaDropdownItem[]=[new EtaDropdownItem('follow',$r('app.string.scheduled_effort_follow_default'))];
    this.efforts().forEach((v:ReasoningEffort)=>{items.push(new EtaDropdownItem(v,this.effortLabel(v)));});
    return items;
  }
  private duration(minutes:number):Resource{
    return minutes>0&&minutes%60===0?$r('app.string.scheduled_cooldown_hours',minutes/60):
      $r('app.string.scheduled_cooldown_minutes',minutes);
  }
  private durationItems(values:number[]):EtaDropdownItem[]{
    return values.map((v:number)=>new EtaDropdownItem(String(v),this.duration(v)));
  }
  private timeoutItems():EtaDropdownItem[]{
    const items:EtaDropdownItem[]=[new EtaDropdownItem('120',$r('app.string.scheduled_timeout_2m')),
      new EtaDropdownItem('300',$r('app.string.scheduled_timeout_5m_recommended')),
      new EtaDropdownItem('600',$r('app.string.scheduled_timeout_10m')),
      new EtaDropdownItem('900',$r('app.string.scheduled_timeout_15m')),
      new EtaDropdownItem('1800',$r('app.string.scheduled_ed_timeout_30m'))];
    if(this.timeoutChoices.length>5){
      const previous=this.timeoutChoices[5];
      items.push(new EtaDropdownItem(String(previous),String(previous)+' s'));
    }
    return items;
  }
  private wifiPreview(plan:Schedule):Resource{
    const manager=this.getUIContext().getHostContext()?.resourceManager;
    const minutes=plan.cooldown??30;
    const service=this.controller?.ports.scheduled;
    const sample=service?.sampleText('scheduled_schedule_wifi');
    if(sample&&service){
      const hours=minutes>0&&minutes%60===0;
      const gap=service.sampleText(hours?'scheduled_cooldown_hours':'scheduled_cooldown_minutes');
      return $r('app.string.scheduled_event_preview',sample.replace('%1$s',plan.ssid||''),gap.replace('%1$d',String(hours?minutes/60:minutes)));
    }
    try{
      const when=manager?.getStringSync($r('app.string.scheduled_schedule_wifi').id,plan.ssid||'');
      const gap=manager?.getStringSync(this.duration(minutes).id,minutes>0&&minutes%60===0?minutes/60:minutes);
      if(when&&gap)return $r('app.string.scheduled_event_preview',when,gap);
    }catch(_){this.controller?.log('ui','scheduled.wifi.label');}
    return $r('app.string.scheduled_schedule_wifi',plan.ssid||'');
  }
  private async fillWifi():Promise<void>{
    const service=this.controller?.ports.scheduled;
    if(!service||this.wifiBusy)return;
    hideKeyboard(this.getUIContext());
    this.wifiBusy=true;this.error='';
    const previous=this.plan.ssid;
    try{
      const ssid=await service.currentWifi();
      if(this.unsubscribe&&this.plan.kind==='wifi'&&this.plan.ssid===previous)this.plan.ssid=ssid;
    }catch(e){if(this.unsubscribe&&this.plan.kind==='wifi'&&this.plan.ssid===previous)this.error=schedulerWarning(e instanceof Error?e.message:'WIFI_FAILED');}
    finally{this.wifiBusy=false;}
  }
  @Builder private cloudIcon(){EtaPreferenceIcon({icon:$r('app.media.ic_rounded_cloud')})}
  @Builder private cooldownIcon(){EtaPreferenceIcon({icon:$r('app.media.ic_rounded_schedule')})}
  @Builder private wifiIcon(){EtaPreferenceIcon({icon:$r('app.media.ic_rounded_wifi')})}
  @Builder private noticeIcon(){EtaPreferenceIcon({icon:$r('app.media.ic_rounded_notifications')})}
  @Builder private modelSettings(){
    if(this.models.length){
      EtaArrowPreference({controlId:'scheduled-model',title:$r('app.string.scheduled_field_model'),
        summary:this.models[this.modelIndex()]?.label||$r('app.string.port_model_choose'),holding:this.modelPickerOpen,
        hasLeading:true,startAction:()=>{this.cloudIcon()},
        onAction:()=>{hideKeyboard(this.getUIContext());this.modelPickerOpen=!this.modelPickerOpen;}})
        .bindMenu(this.modelPickerOpen,this.modelChoices,{onDisappear:()=>{this.modelPickerOpen=false;}})
      if(this.efforts().length){
        EtaPreferenceDivider()
        EtaOverlayDropdownPreference({controlId:'scheduled-effort',title:$r('app.string.scheduled_ed_reasoning_effort'),
          items:this.effortItems(),selectedIndex:this.task.effort?this.efforts().indexOf(this.task.effort)+1:0,
          onSelectedIndexChange:(i:number)=>{this.task.effort=i?this.efforts()[i-1]:undefined;}})
      }
    }else{
      this.label($r('app.string.scheduled_field_model'))
      this.note($r('app.string.port_model_enable'))
    }
  }
  @Builder private scheduleSettings(){
    EtaPreferenceRow({controlId:'scheduled-kind',title:$r('app.string.schedule_trigger_kind'),
      hasActions:true,endActions:()=>{this.choiceValue(true)},holding:this.triggerPickerOpen,
      onAction:()=>{hideKeyboard(this.getUIContext());this.triggerPickerOpen=!this.triggerPickerOpen;}})
      .bindMenu(this.triggerPickerOpen,this.triggerChoices,{onDisappear:()=>{this.triggerPickerOpen=false;}})
    EtaPreferenceDivider({hasLeading:false})
    if(this.plan.kind==='once'){
      ScheduleInlineDateTime({prefix:'task-',title:$r('app.string.scheduled_editor_section_schedule'),
        date:this.once.slice(0,10),clock:this.once.slice(11),
        onClock:(v:string)=>{this.once=this.once.slice(0,11)+v;},onDate:(v:string)=>{this.once=v+this.once.slice(10);}})
    }else if(this.plan.kind==='interval'){
      EtaOverlayDropdownPreference({controlId:'scheduled-interval',title:$r('app.string.scheduled_trigger_interval'),
        items:this.durationItems(this.intervalChoices),selectedIndex:this.intervalChoices.indexOf(Number(this.interval)),
        onSelectedIndexChange:(i:number)=>{this.interval=String(this.intervalChoices[i]);}})
    }else if(this.plan.kind==='wifi'){
      Column(){
        Column(){
          if(this.plan.ssid){
            Text($r('app.string.scheduled_wifi_ssid_label')).fontSize(11).lineHeight('14fp')
              .fontColor($r('app.color.pang_text_secondary')).width('100%')
          }
          TextInput({text:this.plan.ssid||'',placeholder:$r('app.string.scheduled_wifi_ssid_label')})
          .enterKeyType(EnterKeyType.Done).onSubmit(()=>{hideKeyboard(this.getUIContext());})
            .padding(0).height(this.plan.ssid?'27fp':'41fp').fontSize(T.Body).backgroundColor(Color.Transparent)
            .fontColor($r('app.color.pang_text_primary')).id('scheduled-wifi').maxLength(64)
            .accessibilityText($r('app.string.scheduled_wifi_ssid_label'))
            .onChange((v:string)=>{this.plan.ssid=v;this.error='';})
        }.padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Sm}).width('100%')
          .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(14).id('scheduled-wifi-frame')
          .onClick(()=>this.getUIContext().getFocusController().requestFocus('scheduled-wifi'))
      }.width('100%').padding({left:G.Lg,right:G.Lg,top:13,bottom:14})
      EtaPreferenceDivider({hasLeading:false})
      EtaArrowPreference({controlId:'scheduled-fill-wifi',title:$r('app.string.scheduled_wifi_use_current'),
        hasLeading:true,startAction:()=>{this.wifiIcon()},isEnabled:!this.wifiBusy,
        onAction:()=>{hideKeyboard(this.getUIContext());void this.fillWifi();}})
        .accessibilityDescription($r('app.string.pang_schedule_wifi_foreground'))
      EtaPreferenceDivider({hasLeading:true})
      Row({space:G.Lg}){
        EtaPreferenceIcon({icon:$r('app.media.ic_rounded_info')})
        Column({space:G.Xxs}){
          Text($r('app.string.pang_schedule_wifi_purpose')).fontSize(T.RowTitle).lineHeight('22fp')
            .fontColor($r('app.color.pang_text_primary')).width('100%')
          Text($r('app.string.pang_schedule_wifi_foreground')).id('scheduled-wifi-purpose')
            .fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontColor($r('app.color.pang_text_secondary')).width('100%')
        }.layoutWeight(1)
      }.width('100%').padding({left:G.Lg,right:G.Lg,top:10,bottom:10})
      EtaPreferenceDivider({hasLeading:true})
      EtaOverlayDropdownPreference({controlId:'scheduled-gap',title:$r('app.string.scheduled_event_cooldown'),
        hasLeading:true,startAction:()=>{this.cooldownIcon()},
        items:this.durationItems(this.cooldownChoices),selectedIndex:this.cooldownChoices.indexOf(this.plan.cooldown??30),
        onSelectedIndexChange:(i:number)=>{this.plan.cooldown=this.cooldownChoices[i];}})
    }else if(this.plan.kind==='cron'){
      Column({space:G.Md}){
        this.note($r('app.string.scheduled_ed_cron_label'))
        TextInput({text:this.plan.cron})
          .enterKeyType(EnterKeyType.Done).onSubmit(()=>{hideKeyboard(this.getUIContext());}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-cron')
          .accessibilityText($r('app.string.scheduled_ed_cron_label')).maxLength(120).onChange((v:string)=>{this.plan.cron=v;})
      }.padding(G.Lg).width('100%')
    }else{
      if(this.plan.kind==='weekly'){
        Flex({wrap:FlexWrap.Wrap}){ForEach([1,2,3,4,5,6,7],(day:number)=>{this.weekday(day)})}
          .width('100%').padding({left:G.Lg,right:G.Lg})
        EtaPreferenceDivider({hasLeading:false})
      }
      ScheduleInlineDateTime({prefix:'task-',clock:this.time,onClock:(v:string)=>{this.time=v;}})
    }
    EtaPreferenceDivider({hasLeading:false})
    Column(){this.nextRunHint()}.width('100%').padding({left:G.Lg,right:G.Lg,top:G.Xs,bottom:G.Xs})
  }
  @Builder private deliverySettings(){
    EtaOverlayDropdownPreference({controlId:'scheduled-delivery',title:$r('app.string.scheduled_ed_field_notify'),
      items:[new EtaDropdownItem('always',$r('app.string.scheduled_delivery_option_always')),
        new EtaDropdownItem('on_change',$r('app.string.scheduled_delivery_option_on_change')),
        new EtaDropdownItem('silent',$r('app.string.scheduled_delivery_option_silent'))],
      selectedIndex:this.task.delivery==='silent'?2:this.task.delivery==='on_change'?1:0,
      hasLeading:true,startAction:()=>{this.noticeIcon()},
      onSelectedIndexChange:(i:number)=>{this.task.delivery=i===2?'silent':i===1?'on_change':'always';}})
    EtaPreferenceDivider()
    EtaOverlayDropdownPreference({controlId:'scheduled-session',title:$r('app.string.scheduled_ed_field_conversation'),
      items:[new EtaDropdownItem('isolated',$r('app.string.scheduled_session_option_isolated')),
        new EtaDropdownItem('dedicated',$r('app.string.scheduled_ed_session_dedicated'))],
      selectedIndex:this.task.session==='dedicated'?1:0,hasLeading:true,
      startAction:()=>{this.actionIcon($r('app.media.ic_rounded_calendar_month'))},
      onSelectedIndexChange:(i:number)=>{this.task.session=i?'dedicated':'isolated';}})
    EtaPreferenceDivider({hasLeading:false})
    EtaSwitchPreference({controlId:'scheduled-progress',title:$r('app.string.scheduled_editor_show_progress_title'),
      summary:$r('app.string.pang_schedule_progress_foreground'),checked:!!this.task.progress,
      onCheckedChange:(v:boolean)=>{this.task.progress=v;}})
  }
  @Builder private advancedSettings(){
    if(this.plan.kind!=='wifi'&&this.plan.kind!=='once'){
      EtaOverlayDropdownPreference({controlId:'scheduled-misfire',title:$r('app.string.scheduled_ed_misfire'),
        items:[new EtaDropdownItem('catchup',$r('app.string.scheduled_misfire_option_catchup')),
          new EtaDropdownItem('skip',$r('app.string.scheduled_misfire_option_skip'))],
        selectedIndex:this.plan.catchUp?0:1,
        onSelectedIndexChange:(i:number)=>{this.plan.catchUp=!i;this.windowMinutes='180';}})
      EtaPreferenceDivider({hasLeading:false})
    }
    EtaSwitchPreference({controlId:'scheduled-quiet',title:$r('app.string.scheduled_ed_quiet_hours'),
      summary:this.start==='23:00'&&this.end==='07:30'?$r('app.string.scheduled_ed_quiet_hours_summary'):this.start+'–'+this.end,
      checked:this.plan.quiet,onCheckedChange:(v:boolean)=>{this.plan.quiet=v;}})
    if(this.plan.quiet){
      Row({space:G.Sm}){
        TextInput({text:this.start})
          .enterKeyType(EnterKeyType.Done).onSubmit(()=>{hideKeyboard(this.getUIContext());}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-start').accessibilityText($r('app.string.pang_schedule_quiet_start')).layoutWeight(1).onChange((v:string)=>{this.start=v;})
        Text('–').fontColor($r('app.color.pang_text_secondary'))
        TextInput({text:this.end})
          .enterKeyType(EnterKeyType.Done).onSubmit(()=>{hideKeyboard(this.getUIContext());}).constraintSize({minHeight:G.MinTouchTarget}).id('scheduled-end').accessibilityText($r('app.string.pang_schedule_quiet_end')).layoutWeight(1).onChange((v:string)=>{this.end=v;})
      }.padding({left:G.Lg,right:G.Lg})
    }
    EtaPreferenceDivider({hasLeading:false})
    EtaOverlayDropdownPreference({controlId:'scheduled-timeout',title:$r('app.string.scheduled_ed_timeout'),
      items:this.timeoutItems(),selectedIndex:this.timeoutChoices.indexOf(this.task.timeout),
      onSelectedIndexChange:(i:number)=>{this.task.timeout=this.timeoutChoices[i];}})
    EtaPreferenceDivider({hasLeading:false})
    EtaSwitchPreference({controlId:'scheduled-enabled',title:$r('app.string.scheduled_detail_enable_schedule_title'),
      checked:this.task.enabled,onCheckedChange:(v:boolean)=>{this.task.enabled=v;}})
    if(this.plan.kind!=='wifi'){
      EtaPreferenceDivider({hasLeading:false})
      EtaSwitchPreference({controlId:'scheduled-remind',title:$r('app.string.port_remind_next'),summary:$r('app.string.port_remind_note'),
        checked:this.task.remind,onCheckedChange:(v:boolean)=>{this.task.remind=v;}})
    }
  }
  @Builder private taskContent(){
    Column({space:G.Md}){
      Column(){
        if(this.task.name){
          Text($r('app.string.scheduled_editor_name_label')).fontSize(11).lineHeight(14)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
        }
        TextInput({text:this.task.name,placeholder:$r('app.string.scheduled_editor_name_label_with_example')})
          .enterKeyType(EnterKeyType.Done).onSubmit(()=>{hideKeyboard(this.getUIContext());})
          .padding(0).height(this.task.name?'27fp':'41fp').fontSize(T.Body).backgroundColor(Color.Transparent)
          .fontColor($r('app.color.pang_text_primary')).maxLength(80).id('scheduled-name')
          .accessibilityText($r('app.string.scheduled_editor_name_label')).onChange((v:string)=>{this.task.name=v;this.error='';})
      }.padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Sm}).width('100%')
        .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(14).id('scheduled-name-frame')
        .onClick(()=>{this.getUIContext().getFocusController().requestFocus('scheduled-name');})
      Column(){
        if(this.task.prompt){
          Text($r('app.string.scheduled_editor_prompt_label')).fontSize(11).lineHeight(14)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
        }
        TextArea({text:this.task.prompt,placeholder:$r('app.string.scheduled_ed_prompt_label')})
          .enterKeyType(EnterKeyType.NEW_LINE).constraintSize({minHeight:this.task.prompt?'100fp':'114fp',maxHeight:'250fp'})
          .padding(0).lineHeight(25).fontSize(T.Body).backgroundColor(Color.Transparent)
          .fontColor($r('app.color.pang_text_primary')).maxLength(8000).id('scheduled-prompt')
          .accessibilityText($r('app.string.scheduled_field_prompt')).onChange((v:string)=>{this.task.prompt=v;this.error='';})
      }.padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Sm}).width('100%')
        .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(14).id('scheduled-prompt-frame')
        .onClick(()=>{this.getUIContext().getFocusController().requestFocus('scheduled-prompt');})
    }.padding(G.Lg).width('100%')
  }
  private selectedChoice(trigger:boolean):ResourceStr{
    if(trigger)return this.triggerTitle(this.plan.kind);
    return this.successors().find((t:ScheduledTask)=>t.id===this.task.then)?.name||$r('app.string.scheduled_chain_none');
  }
  @Builder private choiceValue(trigger:boolean){
    Row({space:G.Sm}){
      Text(this.selectedChoice(trigger)).id(trigger?'scheduled-kind-value':'scheduled-then-value')
        .fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).flexShrink(1)
      Image($r('app.media.ic_miuix_basic_arrow_up_down')).width(10).height(16)
        .fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
    }
  }
  @Builder private linkIcon(){
    Path().width(24).height(24).commands('M 10 7 L 8 7 A 5 5 0 1 0 8 17 L 10 17 M 14 7 L 16 7 A 5 5 0 1 1 16 17 L 14 17 M 8 12 L 16 12')
      .strokeWidth(2).stroke($r('app.color.pang_text_secondary')).fill(Color.Transparent).accessibilityLevel('no')
  }
  @Builder private successorSettings(){
    Column(){
    EtaPreferenceRow({controlId:'scheduled-then',title:$r('app.string.scheduled_chain_then'),
      summary:$r('app.string.scheduled_chain_hint',5),hasLeading:true,startAction:()=>{this.linkIcon()},
      hasActions:true,endActions:()=>{this.choiceValue(false)},
      holding:this.successorPickerOpen,onAction:()=>{hideKeyboard(this.getUIContext());this.successorPickerOpen=!this.successorPickerOpen;}})
      .bindMenu(this.successorPickerOpen,this.successorChoices,{onDisappear:()=>{this.successorPickerOpen=false;}})
    }.width('100%').padding({top:G.Xs,bottom:G.Xs})
  }
  @Builder private chargingSettings(){
      EtaSwitchPreference({controlId:'scheduled-charging',title:$r('app.string.scheduled_only_charging'),
        summary:$r('app.string.scheduled_charging_hint'),checked:!!this.plan.charging,
        onCheckedChange:(v:boolean)=>{this.plan.charging=v;}})
  }
  @Builder private toolsSettings(){
      EtaSwitchPreference({controlId:'scheduled-web',title:$r('app.string.scheduled_cap_short_browser'),checked:!!this.task.webTools,
        onCheckedChange:(v:boolean)=>{this.task.webTools=v;}})
      EtaPreferenceDivider({hasLeading:false})
      EtaSwitchPreference({controlId:'scheduled-mcp',title:$r('app.string.scheduled_ed_cap_mcp'),
        summary:$r('app.string.pang_schedule_readonly'),checked:!!this.task.mcpTools,
        onCheckedChange:(v:boolean)=>{this.task.mcpTools=v;}})
  }
  @Builder private editor(){
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_editor_section_content')})
    EtaPreferenceGroup({content:()=>{this.taskContent()}})
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_editor_section_schedule')})
    EtaPreferenceGroup({content:()=>{this.scheduleSettings()}})
    EtaPreferenceGroup({content:()=>{this.successorSettings()}})
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_ed_section_delivery')})
    EtaPreferenceGroup({content:()=>{this.deliverySettings()}})
    EtaPreferenceGroup({content:()=>{this.chargingSettings()}})
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_ed_section_model')})
    EtaPreferenceGroup({content:()=>{this.modelSettings()}})
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_ed_section_tools')})
    EtaPreferenceGroup({content:()=>{this.toolsSettings()}})
    EtaPreferenceGroupTitle({title:$r('app.string.scheduled_ed_section_advanced')})
    EtaPreferenceGroup({content:()=>{this.advancedSettings()}})
    this.limitations()
  }
  @Builder private actions(){
    if(this.name==='ScheduledTasks'){
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_add')).width(G.Xxl).height(G.Xxl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
        .margin({right:G.Xs}).accessibilityText($r('app.string.route_scheduled_task_new')).id('scheduled-new').enabled(this.data.loaded)
        .onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor'))
    }else if(this.name==='ScheduledTaskDetail'){
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_edit')).width(G.Xxl).height(G.Xxl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
        .accessibilityText($r('app.string.action_edit')).id('scheduled-edit').enabled(!!this.current()&&!activeTask(this.data,this.argument)).onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor',this.argument))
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
      Column(){
          if(this.name==='ScheduledTasks'){this.list()}
          else if(this.name==='ScheduledTaskEditor'){this.editor()}
          else if(this.current()){
            ForEach(this.data.tasks.filter((t:ScheduledTask)=>t.id===this.argument),(t:ScheduledTask)=>{
              this.detail(t)
            },(t:ScheduledTask)=>renderKey(t.id+'-'+activeTask(this.data,t.id)+'-'+this.toggleRevision,t))
          }
          else{this.note($r('app.string.scheduled_detail_missing'))}
      }.width('100%')
    }.width('100%')
  }
  build(){
    MiuixScaffoldPage({tightTitle:this.name==='ScheduledTasks',title:this.name==='ScheduledTasks'?$r('app.string.route_scheduled_tasks'):this.name==='ScheduledTaskDetail'?this.current()?.name||$r('app.string.route_scheduled_task_detail'):
      this.argument&&!schedulePreset(this.argument)?$r('app.string.route_scheduled_task_edit'):$r('app.string.route_scheduled_task_new'),compactTitle:this.name==='ScheduledTaskDetail'||this.name==='ScheduledTaskEditor',pageColor:$r('app.color.pang_grouped_canvas'),
      onBack:()=>this.controller?.back(),actions:()=>{this.actions();},content:()=>{this.body();},overlayContent:()=>{this.warning();}})
  }
}
