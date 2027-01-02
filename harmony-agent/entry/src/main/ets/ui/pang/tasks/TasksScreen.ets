// Ported local in-progress/completed task sections from app/src/main/kotlin/io/github/mangi/eta/ui/screens/tasks/TasksScreen.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Existing local active-chat controls preserved.
import { LengthMetrics, curves } from '@kit.ArkUI';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import {
  LocalTaskPhase, LocalTaskRow, LocalTaskView, openLocalTask, stopSelectedLocalTask, unavailableLocalTaskView,
} from '../../../core/tasks/localTaskView';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { PangTypography as T, PangMotion } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaCard } from '../../eta/components/EtaCard';
import { DesktopReferenceRow } from '../../../core/pang/desktop/desktopReference';
import { DesktopConfirmDialog } from '../desktop/DesktopConfirmDialog';
import { activeDesktopTasks, initialTaskTab, taskActionLayout, taskTabPosition, taskTabStacked } from '../../../core/pang/tasks/taskTabs';
import { savedTaskLimit } from '../../../core/pang/tasks/savedTasks';
import { SavedTaskList } from './SavedTaskList';
import { CompletedTaskList } from './CompletedTaskList';
import { CompletedLocalChatRecord } from '../../../core/pang/tasks/completedChatRecords';
import { completedTasksFor, openCompletedLocalTask } from '../../../core/pang/tasks/taskHistoryView';
import { i18n } from '@kit.LocalizationKit';
import { taskElapsed } from '../../../core/pang/tasks/visibleTaskClock';

function localPhaseLabel(phase: LocalTaskPhase): Resource {
  switch (phase) {
    case 'preparing': return $r('app.string.pang_tasks_preparing');
    case 'organizing': return $r('app.string.pang_tasks_organizing');
    case 'stopping': return $r('app.string.pang_tasks_stopping');
    default: return $r('app.string.pang_tasks_replying');
  }
}

@Component
struct PangLocalTaskCard {
  controller?:FoundationController;
  @State private elapsed:string='';
  private since:number|undefined;
  private releaseClock?:()=>void;
  aboutToAppear():void{
    if(!this.controller?.ports.elapsed)return;
    const run=this.controller.runtime.activity(this.row.conversationId);
    if(run?.active&&run.id===this.row.runId&&run.firstPublishedAtElapsedMs!==undefined){
      this.since=run.firstPublishedAtElapsedMs;
      this.elapsed=taskElapsed(this.since,this.controller?.ports.elapsed?.()??this.since);
    }
  }
  aboutToDisappear():void{this.followClock(false);}
  private followClock(visible:boolean):void{
    this.releaseClock?.();this.releaseClock=undefined;
    const since=this.since;
    if(visible&&since!==undefined){
      this.releaseClock=this.controller?.taskClock.observe((_wall:number,now:number)=>{
        this.elapsed=taskElapsed(since,now);
      });
    }
  }
  @Prop row: LocalTaskRow = { conversationId: '', runId: '', title: '', phase: 'replying', current: false };
  @Prop busy: boolean = false;
  onOpen: () => void = () => {};
  onStop: () => void = () => {};

