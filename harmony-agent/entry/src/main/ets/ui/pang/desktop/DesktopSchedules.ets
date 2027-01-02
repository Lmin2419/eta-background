// Ported from Android ui/screens/desktop/DesktopSchedulesScreen.kt @ bc97071
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaDropdownItem, EtaOverlayDropdownPreference } from '../../eta/components/EtaDropdownPreference';
import { EtaRadioButtonPreference } from '../../eta/components/EtaSelectionPreferences';
import { settingText } from '../shell/SettingText';
import { intervalStep } from '../../../core/pang/desktop/desktopSchedulePicker';
import { ScheduleInlineDateTime } from '../base/ScheduleInlineDateTime';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { scheduleLocale, scheduleDateText, scheduleSeparator, scheduleDayLabel, scheduleDayGlyph } from './DesktopScheduleText';
import { DesktopConfirmDialog } from './DesktopConfirmDialog';
import { DesktopClient, DeskState, emptyDesk } from '../../../core/pang/desktop/desktopClient';
import { DeskDelivery, DeskDraft, DeskSchedule, scheduleMoment, scheduleDraft, scheduleInterval, scheduleSection, scheduleWeek, scheduleZoneSuffix, weekdayName } from '../../../core/pang/desktop/desktopSchedules';
import { DesktopReferenceRow, DesktopReferenceWorkspace, referenceListed } from '../../../core/pang/desktop/desktopReference';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { ListEmptyState } from '../../eta/components/EtaSmallComponents';
import { renderKey } from '../../../core/eta/renderKey';

