// Ported local in-progress/completed task sections from app/src/main/kotlin/io/github/mangi/eta/ui/screens/tasks/TasksScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Existing local active-chat controls preserved.
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import {
  LocalTaskPhase, LocalTaskRow, LocalTaskView, openLocalTask, stopSelectedLocalTask, unavailableLocalTaskView,
} from '../../../core/tasks/localTaskView';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { renderKey } from '../../../core/eta/renderKey';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaCard } from '../../eta/components/EtaCard';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { CompletedTaskList } from './CompletedTaskList';
import { CompletedLocalChatRecord } from '../../../core/pang/tasks/completedChatRecords';
import { completedTasksFor, openCompletedLocalTask } from '../../../core/pang/tasks/taskHistoryView';
import { i18n } from '@kit.LocalizationKit';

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
  @Prop row: LocalTaskRow = { conversationId: '', runId: '', title: '', phase: 'replying', current: false };
  @Prop busy: boolean = false;
  onOpen: () => void = () => {};
  onStop: () => void = () => {};

  @Builder private content() {
    Column({ space: S.Dp8 }) {
      Text(this.row.title === '' ? $r('app.string.pang_tasks_untitled') : this.row.title)
        .fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface')).width('100%')
      Row({ space: S.Dp8 }) {
        Row(){}.width(S.Dp8).height(S.Dp8).borderRadius(S.Dp8/2).backgroundColor($r('app.color.miuix_primary'))
        Text(localPhaseLabel(this.row.phase)).fontSize(F.Body2)
          .fontColor($r('app.color.miuix_on_surface_variant_summary')).layoutWeight(1)
      }.width('100%').alignItems(VerticalAlign.Center)
      if (this.row.current) {
        Text($r('app.string.pang_tasks_current')).fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      }
      EtaTextButton({ text: $r('app.string.pang_tasks_open'), primary: true,
        isEnabled: !this.busy, onAction: this.onOpen }).width('100%')
      if (this.row.current) {
        // No automatic switch-and-stop; the existing current-conversation Stop intent
        // will be rechecked against this run identity by the parent component.
        EtaTextButton({ text: $r('app.string.pang_tasks_stop'), isEnabled: this.row.phase !== 'stopping',
          onAction: this.onStop }).width('100%')
      }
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
  @State private tab: 'running'|'completed' = 'running';
  // A disappearing Stop button must not put a different command under a finger.
  // The schedule action in the toolbar remains available throughout.
  @State private sawActivity: boolean = false;
  private generation: number = 0;
  private trackActive(): void {
    if (this.view.availability === 'active') this.sawActivity = true;
  }

  aboutToAppear(): void { this.generation++; this.notice = ''; this.sawActivity = this.view.availability === 'active'; }
  aboutToDisappear(): void { this.generation++; }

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
  @Builder private tabButton(value:'running'|'completed',label:Resource){
    Button({type:ButtonType.Normal}){
      Text(label).fontSize(F.Body2).fontColor(this.tab===value?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
        .fontWeight(this.tab===value?FontWeight.Medium:FontWeight.Normal).textAlign(TextAlign.Center)
    }.id('pang-tasks-tab-'+value).layoutWeight(1).constraintSize({minHeight:S.Dp48})
      .backgroundColor(this.tab===value?$r('app.color.pang_surface_raised'):Color.Transparent).borderRadius(S.Dp24)
      .accessibilitySelected(this.tab===value).accessibilityText(label).onClick(()=>{this.tab=value;this.notice='';this.sawActivity=this.view.availability==='active';})
  }
  @Builder private runningContent() {
    Column({ space: S.Dp12 }) {
      Text($r('app.string.pang_tasks_scope')).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      if (this.view.availability === 'unavailable') {
        Text($r('app.string.pang_tasks_unavailable')).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).width('100%')
      } else if (this.view.availability === 'idle') {
        Column({space:S.Dp16}){
          Image($r('app.media.pang_paw')).width(S.Dp48).height(S.Dp48).accessibilityLevel('no')
          Text($r('app.string.pang_tasks_idle')).fontSize(F.Headline1)
            .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
          if (!this.sawActivity) {
            Button($r('app.string.route_scheduled_task_new')).id('tasks-create-schedule')
              .constraintSize({minHeight:S.Dp48}).enabled(!!this.controller?.ports.scheduled)
              .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button'))
              .onClick(()=>this.controller?.openLinePage('ScheduledTaskEditor'))
          }
        }.width('100%').padding({top:S.Dp32,bottom:S.Dp32})
      } else if (this.view.availability === 'unmapped') {
        Text($r('app.string.pang_tasks_unmapped')).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).width('100%')
      } else {
        Text($r('app.string.pang_tasks_known_count', this.view.rows.length)).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).width('100%')
        ForEach(this.view.rows, (row: LocalTaskRow) => {
          PangLocalTaskCard({
            row, busy: this.view.busy,
            onOpen: () => { void this.open(row); }, onStop: () => { this.stop(row); },
          })
        }, (row: LocalTaskRow) => renderKey(row.conversationId + ':' + row.runId, row))
      }
    }.width('100%').padding({ left: S.Dp16, right: S.Dp16 })
  }
  @Builder private completedContent(section:CompletedSection){
    if(section.rows===null){Text($r('app.string.pang_tasks_unavailable')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).width('100%').padding(S.Dp16)}
    else{
      Text($r('app.string.pang_tasks_scope')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').padding({left:S.Dp16,right:S.Dp16})
      CompletedTaskList({rows:section.rows,busy:this.shell.busy,formatTime:(time:number)=>this.formatTime(time),onOpen:(row:CompletedLocalChatRecord)=>{void this.openCompleted(row);}})
    }
  }
  @Builder private content(){
    Column({space:S.Dp12}){
      Row(){Row(){this.tabButton('running',$r('app.string.eta_tasks_running'));this.tabButton('completed',$r('app.string.eta_tasks_completed'));}
          .width('100%').padding(S.Dp4).borderRadius(S.Dp32).backgroundColor($r('app.color.pang_control_fill'))
      }.width('100%').padding({left:S.Dp16,right:S.Dp16})
      if(this.tab==='running'){this.runningContent()}
      else{this.completedContent({rows:completedTasksFor(this.controller,this.shell)})}
      if(this.notice!==''){Text(this.notice).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').padding({left:S.Dp16,right:S.Dp16})}
    }.width('100%')
  }

  @Builder private scheduledAction(){
    Button({type:ButtonType.Circle}){
      Image($r('app.media.pang_symbol_schedule')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.pang_text_primary'))
    }.id('tasks-schedule').width(S.Dp48).height(S.Dp48).padding(0)
      .accessibilityText($r('app.string.route_scheduled_tasks')).backgroundColor(Color.Transparent)
      .onClick(()=>this.controller?.openLinePage('ScheduledTasks'))
  }
  build() {
    MiuixScaffoldPage({
      actions:()=>{this.scheduledAction();},
      title: $r('app.string.eta_tasks'), alignContentTop:true, blurEnabled: this.blurEnabled, progressiveBlur: this.progressiveBlur,
      content: () => { this.content(); }, onBack: this.onBack,
    })
  }
}