  @Builder private content() {
    Column({ space: S.Dp12 }) {
      Column({space:S.Dp4}){
        Text(this.row.title || $r('app.string.pang_tasks_untitled'))
          .fontSize(T.Headline).lineHeight(T.HeadlineLineHeight+'fp').fontWeight(600).fontColor($r('app.color.pang_text_primary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
        Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(S.Dp8),cross:LengthMetrics.vp(S.Dp4)}}){
          Text(localPhaseLabel(this.row.phase)).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight+'fp')
            .fontColor($r('app.color.pang_text_secondary'))
          if(this.elapsed){
            Text($r('app.string.eta_task_elapsed',this.elapsed)).fontSize(T.Subhead)
              .lineHeight(T.SubheadLineHeight+'fp').fontColor($r('app.color.pang_text_secondary'))
              .id('task-running-elapsed').onVisibleAreaChange([0],(visible:boolean)=>this.followClock(visible))
          }
          if(!this.row.current){
            Text($r('app.string.eta_accessibility_background_running')).fontSize(T.Subhead)
              .lineHeight(T.SubheadLineHeight+'fp').fontColor($r('app.color.pang_text_secondary'))
          }
        }.width('100%')
      }.width('100%')
      Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(S.Dp8),cross:LengthMetrics.vp(S.Dp4)}}){
        Button({type:ButtonType.Capsule}){
          Text($r('app.string.pang_tasks_open'))
            .fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontWeight(600).fontColor($r('app.color.pang_text_primary'))
            .textAlign(TextAlign.Center).padding({left:S.Dp12,right:S.Dp12,top:S.Dp6,bottom:S.Dp6})
        }.height('auto').constraintSize({minHeight:S.Dp34}).padding(0).backgroundColor($r('app.color.pang_control_fill'))
          .enabled(!this.busy).onClick(this.onOpen)
        Button({type:ButtonType.Capsule}){
          Text(this.row.current?$r('app.string.pang_tasks_stop'):$r('app.string.overlay_stop_task'))
            .fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontWeight(600).fontColor($r('app.color.pang_danger'))
            .textAlign(TextAlign.Center).padding({left:S.Dp12,right:S.Dp12,top:S.Dp6,bottom:S.Dp6})
        }.height('auto').constraintSize({minHeight:S.Dp34}).padding(0).backgroundColor(Color.Transparent)
          .visibility(this.row.phase==='stopping'?Visibility.Hidden:Visibility.Visible)
          .enabled(this.row.phase!=='stopping'&&(this.row.current||!this.busy)).onClick(this.onStop)
      }.width('100%')
    }.width('100%')
  }

  build() { EtaCard({ insidePadding: S.Dp16, content: () => { this.content(); } }) }
}

interface CompletedSection { rows:CompletedLocalChatRecord[]|null; }

@Component
export struct TasksScreen {
  @Prop shell: ShellState = emptyShellState();
  @Prop @Watch('trackActive') view: LocalTaskView = unavailableLocalTaskView();
  @Prop blurEnabled: boolean = true;
  @Prop progressiveBlur: boolean = false;
  controller: FoundationController | undefined = undefined;
  onBack: () => void = () => {};
  @State private notice: ResourceStr = '';
  @Prop cover:boolean=false;
  @Prop detailVp:number=0;
  @State private dragPosition:number=-1;
  private stripWidth:number=0;
  @StorageProp('pangWindowUnitRatio51') private unitRatio:number=1;
  private actionSide():number{return taskActionLayout(this.cover,this.unitRatio).side;}
  showSaved:boolean=false;
  savedTarget:string='';
  @State private remote:DesktopReferenceRow[]=[];
  @State private createRequest:number=0;
  @State private hasSavedRows:boolean=false;
  @State private canAddSaved:boolean=false;
  private releaseSaved?:()=>void;
  private unsubscribe?:()=>void;
  @State private tab: 'running'|'completed'|'saved' = 'running';
  private confirmation?:CustomDialogController;
  // Hold the last card behind the closing scrim. Stop immediately, but do not
  // flash a blank list or expose a new action while the scrim still takes taps.
  @State private closingTask:LocalTaskRow|undefined=undefined;
  // A disappearing Stop button must not put a different command under a finger.
  // The schedule action in the toolbar remains available throughout.
  @State private sawActivity: boolean = false;
  private generation: number = 0;
  private trackActive(): void {
    if (this.view.availability === 'active') this.sawActivity = true;
  }

  aboutToAppear(): void {
    this.generation++;this.closingTask=undefined;this.notice='';this.sawActivity=this.view.availability==='active';
    const saved=this.controller?.ports.savedTasks;
    if(saved)this.releaseSaved=saved.observe(()=>{
      const current=saved.snapshot();
      this.hasSavedRows=!!current.items.length;
      this.canAddSaved=current.loaded&&!current.failed&&!current.busy&&current.items.length<savedTaskLimit;
    });
    const desktop=this.controller?.ports.desktop;
    if(desktop)this.unsubscribe=desktop.observe(()=>{
      this.remote=activeDesktopTasks(desktop.snapshot());
    });
    this.tab=saved?initialTaskTab(this.showSaved||!!this.savedTarget,this.view.availability,this.remote):'running';
  }
  aboutToDisappear(): void { this.generation++;this.confirmation?.close();this.unsubscribe?.();this.releaseSaved?.(); }

