// 随身助手原创代码：PANG 40 D1 本应用当前聊天运行列表。
import { FoundationController } from '../../core/foundation/controller';
import {
  LocalTaskPhase, LocalTaskRow, LocalTaskView, openLocalTask, stopSelectedLocalTask, unavailableLocalTaskView,
} from '../../core/tasks/localTaskView';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../core/eta/tokens';
import { renderKey } from '../../core/eta/renderKey';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';
import { EtaCard } from '../eta/components/EtaCard';
import { EtaTextButton } from '../eta/components/EtaControls';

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
        Circle().width(S.Dp8).height(S.Dp8).fill($r('app.color.miuix_primary'))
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

@Component
export struct PangTaskCenter {
  @Prop view: LocalTaskView = unavailableLocalTaskView();
  @Prop blurEnabled: boolean = true;
  @Prop progressiveBlur: boolean = false;
  controller: FoundationController | undefined = undefined;
  onBack: () => void = () => {};
  @State private notice: ResourceStr = '';
  private generation: number = 0;

  aboutToAppear(): void { this.generation++; this.notice = ''; }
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

  @Builder private content() {
    Column({ space: S.Dp12 }) {
      Text($r('app.string.pang_tasks_scope')).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      if (this.view.availability === 'unavailable') {
        Text($r('app.string.pang_tasks_unavailable')).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).width('100%')
      } else if (this.view.availability === 'idle') {
        Text($r('app.string.pang_tasks_idle')).fontSize(F.Body1)
          .fontColor($r('app.color.miuix_on_surface')).width('100%')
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
      if (this.notice !== '') {
        Text(this.notice).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      }
    }.width('100%').padding({ left: S.Dp16, right: S.Dp16 })
  }

  build() {
    MiuixScaffoldPage({
      title: $r('app.string.pang_tasks_title'), alignContentTop:true, blurEnabled: this.blurEnabled, progressiveBlur: this.progressiveBlur,
      content: () => { this.content(); }, onBack: this.onBack,
    })
  }
}
