// Ported from ScheduledTaskUiFormatting.kt and ScheduledTaskDetailScreen.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TaskDraft, TaskRecord } from '../../../core/pang/tasks/scheduledTasks';
import { timeLabel } from '../../../core/pang/tasks/schedule';
import { PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { taskRecordText } from './TaskNotices';
import { historyNotice } from '../../../core/pang/tasks/scheduleNotice';

export function deliveryPolicy(task:TaskDraft):Resource{
  if(task.delivery==='silent')return $r('app.string.scheduled_delivery_badge_silent');
  if(task.delivery==='on_change')return $r('app.string.scheduled_delivery_badge_on_change');
  return $r('app.string.scheduled_delivery_badge_always');
}
export function sessionPolicy(task:TaskDraft):Resource{
  return task.session==='dedicated'?$r('app.string.scheduled_session_mode_dedicated_label'):
    $r('app.string.scheduled_session_mode_isolated_label');
}
export function runTrigger(run:TaskRecord):Resource{
  switch(run.source){
    case 'manual':return $r('app.string.scheduled_trigger_source_manual');
    case 'wifi':return $r('app.string.scheduled_trigger_source_event');
    case 'chain':return $r('app.string.scheduled_trigger_source_chain');
    default:return run.catchUp?$r('app.string.scheduled_trigger_source_misfire_catchup'):$r('app.string.scheduled_trigger_source_schedule');
  }
}
export function runState(run?:TaskRecord):Resource{
  if(!run)return $r('app.string.scheduled_status_never_run');
  switch(run.status){
    case 'running':return $r('app.string.scheduled_status_running');
    case 'completed':return run.outcome==='no_change'?$r('app.string.scheduled_status_no_change'):$r('app.string.scheduled_status_delivered');
    case 'failed':return historyNotice(run)==='run_timeout'?$r('app.string.scheduled_status_timeout'):$r('app.string.scheduled_status_failed');
    case 'skipped':return $r('app.string.scheduled_status_skipped');
    default:return $r('app.string.scheduled_status_cancelled');
  }
}
export function runDuration(ms?:number):ResourceStr{
  if(ms===undefined||ms<0)return '';
  const seconds=Math.floor(ms/1000);
  if(seconds<1)return $r('app.string.scheduled_duration_under_1s');
  if(seconds<60)return $r('app.string.scheduled_duration_seconds',seconds);
  return $r('app.string.scheduled_duration_minutes_seconds',Math.floor(seconds/60),seconds%60);
}
export function runStamp(ms:number):ResourceStr{
  if(!(ms>0))return '';
  const date=new Date(ms),today=new Date();
  const value=timeLabel(date.getHours()*60+date.getMinutes());
  if(date.toDateString()===today.toDateString())return $r('app.string.scheduled_timestamp_today',value);
  today.setDate(today.getDate()-1);
  if(date.toDateString()===today.toDateString())return $r('app.string.scheduled_timestamp_yesterday',value);
  return $r('app.string.scheduled_date_time_short',date.getMonth()+1,date.getDate(),value);
}

@Component
export struct ScheduleTimeline {
  @Prop run:TaskRecord={at:0,source:'manual',status:'completed',summary:''};
  @Prop runIndex:number=0;
  @Prop live:boolean=false;
  onOpen:(run:TaskRecord)=>void=()=>{};
  private canOpen():boolean{return this.live||!!this.run.conversationId&&this.run.status!=='skipped';}
  private color():Resource{
    if(this.run.status==='running')return $r('app.color.pang_accent');
    if(this.run.status==='failed')return $r('app.color.miuix_error');
    if(this.run.status==='skipped')return $r('app.color.eta_preference_orange');
    if(this.run.status==='completed'&&this.run.outcome!=='no_change')return $r('app.color.eta_preference_green');
    return $r('app.color.pang_text_tertiary');
  }
  private due():boolean{
    return this.run.scheduledForAt!==undefined&&(this.run.status==='skipped'||this.run.catchUp===true);
  }
  private originalTime():Resource{
    const date=new Date(this.run.scheduledForAt||0),today=new Date();
    const time=timeLabel(date.getHours()*60+date.getMinutes());
    let label=time;
    try{
      const resources=this.getUIContext().getHostContext()?.resourceManager;
      if(date.toDateString()===today.toDateString()){
        label=resources?.getStringSync($r('app.string.scheduled_timestamp_today').id,time)||time;
      }else{
        today.setDate(today.getDate()-1);
        label=date.toDateString()===today.toDateString()?
          resources?.getStringSync($r('app.string.scheduled_timestamp_yesterday').id,time)||time:
          resources?.getStringSync($r('app.string.scheduled_date_time_short').id,date.getMonth()+1,date.getDate(),time)||time;
      }
    }catch(_){label=time;}
    return $r('app.string.pang53_scheduled_original_time',label.includes(time)?label:time);
  }
  private summary():ResourceStr{
    if(this.due()&&this.run.status!=='skipped'&&!this.run.summary)return '';
    if(this.live)return $r('app.string.scheduled_timeline_tap_live');
    if(this.run.status!=='completed'||!this.run.conversationId)return taskRecordText(this.run);
    return this.run.summary||$r('app.string.scheduled_timeline_tap_conversation');
  }
  build(){
    Row({space:S.Md}){
      Circle().width(8).height(8).fill(this.color()).accessibilityLevel('no')
      Column({space:S.Xxs}){
        Text(){
          Span(runState(this.run))
          Span(' · ')
          Span(runTrigger(this.run))
          if(this.run.duration!==undefined&&this.run.duration>=0){
            Span(' · ')
            Span(runDuration(this.run.duration))
          }
        }.fontSize(T.RowTitle).width('100%').fontColor($r('app.color.pang_text_primary'))
        if(this.due()||this.summary()){
          Text(){
            if(this.due()){Span(this.originalTime())}
            if(this.due()&&this.summary()){Span(' · ')}
            if(this.summary()){Span(this.summary())}
          }.width('100%').fontSize(T.Subhead).lineHeight(T.SubheadLineHeight)
            .fontColor($r('app.color.pang_text_secondary')).copyOption(this.canOpen()?CopyOptions.None:CopyOptions.InApp)
            .hitTestBehavior(this.canOpen()?HitTestMode.None:HitTestMode.Default)
        }
      }.layoutWeight(1)
      Text(runStamp(this.run.at)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_tertiary'))
        .constraintSize({maxWidth:'33%'})
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:S.Md,bottom:S.Md}).constraintSize({minHeight:S.RowMinHeight})
      .id('scheduled-history-'+this.runIndex).accessibilityGroup(true)
      .accessibilityDescription(this.live?$r('app.string.scheduled_timeline_tap_live'):
        this.canOpen()?$r('app.string.scheduled_timeline_tap_conversation'):runState(this.run))
      .onClick(()=>{if(this.canOpen())this.onOpen(this.run);})
  }
}