  private async open(row: LocalTaskRow): Promise<void> {
    const controller = this.controller;
    const generation = this.generation;
    if (!controller) { this.notice = $r('app.string.pang_tasks_unavailable'); return; }
    const opened = await openLocalTask(controller, row);
    if (!opened && generation === this.generation) this.notice = $r('app.string.pang_tasks_changed');
    // A local navigation result is never presented as a completed reply.
  }

  private stop(row: LocalTaskRow): void {
    const controller = this.controller;
    if (!controller || !stopSelectedLocalTask(controller, row)) {
      this.notice = $r('app.string.pang_tasks_changed');
    } else {
      // Wait for the actual runtime projection (stopping or gone); do not claim stopped.
      this.notice = '';
    }
  }

  private confirmStop(row:LocalTaskRow):void{
    const token=this.generation;
    this.confirmation=new CustomDialogController({
      builder:DesktopConfirmDialog({prefix:'task-stop',title:$r('app.string.overlay_stop_task'),summary:$r('app.string.eta_task_stop_confirm'),
        action:$r('app.string.overlay_stop_task'),confirm:()=>{
          if(token!==this.generation)return;
          this.closingTask=row;
          const runtime=this.controller?.runtime,run=runtime?.activity(row.conversationId);
          if(!run?.active||run.id!==row.runId||run.conversationId!==row.conversationId)this.notice=$r('app.string.pang_tasks_changed');
          else if(row.current)this.stop(row);
          else runtime?.stop(row.conversationId);
        }}),
      customStyle:true,autoCancel:true,onDidDisappear:()=>{
        if(token===this.generation)this.closingTask=undefined;
      }
    });
    this.confirmation.open();
  }
  private formatTime(time:number):string {
    const date=new Date(time);
    try{return new Intl.DateTimeFormat(i18n.System.getSystemLocaleInstance().toString(),{hour:'numeric',minute:'2-digit',hour12:!i18n.System.is24HourClock()}).format(date);}
    catch(_){return String(date.getHours()).padStart(2,'0')+':'+String(date.getMinutes()).padStart(2,'0');}
  }
  private async openCompleted(row:CompletedLocalChatRecord):Promise<void>{
    const controller=this.controller,generation=this.generation;
    if(!controller||!await openCompletedLocalTask(controller,row)){
      if(generation===this.generation)this.notice=$r('app.string.pang_tasks_changed');
    }
  }
  private chooseTab(value:'running'|'completed'|'saved'):void{
    this.tab=value;this.notice='';this.sawActivity=this.view.availability==='active';
  }
  private stacked():boolean{
    const ui=this.getUIContext();
    const font=Math.min(T.Subhead*1.3,ui.px2vp(ui.fp2px(T.Subhead)));
    const labels:Resource[]=[$r('app.string.eta_tasks_running'),$r('app.string.eta_tasks_completed')];
    if(this.controller?.ports.savedTasks)labels.push($r('app.string.eta_tasks_saved'));
    let widest=0;
    for(const label of labels){
      const size=ui.getMeasureUtils().measureTextSize({textContent:label,fontSize:font+'vp',fontWeight:FontWeight.Medium});
      widest=Math.max(widest,ui.px2vp(Number(size.width)));
    }
    return taskTabStacked(this.detailVp,labels.length,widest);
  }
  private count():number{return this.controller?.ports.savedTasks?3:2;}
  private selectedPosition(stacked:boolean):number{
    if(!stacked&&this.dragPosition>=0)return this.dragPosition;
    return this.tab==='running'?0:this.tab==='saved'?1:this.count()-1;
  }
  private followTab(event:GestureEvent):void{
    if(event.fingerList.length)this.dragPosition=taskTabPosition(event.fingerList[0].localX,this.stripWidth,this.count());
  }
  private endDrag():void{
    const index=Math.round(this.dragPosition);
    this.dragPosition=-1;
    if(index>=0)this.chooseTab(index===0?'running':index===this.count()-1?'completed':'saved');
  }
  @Builder private tabButton(value:'running'|'completed'|'saved',label:Resource){
    Button({type:ButtonType.Normal}){
      Text(label).fontSize(T.Subhead).maxFontScale(1.3).fontColor(this.tab===value?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
        .fontWeight(FontWeight.Medium).textAlign(TextAlign.Center)
    }.padding({left:8,right:8,top:5,bottom:5}).id('pang-tasks-tab-'+value).layoutWeight(1).constraintSize({minHeight:S.Dp38})
      .backgroundColor(Color.Transparent).borderRadius(S.Dp24)
      .accessibilitySelected(this.tab===value).accessibilityText(label).onClick(()=>this.chooseTab(value))
  }
  @Builder private tabButtons(){
    this.tabButton('running',$r('app.string.eta_tasks_running'))
    if(this.controller?.ports.savedTasks){this.tabButton('saved',$r('app.string.eta_tasks_saved'))}
    this.tabButton('completed',$r('app.string.eta_tasks_completed'))
  }
  @Builder private tabs(stacked:boolean){
    Stack({alignContent:Alignment.TopStart}){
      Row().width(stacked?'100%':(100/this.count())+'%').height(S.Dp38)
        .backgroundColor($r('app.color.pang_surface_raised')).borderRadius(S.Dp24)
        .translate({x:stacked?0:(100*this.selectedPosition(false))+'%',y:stacked?S.Dp38*this.selectedPosition(true):0})
        .animation(this.dragPosition>=0?undefined:{curve:curves.interpolatingSpring(0,1,PangMotion.SettleStiffness,2*Math.sqrt(PangMotion.SettleStiffness))})
        .hitTestBehavior(HitTestMode.None).accessibilityLevel('no')
      if(stacked){
        Column(){this.tabButtons()}.width('100%').height(S.Dp38*this.count())
      }else{
        Row(){this.tabButtons()}.width('100%').height(S.Dp38)
          .onAreaChange((_old,area)=>{this.stripWidth=Number(area.width);})
          .gesture(PanGesture({direction:PanDirection.Horizontal})
            .onActionStart((event:GestureEvent)=>this.followTab(event))
            .onActionUpdate((event:GestureEvent)=>this.followTab(event))
            .onActionEnd(()=>this.endDrag()).onActionCancel(()=>{this.dragPosition=-1;}))
      }
    }.width('100%').padding(S.Dp3).borderRadius(28).backgroundColor($r('app.color.pang_control_fill'))
  }
  @Builder private startSaved(){
    if(this.controller?.ports.savedTasks){
      Button($r('app.string.eta_tasks_start_saved')).id('tasks-open-saved').constraintSize({minHeight:S.Dp48})
        .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button'))
        .onClick(()=>{this.tab='saved';this.notice='';})
    }
  }
  @Builder private runningContent() {
    Column({ space: S.Dp12 }) {
      if (this.view.availability === 'unavailable') {
        Text($r('app.string.pang_tasks_unavailable')).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).width('100%')
      } else if (this.view.availability === 'idle'&&!this.closingTask) {
        if(!this.remote.length){Column({space:S.Dp16}){
          Image($r('app.media.pang_paw')).width(S.Dp48).height(S.Dp48).accessibilityLevel('no')
          if(!this.sawActivity){
            Text($r('app.string.eta_tasks_empty')).fontSize(F.Headline1)
              .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
          }
          Text($r('app.string.pang_tasks_idle')).fontSize(F.Body2)
            .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
          if (!this.sawActivity) {
            this.startSaved()
            Button($r('app.string.route_scheduled_task_new')).id('tasks-create-schedule')
              .constraintSize({minHeight:S.Dp48}).enabled(!!this.controller?.ports.scheduled)
              .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button'))
              .onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor'))
          }
        }.width('100%').padding({top:S.Dp32,bottom:S.Dp32})}
      } else if (this.view.availability === 'unmapped') {
        Text($r('app.string.pang_tasks_unmapped')).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).width('100%')
      } else {
        ForEach(this.view.availability==='idle'&&this.closingTask?[this.closingTask]:this.view.rows, (row: LocalTaskRow) => {
          PangLocalTaskCard({
            row, controller:this.controller,busy: this.view.busy||!!this.closingTask,
            onOpen: () => { void this.open(row); }, onStop: () => { this.confirmStop(row); },
          })
        }, (row: LocalTaskRow) => renderKey(row.conversationId + ':' + row.runId, row))
      }
      ForEach(this.remote,(remote:DesktopReferenceRow)=>{
        Row({space:S.Dp12}){
          LoadingProgress().width(S.Dp14).height(S.Dp14).color($r('app.color.pang_primary_button'))
          Image($r('app.media.pang_symbol_computer')).width(S.Dp18).height(S.Dp18)
            .fillColor($r('app.color.pang_text_secondary')).accessibilityText($r('app.string.desktop_entry'))
          Text(remote.title||$r('app.string.desktop_untitled')).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp').layoutWeight(1)
            .fontColor($r('app.color.pang_text_primary')).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
          Button({type:ButtonType.Capsule}){
            Text($r('app.string.eta_task_view'))
              .fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontWeight(600).fontColor($r('app.color.pang_text_primary'))
              .textAlign(TextAlign.Center).padding({left:S.Dp12,right:S.Dp12,top:S.Dp6,bottom:S.Dp6})
          }.height('auto').constraintSize({minHeight:S.Dp34}).padding(0).backgroundColor($r('app.color.pang_control_fill'))
            .onClick(()=>this.controller?.openLinePage('DesktopChat',remote.id))
        }.width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp14,bottom:S.Dp14})
          .borderRadius(S.Dp20).backgroundColor($r('app.color.miuix_surface_container'))
          .onClick(()=>this.controller?.openLinePage('DesktopChat',remote.id))
      },(remote:DesktopReferenceRow)=>renderKey(remote.id,remote.title))
      if(this.view.availability==='active'){
        Text($r('app.string.pang_tasks_known_count', this.view.rows.length)).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).width('100%')
      }
    }.width('100%').padding({ left: S.Dp16, right: S.Dp16,top:S.Dp4 })
  }
  @Builder private completedContent(section:CompletedSection){
    if(section.rows===null){Text($r('app.string.pang_tasks_unavailable')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).width('100%').padding(S.Dp16)}
    else{
      if(section.rows.length){Text($r('app.string.pang_tasks_scope')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').padding({left:S.Dp16,right:S.Dp16})
      }
      CompletedTaskList({rows:section.rows,emptyAction:()=>{this.startSaved();},busy:this.shell.busy,formatTime:(time:number)=>this.formatTime(time),onOpen:(row:CompletedLocalChatRecord)=>{void this.openCompleted(row);}})
    }
  }
  @Builder private content(){
    Column({space:S.Dp12}){
      if(this.tab==='running'){this.runningContent()}
      else if(this.tab==='saved'){SavedTaskList({controller:this.controller,target:this.savedTarget,createRequest:this.createRequest})}
      else{this.completedContent({rows:completedTasksFor(this.controller,this.shell)})}
      if(this.notice!==''){Text(this.notice).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').padding({left:S.Dp16,right:S.Dp16})}
    }.width('100%')
  }

  @Builder private taskHeader(){
    Row(){this.tabs(this.stacked())}.width('100%').constraintSize({maxWidth:800}).padding({left:16,right:16,bottom:12})
  }
  @Builder private scheduledAction(){
    if(this.tab==='saved'&&this.hasSavedRows){
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_add')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.pang_text_primary'))
      }.width(this.actionSide()).height(this.actionSide()).padding(0).id('saved-toolbar-add').translate({y:-2}).enabled(this.canAddSaved)
        .accessibilityText($r('app.string.common_tasks_create')).backgroundColor(Color.Transparent)
        .onClick(()=>{this.createRequest++;})
    }
    Button({type:ButtonType.Circle}){
      Image($r('app.media.pang_symbol_schedule')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.pang_text_primary'))
    }.id('tasks-schedule').translate({y:-2}).width(this.actionSide()).height(this.actionSide()).padding(0)
      .margin({right:taskActionLayout(this.cover,this.unitRatio).right})
      .accessibilityText($r('app.string.route_scheduled_tasks')).backgroundColor(Color.Transparent)
      .onClick(()=>this.controller?.openLinePage('ScheduledTasks'))
  }
  build() {
    MiuixScaffoldPage({
      actions:()=>{this.scheduledAction();},fixedTitle:true,
      fixedHeader:()=>{this.taskHeader();},
      title: $r('app.string.eta_tasks'), capLargeHeading:true,tightTitle:true,tightTitleTop:2,tightTitleBottom:5,alignContentTop:true, blurEnabled: this.blurEnabled, progressiveBlur: this.progressiveBlur,
      content: () => { this.content(); }, onBack: this.onBack,
    })
  }
}