interface ScheduleCaption {label:ResourceStr}
interface ScheduleFact {label:Resource;value:ResourceStr}
interface ScheduleAction {label:Resource;choose:()=>void;tonal?:boolean;disabled?:boolean}
interface ScheduleChoice {label:ResourceStr;selected:boolean;choose:()=>void}
@Component
export struct DesktopSchedules {
  client:DesktopClient|undefined=undefined;
  log:(stage:string)=>void=()=>{};
  open:(id:string)=>void=()=>{};
  configure:()=>void=()=>{};
  @Prop desk:DeskState=emptyDesk();
  @State private editing:boolean=false;
  @State private draft:DeskDraft=scheduleDraft();
  @State private issue:string='';
  @State private historyId:string='';
  @State private historyFailed:boolean=false;
  @State private selected:string='';
  @State private showSheet:boolean=false;
  private deleteDialog:CustomDialogController|undefined;
  @State private deliveries:DeskDelivery[]=[];
  @State private loading:boolean=false;
  @State private pruned:boolean=false;
  @State private next:string='';
  private original:DeskSchedule|undefined=undefined;
  private request:number=0;
  private formScroller:Scroller=new Scroller();
  private days:number[]=[1,2,3,4,5,6,7];
  private reminders():boolean{return this.desk.features.includes('schedule-reminders');}
  private ready():boolean{return this.desk.online&&!this.desk.pending;}
  private rows():DesktopReferenceRow[]{return this.desk.rows.filter(referenceListed).slice(0,30);}
  aboutToDisappear():void{
    this.request++;
    this.deleteDialog?.close();this.deleteDialog=undefined;
  }
  private details(item:DeskSchedule):void{
    this.request++;
    this.historyId='';this.deliveries=[];this.historyFailed=false;this.loading=false;
    this.editing=false;this.selected=item.id;this.showSheet=true;
  }
  private notify(message:Resource):void{
    try{this.getUIContext().getPromptAction().showToast({message});}
    catch(_){this.log('desktop.schedule.toast');}
  }
  private begin(item?:DeskSchedule):void{
    this.request++;
    this.original=item;this.draft=scheduleDraft(item,this.reminders());this.issue='';
    this.editing=true;this.showSheet=true;
  }
  private async save():Promise<void>{
    if(!this.ready()||!this.client)return;
    hideKeyboard(this.getUIContext());
    const version=++this.request;
    const issue=await this.client.saveSchedule(this.draft,this.original);
    if(version!==this.request||!this.editing||!this.showSheet)return;
    this.issue=issue;
    // The session selector is the last section of the form. A narrow
    // viewport can leave only a sliver of its own scroll area on screen.
    if(issue==='session')this.formScroller.scrollEdge(Edge.Bottom);
    if(!issue){
      this.showSheet=false;
      this.notify($r('app.string.desktop_schedule_saved'));
    }else if(issue==='request'||issue==='offline'){
      this.log('desktop.schedule.save');
    }
  }
  private remove(item:DeskSchedule):void{
    const client=this.client,address=this.desk.address;
    if(!client||!address||!this.ready())return;
    this.deleteDialog=new CustomDialogController({
      builder:DesktopConfirmDialog({prefix:'desktop-schedule-delete',title:$r('app.string.desktop_schedule_delete_title'),
        summary:$r('app.string.desktop_schedule_delete_body'),action:$r('app.string.action_delete'),
        confirm:():void=>{
          if(!this.ready()||client!==this.client||client.snapshot().address!==address||this.selected!==item.id)return;
          void this.confirmDeletion(client,item);
        }}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.deleteDialog.open();
  }
  private async confirmDeletion(client:DesktopClient,item:DeskSchedule):Promise<void>{
    const request=this.request;
    const sent=await client.scheduleAction(item,'delete');
    if(request!==this.request||!this.showSheet)return;
    if(sent){this.showSheet=false;this.notify($r('app.string.desktop_schedule_deleted'));}
    else this.log('desktop.schedule.delete');
  }
  private async run(item:DeskSchedule):Promise<void>{
    const request=this.request;
    const sent=await this.client?.scheduleAction(item,'run');
    if(!sent){this.log('desktop.schedule.run');return;}
    if(request===this.request&&this.showSheet)this.notify($r('app.string.desktop_schedule_run_started'));
    if(request===this.request&&this.showSheet&&this.historyId===item.id)await this.history(item.id,false,true);
  }
  private async history(id:string,more:boolean=false,refresh:boolean=false):Promise<void>{
    const version=++this.request;
    if(!more&&!refresh){
      this.deliveries=[];this.next='';this.pruned=false;
      this.historyId=this.historyId===id?'':id;
    }
    this.historyFailed=false;
    if(!this.historyId){this.loading=false;return;}
    this.loading=true;
    const data=await this.client?.historyPage(id,more?this.next:'');
    if(version!==this.request)return;
    this.loading=false;
    if(!data){this.historyFailed=true;this.log('desktop.schedule.history');return;}
    this.deliveries=more?this.deliveries.concat(data.items):data.items;
    this.pruned=data.pruned;this.next=data.next;
  }
  private problem(key:string):ResourceStr{
    if(key==='offline')return $r('app.string.desktop_err_disconnected');
    if(key==='title')return $r('app.string.desktop_schedule_problem_title');
    if(key==='prompt')return $r('app.string.desktop_schedule_problem_prompt');
    if(key==='time')return $r('app.string.desktop_schedule_problem_time');
    if(key==='weekdays')return $r('app.string.desktop_schedule_problem_weekdays');
    if(key==='session')return $r('app.string.desktop_schedule_problem_session');
    if(key==='interval')return $r('app.string.desktop_schedule_problem_interval');
    if(key==='date')return $r('app.string.desktop_schedule_problem_date');
    if(key==='past')return $r('app.string.desktop_schedule_problem_past');
    if(key==='cron')return $r('app.string.desktop_schedule_problem_cron');
    if(key==='conflict')return $r('app.string.desktop_error_conflict');
    if(key==='busy')return $r('app.string.desktop_schedule_busy');
    return $r('app.string.desktop_err_request_failed');
  }
  private toggle(day:number):void{
    this.draft.weekdays=this.draft.weekdays.includes(day)?this.draft.weekdays.filter((d:number)=>d!==day):this.draft.weekdays.concat(day);
  }
  private dateValue(stamp:string):ResourceStr{
    const when=scheduleMoment(stamp,scheduleLocale(this.getUIContext()));
    if(!when)return '';
    if(when.offset===0)return $r('app.string.desktop_when_today',when.text);
    if(when.offset===1)return $r('app.string.desktop_when_tomorrow',when.text);
    if(when.offset===-1)return $r('app.string.desktop_when_yesterday',when.text);
    return this.moment(stamp);
  }
  private moment(stamp:string):string{return scheduleDateText(this.getUIContext(),stamp);}
  private rule(item:DeskSchedule):ResourceStr{
    if(item.kind==='daily')return $r('app.string.desktop_schedule_rule_daily',item.time+scheduleZoneSuffix(item));
    if(item.kind==='weekly'){
      const week=scheduleWeek(item.weekdays);
      const time=item.time+scheduleZoneSuffix(item);
      if(week.kind==='daily')return $r('app.string.desktop_schedule_rule_daily',time);
      if(week.kind==='workdays')return $r('app.string.desktop_schedule_rule_workdays',time);
      const locale=scheduleLocale(this.getUIContext());
      const separator=scheduleSeparator(this.getUIContext(),locale);
      return $r('app.string.desktop_schedule_rule_weekly',week.days.map((day:number)=>weekdayName(day,locale)).join(separator),time);
    }
    if(item.kind==='cron')return $r('app.string.desktop_schedule_rule_cron',item.expression+scheduleZoneSuffix(item));
    if(item.kind==='every'){
      const interval=scheduleInterval(item.every);
      if(interval.unit===86400)return $r('app.plural.desktop_schedule_every_days',interval.count,interval.count);
      if(interval.unit===3600)return $r('app.plural.desktop_schedule_every_hours',interval.count,interval.count);
      return $r('app.plural.desktop_schedule_every_minutes',interval.count,interval.count);
    }
    if(item.kind==='rrule')return item.expression||$r('app.string.desktop_schedule_rule_custom');
    return $r('app.string.desktop_schedule_rule_once');
  }
  private target(item:DeskSchedule):ResourceStr{
    if(item.target==='new')return $r('app.string.desktop_schedule_target_new');
    if(item.target==='session'){
      const row=this.desk.rows.find((r:DesktopReferenceRow)=>r.id===item.sessionId);
      return row?.title?$r('app.string.desktop_schedule_target_session_named',row.title):$r('app.string.desktop_schedule_target_session');
    }
    return $r('app.string.desktop_schedule_target_new_once');
  }
  @Builder private caption(model:ScheduleCaption){
    Text(model.label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.InApp)
  }
  @Builder private choice(model:ScheduleChoice){
    Button(model.label).constraintSize({minHeight:S.MinTouchTarget,minWidth:S.MinTouchTarget}).fontSize(T.Footnote).margin(2)
      .backgroundColor(model.selected?$r('app.color.pang_primary_button'):$r('app.color.pang_surface_sunken'))
      .fontColor(model.selected?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary')).onClick(()=>{if(this.editing)hideKeyboard(this.getUIContext());model.choose();})
  }
  // EtaWeekdayPicker. Keep the 38vp circle inside a full 48vp touch
  // target. On narrow cover screens wrap the row before targets overlap.
  @Builder private weekdays(){
    // Children grow into the unused width. Centering the initial 7 × 48vp
    // row before that expansion shifts the last days off a wide screen.
    Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.Start}){
      ForEach(this.days,(day:number)=>{
        Stack(){
          Text(scheduleDayGlyph(day)).fontSize(T.Footnote).maxLines(1).textAlign(TextAlign.Center)
            .width(38).height(38).borderRadius(19).accessibilityLevel('no')
            .fontColor(this.draft.weekdays.includes(day)?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary'))
            .backgroundColor(this.draft.weekdays.includes(day)?$r('app.color.pang_primary_button'):$r('app.color.pang_control_fill'))
        }.width(S.MinTouchTarget).height(S.MinTouchTarget).flexGrow(1).id('desktop-schedule-day-'+day)
          .accessibilityRole(AccessibilityRoleType.CHECKBOX).accessibilityChecked(this.draft.weekdays.includes(day))
          .accessibilityText(scheduleDayLabel(day)).onClick(()=>{hideKeyboard(this.getUIContext());this.toggle(day);})
      },(day:number)=>day.toString())
    }.width('100%')
  }
  private kinds():EtaDropdownItem[]{
    return [
      new EtaDropdownItem('daily',$r('app.string.desktop_schedule_kind_daily')),
      new EtaDropdownItem('weekly',$r('app.string.desktop_schedule_kind_weekly')),
      new EtaDropdownItem('every',$r('app.string.desktop_schedule_kind_every')),
      new EtaDropdownItem('at',$r('app.string.desktop_schedule_kind_once')),
      new EtaDropdownItem('cron',$r('app.string.desktop_schedule_kind_cron'))
    ];
  }
  private destinations():EtaDropdownItem[]{
    return [
      new EtaDropdownItem('new_once',$r('app.string.desktop_schedule_target_new_once')),
      new EtaDropdownItem('new',$r('app.string.desktop_schedule_target_new')),
      new EtaDropdownItem('session',$r('app.string.desktop_schedule_target_session'))
    ];
  }
  @Builder private timing(){
    EtaOverlayDropdownPreference({controlId:'desktop-schedule-kind',title:$r('app.string.schedule_trigger_kind'),
      items:this.kinds(),selectedIndex:this.kinds().findIndex(item=>item.id===this.draft.kind),
      onSelectedIndexChange:(index:number)=>{hideKeyboard(this.getUIContext());this.draft.kind=this.kinds()[index].id;}})
    if(this.draft.kind==='weekly'){
      this.weekdays()
    }
    if(this.draft.kind==='every'){
      Row(){
        Text($r('app.string.desktop_schedule_field_every')).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        TextInput({text:this.draft.interval}).id('desktop-schedule-interval')
          .constraintSize({minHeight:48}).width(84).accessibilityText($r('app.string.desktop_schedule_field_every'))
          .fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor(Color.Transparent)
          .padding({left:8,right:8}).textAlign(TextAlign.End)
          .type(InputType.Number).onChange((v:string)=>{this.draft.interval=v;})
        Button('−').id('desktop-schedule-less').width(50).height(48).padding(0)
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
          .accessibilityText($r('app.string.eta_decrease_value',settingText(this.getUIContext(),'desktop_schedule_field_every')))
          .enabled(Number(this.draft.interval)>1)
          .onClick(()=>{this.draft.interval=intervalStep(this.draft.interval,-1);})
        Button('+').id('desktop-schedule-more').width(50).height(48).padding(0)
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
          .accessibilityText($r('app.string.eta_increase_value',settingText(this.getUIContext(),'desktop_schedule_field_every')))
          .enabled(Number(this.draft.interval)<99999)
          .onClick(()=>{this.draft.interval=intervalStep(this.draft.interval,1);})
      }.width('100%').constraintSize({minHeight:48}).padding({left:S.Lg,right:S.Lg})
      Flex({wrap:FlexWrap.Wrap}){
        this.choice({label:$r('app.string.desktop_schedule_unit_minutes'),selected:this.draft.unit===60,choose:()=>{this.draft.unit=60;}})
        this.choice({label:$r('app.string.desktop_schedule_unit_hours'),selected:this.draft.unit===3600,choose:()=>{this.draft.unit=3600;}})
        this.choice({label:$r('app.string.desktop_schedule_unit_days'),selected:this.draft.unit===86400,choose:()=>{this.draft.unit=86400;}})
      }
    }else if(this.draft.kind==='cron'){
      TextInput({text:this.draft.cron,placeholder:$r('app.string.desktop_schedule_field_cron')}).id('desktop-schedule-cron')
        .constraintSize({minHeight:S.MinTouchTarget}).accessibilityText($r('app.string.desktop_schedule_field_cron')).onChange((v:string)=>{this.draft.cron=v;})
      this.caption({label:$r('app.string.desktop_schedule_cron_hint')})
    }else if(this.draft.kind==='keep'){
      this.caption({label:$r('app.string.desktop_schedule_keep_timing',this.original?.expression||this.original?.kind||'')})
    }else{
      ScheduleInlineDateTime({clock:this.draft.time,date:this.draft.kind==='at'?this.draft.date:'',
        onClock:(value:string)=>{this.draft.time=value;},onDate:(value:string)=>{this.draft.date=value;}})
    }
  }
  @Builder private targets(){
    if(!this.reminders()){
      EtaOverlayDropdownPreference({controlId:'desktop-schedule-target',title:$r('app.string.desktop_schedule_where'),
        items:this.destinations(),selectedIndex:this.destinations().findIndex(item=>item.id===this.draft.target),
        onSelectedIndexChange:(index:number)=>{hideKeyboard(this.getUIContext());this.draft.target=this.destinations()[index].id;}})
    }else{this.caption({label:$r('app.string.desktop_schedule_where')})}
    if(this.reminders()&&this.original){
      this.caption({label:this.target(this.original)})
      this.caption({label:$r('app.string.desktop_schedule_reminders_fixed')})
    }else if(this.draft.target==='session'){
      if(!this.rows().length){this.caption({label:$r('app.string.desktop_schedule_no_sessions')})}
      else{
        Scroll(){
          Column(){
            ForEach(this.rows(),(row:DesktopReferenceRow)=>{
              EtaRadioButtonPreference({title:row.title||$r('app.string.desktop_untitled'),selected:this.draft.sessionId===row.id,
                onAction:()=>{this.draft.sessionId=row.id;if(this.issue==='session')this.issue='';}})
            },(row:DesktopReferenceRow)=>renderKey(row.id,row))
          }.width('100%')
        }.width('100%').constraintSize({maxHeight:264}).align(Alignment.Top)
          .nestedScroll({scrollForward:NestedScrollMode.PARENT_FIRST,scrollBackward:NestedScrollMode.SELF_FIRST})
      }
    }else if(this.desk.workspaces.length>1||(this.desk.workspaces.length&&!this.draft.cwd)){
      this.caption({label:$r('app.string.desktop_schedule_cwd')})
      ForEach(this.desk.workspaces,(ws:DesktopReferenceWorkspace,index:number)=>{
        if(this.desk.workPaths[index]){
          EtaRadioButtonPreference({title:ws.title||this.desk.workPaths[index].split('/').pop()||this.desk.workPaths[index],
            selected:this.draft.cwd===this.desk.workPaths[index],onAction:()=>{
              this.draft.cwd=this.draft.cwd===this.desk.workPaths[index]?'':this.desk.workPaths[index];
            }})
        }
      },(ws:DesktopReferenceWorkspace)=>renderKey(ws.id,ws))
    }
  }
  // Android DesktopSchedulesScreen keeps the form actions outside its scroll.
  // A large font or the weekday picker must not move Save behind the keyboard.
  @Builder private editor(){
    Column(){
      Scroll(this.formScroller){
        Column({space:S.Sm}){
          this.caption({label:$r('app.string.scheduled_editor_section_content')})
          Column({space:S.Md}){
            TextInput({text:this.draft.title,placeholder:$r('app.string.desktop_schedule_field_title')})
              .constraintSize({minHeight:S.MinTouchTarget}).accessibilityText($r('app.string.desktop_schedule_field_title'))
              .id('desktop-schedule-title').onChange((v:string)=>{this.draft.title=v;})
            TextArea({text:this.draft.prompt,placeholder:$r('app.string.desktop_schedule_field_prompt')})
              .constraintSize({minHeight:S.MinTouchTarget}).accessibilityText($r('app.string.desktop_schedule_field_prompt'))
              .id('desktop-schedule-prompt').onChange((v:string)=>{this.draft.prompt=v;})
          }.width('100%').padding(S.Lg).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
          this.caption({label:$r('app.string.desktop_schedule_when')})
          Column({space:S.Sm}){
            this.timing()
          }.width('100%').alignItems(HorizontalAlign.Start)
            .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
          Column({space:S.Sm}){
            this.targets()
            if(this.reminders()){this.caption({label:$r('app.string.desktop_schedule_reminders_note')})}
          }.width('100%').alignItems(HorizontalAlign.Start)
            .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
        }.width('100%').padding({left:S.Lg,right:S.Lg,top:S.Sm,bottom:S.Sm})
      }.width('100%').layoutWeight(1).align(Alignment.Top).id('desktop-schedule-form')
      // Reserve the first line using the user's font scale. Keep the form's
      // viewport stable on validation and allow longer translations to wrap.
      if(this.issue||!this.desk.online){
        Text(this.problem(this.desk.online?this.issue:'offline')).fontSize(T.Footnote)
          .fontColor($r('app.color.miuix_error')).padding({left:S.Lg,right:S.Lg})
      }else{
        Text(' ').fontSize(T.Footnote).accessibilityLevel('no')
      }
      Row({space:S.Md}){
        Button($r('app.string.action_cancel')).layoutWeight(1)
          .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
          .onClick(()=>{hideKeyboard(this.getUIContext());this.request++;this.showSheet=false;})
        Button($r('app.string.action_save')).layoutWeight(1)
          .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button')).constraintSize({minHeight:S.MinTouchTarget})
          .enabled(this.ready()).id('desktop-schedule-save').onClick(()=>{void this.save();})
      }.width('100%').padding({left:S.Lg,right:S.Lg,top:S.Sm,bottom:S.Lg})
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_grouped_canvas'))
  }
  @Builder private scheduleSheet(){
    if(this.editing){this.editor()}else{this.detailsSheet()}
  }
  private sheetTitle():ResourceStr{
    if(!this.editing){
      const item=this.desk.schedules.find((entry:DeskSchedule)=>entry.id===this.selected);
      return item?.title.trim()||$r('app.string.desktop_schedule_title');
    }
    return this.original?$r('app.string.desktop_schedule_edit'):$r('app.string.desktop_schedule_new');
  }
  @Builder private records(item:DeskSchedule){
    if(this.historyFailed){
      this.caption({label:$r('app.string.desktop_err_request_failed')})
      EtaTextButton({text:$r('app.string.action_retry'),controlId:'desktop-history-retry',isEnabled:this.ready(),
        onAction:()=>{void this.history(item.id,!!this.next,true);}})
    }else if(!this.deliveries.length&&!this.loading){this.caption({label:$r('app.string.desktop_schedule_history_empty')})}
    ForEach(this.deliveries,(entry:DeskDelivery)=>{
      this.caption({label:this.moment(entry.when)||entry.when})
      this.caption({label:this.desk.rows.find(row=>row.id===entry.sessionId)?.title||entry.prompt})
      Button($r('app.string.desktop_schedule_open_session'))
        .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
        .onClick(()=>{this.showSheet=false;this.open(entry.sessionId);})
    },(entry:DeskDelivery)=>renderKey(entry.id,entry))
    if(this.next&&!this.historyFailed){Button($r('app.string.desktop_load_older'))
      .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
      .enabled(!this.loading).onClick(()=>{void this.history(item.id,true);})}
    else if(this.pruned){this.caption({label:$r('app.string.desktop_schedule_history_pruned')})}
    if(this.loading){this.caption({label:$r('app.string.desktop_loading')})}
  }
  // The list card owns its entire tap target. Selectable text captures a
  // tap on a long schedule rule before the surrounding Column sees it.
  // Keep selection in the detail sheet, where the text is read directly.
  @Builder private rowCaption(model:ScheduleCaption){
    Text(model.label).fontSize(T.Caption).lineHeight(T.CaptionLineHeight).fontColor($r('app.color.pang_text_tertiary')).hitTestBehavior(HitTestMode.None)
  }
  private ring(item:DeskSchedule):Resource{
    if(item.running)return $r('app.color.pang_accent');
    if(item.status==='ended')return $r('app.color.eta_status_success');
    return $r('app.color.pang_text_secondary');
  }
  @Builder private row(item:DeskSchedule){
    Row({space:S.Md}){
      Stack(){
        if(item.running){
          LoadingProgress().width(S.Lg).height(S.Lg).color(this.ring(item))
        }else if(item.status==='ended'){
          Circle().width(S.Lg).height(S.Lg).fill(this.ring(item))
          Path().width(S.Lg).height(S.Lg).commands('M 4 8 L 7 11 L 12 5').strokeWidth(2)
            .stroke($r('app.color.pang_surface')).fill(Color.Transparent)
        }else{
          Circle().width(S.Lg).height(S.Lg).stroke(this.ring(item)).strokeWidth(2).fill(Color.Transparent)
          if(item.status==='paused'){
            Row({space:2}){
              Rect().width(2).height(7).fill(this.ring(item))
              Rect().width(2).height(7).fill(this.ring(item))
            }
          }
        }
      }.width(S.Lg).height(S.Lg).accessibilityLevel('no').hitTestBehavior(HitTestMode.None)
      Column({space:S.Xxs}){
        Text(item.title.trim()||item.prompt).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight)
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
          .hitTestBehavior(HitTestMode.None)
        Flex({wrap:FlexWrap.Wrap,alignItems:ItemAlign.Center}){
          this.rowCaption({label:this.rule(item)})
          if(item.running){
            this.rowCaption({label:' · '})
            this.rowCaption({label:$r('app.string.desktop_schedule_running')})
          }else if(item.status==='active'&&this.moment(item.scheduledAt)){
            this.rowCaption({label:' · '})
            this.rowCaption({label:$r('app.string.desktop_schedule_next','')})
            this.rowCaption({label:this.dateValue(item.scheduledAt)})
          }else if(item.status==='active'&&item.target==='session'){
            // A create acknowledgement may lack scheduledAt until the next
            // schedule list event. Still identify the chosen conversation.
            this.rowCaption({label:' · '})
            this.rowCaption({label:this.target(item)})
          }else if(item.status==='ended'&&this.moment(item.last)){
            this.rowCaption({label:' · '})
            this.rowCaption({label:$r('app.string.desktop_schedule_last','')})
            this.rowCaption({label:this.dateValue(item.last)})
          }
        }.width('100%')
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
    }.padding({left:S.Lg,right:S.Lg,top:S.Md,bottom:S.Md}).width('100%').constraintSize({minHeight:60})
      .accessibilityGroup(true).accessibilityText(item.title.trim()||item.prompt).onClick(()=>this.details(item))
  }
  @Builder private detailsSheet(){
    Scroll(){
      Column({space:S.Md}){
        if(this.desk.error&&!this.historyFailed){this.caption({label:this.problem(this.desk.requestError)})}
        if(!this.desk.schedules.some((item:DeskSchedule)=>item.id===this.selected)){
          this.caption({label:$r('app.string.desktop_err_request_failed')})
          EtaTextButton({text:$r('app.string.action_close'),onAction:()=>{this.showSheet=false;}})
        }
        ForEach(this.desk.schedules.filter((item:DeskSchedule)=>item.id===this.selected),(item:DeskSchedule)=>{
          this.task(item)
        },(item:DeskSchedule)=>renderKey(item.id,item))
      }.width('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({maxHeight:560}).align(Alignment.Top).backgroundColor($r('app.color.pang_canvas'))
  }
  private taskStatus(item:DeskSchedule):Resource{
    if(item.running)return $r('app.string.desktop_schedule_running');
    if(item.status==='active')return $r('app.string.desktop_schedule_group_active');
    if(item.status==='paused')return $r('app.string.desktop_schedule_group_paused');
    return $r('app.string.desktop_schedule_group_ended');
  }
  @Builder private fact(model:ScheduleFact){
    Row({space:S.Md}){
      Text(model.label).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_tertiary')).layoutWeight(32)
      Text(model.value).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_primary')).layoutWeight(68)
        .copyOption(CopyOptions.InApp)
    }.width('100%').alignItems(VerticalAlign.Top)
  }
  @Builder private action(model:ScheduleAction){
    Button({type:ButtonType.Normal}){
      Text(model.label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
        .width('100%').padding({left:S.Sm,right:S.Sm,top:6,bottom:6})
    }.layoutWeight(1).constraintSize({minHeight:34}).borderRadius(R.Md).padding(0)
      .responseRegion([{x:0,y:0,width:'100%',height:'100%'},{x:0,y:-7,width:'100%',height:48}])
      .accessibilityText(model.label).enabled(this.ready()&&!model.disabled).onClick(()=>model.choose())
      .backgroundColor(model.tonal?$r('app.color.miuix_secondary'):Color.Transparent)
  }
  @Builder private task(item:DeskSchedule){
    Column({space:S.Md}){
      Text(item.prompt).width('100%').fontSize(T.Body).lineHeight(T.BodyLineHeight).fontColor($r('app.color.pang_text_primary'))
        .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md).padding(S.Md).copyOption(CopyOptions.InApp)
      Column({space:6}){
        this.fact({label:$r('app.string.desktop_schedule_when'),value:this.rule(item)})
        if(item.status==='active'&&this.moment(item.scheduledAt)){
          this.fact({label:$r('app.string.desktop_schedule_next_label'),value:this.dateValue(item.scheduledAt)})
        }
        this.fact({label:$r('app.string.desktop_schedule_where'),value:this.target(item)})
        if(item.cwd){this.fact({label:$r('app.string.desktop_schedule_cwd'),value:item.cwd})}
        if(this.moment(item.last)){
          this.fact({label:$r('app.string.desktop_schedule_last_label'),value:this.dateValue(item.last)})
        }
        this.fact({label:$r('app.string.desktop_schedule_status'),value:this.taskStatus(item)})
      }.width('100%').id('desktop-schedule-facts')
      if(!this.reminders()){
        Row({space:S.Sm}){
          this.action({label:$r('app.string.desktop_schedule_run_now'),tonal:true,disabled:item.running||item.status==='ended',
            choose:()=>{void this.run(item);}})
          if(item.status!=='ended'){
            this.action({label:item.status==='active'?$r('app.string.desktop_schedule_pause'):$r('app.string.desktop_schedule_resume'),
              tonal:true,choose:()=>{void this.client?.scheduleAction(item,item.status==='active'?'pause':'resume');}})
          }
        }.width('100%')
      }
      Row({space:S.Sm}){
        this.action({label:$r('app.string.desktop_schedule_history'),choose:()=>{void this.history(item.id);}})
        if(!this.reminders()||item.status!=='ended'){
          this.action({label:$r('app.string.desktop_schedule_edit'),choose:()=>this.begin(item)})
        }
        this.action({label:$r('app.string.action_delete'),choose:()=>this.remove(item)})
      }.width('100%')
      if(this.reminders()){this.caption({label:$r('app.string.desktop_schedule_reminders_note')})}
      if(this.historyId===item.id){this.records(item)}
    }.alignItems(HorizontalAlign.Start).width('100%')
  }
  private group(status:string):DeskSchedule[]{return scheduleSection(this.desk.schedules,status);}
  @Builder private section(status:string,title:ResourceStr){
    if(this.group(status).length){
      Column(){
        Text(title).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary'))
          .padding({left:S.Lg,top:S.Md,bottom:S.Sm})
        Column(){
          ForEach(this.group(status),(item:DeskSchedule,index:number)=>{
            if(index>0){EtaPreferenceDivider({hasLeading:false})}
            this.row(item)
          },(item:DeskSchedule,index:number)=>renderKey(item.id+"-"+index,item))
        }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      }.width('100%').alignItems(HorizontalAlign.Start)
    }
  }
  @Builder private emptyIcon(){
    Image($r('app.media.pang_paw')).width(48).height(48).objectFit(ImageFit.Contain).accessibilityLevel('no')
  }
  @Builder private setupAction(){
    EtaTextButton({text:$r('app.string.desktop_configure'),controlId:'desktop-schedule-configure',onAction:()=>{this.configure();}})
  }
  @Builder private createAction(){
    EtaTextButton({text:$r('app.string.desktop_schedule_new'),controlId:'desktop-schedule-create',
      isEnabled:this.ready(),onAction:()=>{this.begin();}})
  }
  @Builder private retryAction(){
    EtaTextButton({text:$r('app.string.action_retry'),controlId:'desktop-schedule-retry',
      isEnabled:this.ready(),onAction:()=>{void this.client?.schedules();}})
  }
  build(){
    Column({space:S.Md}){
      if(!this.desk.online){
        ListEmptyState({title:$r('app.string.desktop_schedule_offline'),
          summary:this.desk.error==='auth'?$r('app.string.failure_computer_refused'):
            this.desk.reconnectReason?$r('app.string.failure_computer_lost'):'',
          hasIcon:true,icon:()=>{this.emptyIcon();},hasAction:true,action:()=>{this.setupAction();}})
      }else if(!this.desk.features.includes('schedule')){
        ListEmptyState({title:$r('app.string.desktop_schedule_unsupported'),
          summary:$r('app.string.desktop_plugin_update_hint','1.0.0'),hasIcon:true,icon:()=>{this.emptyIcon();}})
      }else{
        if(this.reminders()){this.caption({label:$r('app.string.desktop_schedule_reminders_note')})}
        if(!this.desk.scheduleReady){
          if(this.desk.scheduleFailed){
            ListEmptyState({title:$r('app.string.desktop_err_request_failed'),hasIcon:true,icon:()=>{this.emptyIcon();},
              hasAction:true,action:()=>{this.retryAction();}})
          }else{
            Row(){LoadingProgress().width(32).height(32).accessibilityText($r('app.string.desktop_loading'))}
              .width('100%').padding(S.Xxl).justifyContent(FlexAlign.Center)
          }
        }else if(!this.desk.schedules.length){
          if(this.desk.scheduleFailed){this.caption({label:$r('app.string.desktop_err_request_failed')})}
          else if(this.desk.error){this.caption({label:this.problem(this.desk.requestError)})}
          ListEmptyState({title:$r('app.string.desktop_schedule_empty'),summary:$r('app.string.desktop_schedule_empty_summary'),
            hasIcon:true,icon:()=>{this.emptyIcon();},hasAction:true,action:()=>{this.createAction();}})
        }else{
          if(this.desk.scheduleFailed){this.caption({label:$r('app.string.desktop_err_request_failed')})}
          else if(this.desk.error){this.caption({label:this.problem(this.desk.requestError)})}
          this.createAction()
          this.section('active',$r('app.string.desktop_schedule_group_active'))
          this.section('paused',$r('app.string.desktop_schedule_group_paused'))
          this.section('ended',$r('app.string.desktop_schedule_group_ended'))
        }
      }
    }.width('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
      .bindSheet($$this.showSheet,this.scheduleSheet,{height:this.editing?SheetSize.LARGE:SheetSize.FIT_CONTENT,title:{title:this.sheetTitle()}})
  }
}
