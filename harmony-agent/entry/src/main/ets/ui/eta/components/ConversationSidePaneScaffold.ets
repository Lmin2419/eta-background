// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ConversationSidePaneScaffold.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { curves } from '@kit.ArkUI';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { EtaPaneDefaults as P, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { conversationPaneMotion, conversationPaneSpring } from '../../../core/eta/conversationPaneMotion';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EmptyEtaSlot } from './EtaCard';

@Component
export struct ConversationSidePaneScaffold {
  @Prop @Watch('openChanged') isOpen: boolean = false;
  @Prop @Watch('currentChanged') isCurrent: boolean = true;
  @BuilderParam pane: () => void = EmptyEtaSlot;
  @BuilderParam content: () => void = EmptyEtaSlot;
  onOpenChange: (open: boolean) => void = () => {};
  @State private viewportWidth: number = S.Dp0;
  @State private paneOffset: number = S.Dp0;
  // The closed drawer is absent from the actual component tree, not merely
  // translated and clipped. Keep it alive only during an open/drag/closing spring.
  @State private paneMounted: boolean = false;
  private mounted: boolean = false;
  private settleGeneration: number = 0;
  private dragStart: number = S.Dp0;
  private dragging: boolean = false;
  private paneWidth(): number { return Math.min(this.viewportWidth * P.PaneWidthFraction, P.PaneMaxWidth); }
  private revealed(): boolean { return this.getUIContext().vp2px(this.paneOffset) > P.SettleVisibilityThresholdPx; }
  aboutToAppear(): void {
    this.mounted = true;
    this.paneMounted = this.isOpen;
  }
  aboutToDisappear(): void {
    this.mounted = false;
    this.settleGeneration++;
    this.dragging = false;
  }
  private currentChanged(): void {
    // The previous route's close callback must not remove a newly opened pane.
    this.settleGeneration++;
    this.dragging = false;
    this.settle();
  }
  private openChanged(): void {
    this.settleGeneration++;
    if (this.isOpen) {
      this.paneMounted = true;
      hideKeyboard(this.getUIContext());
    }
    this.settle();
  }
  private settle(): void {
    if (!this.mounted || this.dragging) return;
    const generation = ++this.settleGeneration;
    if (this.isOpen) {
      this.paneMounted = true;
    } else if (this.paneOffset === S.Dp0) {
      this.paneMounted = false;
      return;
    }
    const ui = this.getUIContext();
    const target = this.isOpen ? this.paneWidth() : S.Dp0;
    const spring = conversationPaneSpring(ui.vp2px(Math.abs(target - this.paneOffset)));
    if (spring.duration === 0) {
      this.paneOffset = target;
      this.paneMounted = this.isOpen;
      return;
    }
    // The closed drawer can sit behind a permanent left column. Remove it
    // when the slide settles, without waiting for the renderer's tail.
    ui.animateTo({
      duration: spring.duration,
      curve: curves.springCurve(0, 1, spring.stiffness, spring.damping),
      finishCallbackType: FinishCallbackType.LOGICALLY,
      onFinish: () => {
        if (this.mounted && this.settleGeneration === generation && !this.isOpen &&
            !this.dragging && this.paneOffset === S.Dp0) this.paneMounted = false;
      }
    }, () => {
      this.paneOffset = target;
    });
  }
  private close(): void {
    hideKeyboard(this.getUIContext());
    EtaHaptics.perform(EtaHaptic.GestureEnd);
    this.onOpenChange(false);
  }
  private finishDrag(cancelled: boolean): void {
    if (!this.dragging) return;
    this.dragging = false;
    if (cancelled) { this.settle(); return; }
    EtaHaptics.perform(EtaHaptic.GestureEnd);
    const open = this.paneOffset > this.paneWidth() * P.SettlePositionThresholdFraction;
    if (open === this.isOpen) this.settle();
    else this.onOpenChange(open);
  }
  build() {
    Stack({ alignContent: Alignment.TopStart }) {
      if (this.paneMounted) {
        Column() { this.pane() }.width(this.paneWidth()).height('100%')
          .translate({ x: conversationPaneMotion(this.paneOffset, this.paneWidth()).panelOffset })
          .enabled(this.isCurrent && this.revealed()).focusable(this.isCurrent && this.revealed())
          .accessibilityLevel(this.isCurrent && this.revealed() ? 'auto' : 'no-hide-descendants')
      }
      Stack({ alignContent: Alignment.TopStart }) {
        Column() { this.content() }.width('100%').height('100%')
          .enabled(!this.revealed()).focusable(!this.revealed())
          .accessibilityLevel(this.revealed() ? 'no-hide-descendants' : 'auto')
        if (this.revealed()) {
          Column().width('100%').height('100%').backgroundColor($r('app.color.eta_pane_scrim'))
            .opacity(conversationPaneMotion(this.paneOffset,this.paneWidth()).progress)
            .accessibilityText($r('app.string.action_close')).onClick(() => { this.close(); })
        }
      }.width(this.viewportWidth).height('100%').backgroundColor($r('app.color.miuix_background'))
        .translate({ x: conversationPaneMotion(this.paneOffset, this.paneWidth()).foregroundOffset })
    }.width('100%').height('100%').clip(true).direction(Direction.Ltr)
      .onAreaChange((_old, area) => {
        const width=Number(area.width);
        if(width===this.viewportWidth)return;
        this.settleGeneration++;
        this.viewportWidth = width;
        this.dragging = false;
        this.paneMounted = this.isOpen;
        this.paneOffset = this.isOpen ? this.paneWidth() : S.Dp0;
      })
      .gesture(PanGesture({ direction: PanDirection.Horizontal })
        .onActionStart(() => {
          if (this.isCurrent) {
            this.settleGeneration++;
            this.paneMounted = true;
            this.dragging = true;
            this.dragStart = this.paneOffset;
          }
        })
        .onActionUpdate((event: GestureEvent) => { if (this.dragging) this.paneOffset = Math.min(this.paneWidth(), Math.max(S.Dp0, this.dragStart + event.offsetX)); })
        .onActionEnd(() => { this.finishDrag(false); })
        .onActionCancel(() => { this.finishDrag(true); }), GestureMask.Normal)
  }
}
