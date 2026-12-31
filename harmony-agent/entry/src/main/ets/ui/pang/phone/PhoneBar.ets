// 正在操作手机时贴在输入框上面的一条：第几步、在做什么，能暂停、继续、停止。
// 代替安卓上的悬浮球面板（TaskControlPanel）：鸿蒙上没有别的应用上面的窗口，回到 PANG 就在这里接管。
import { FoundationController } from '../../../core/foundation/controller';
import { PhoneWork, WorkState } from '../../../core/pang/phone/phoneWork';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaTextButton } from '../../eta/components/EtaControls';

const IDLE: WorkState = { phase: 'idle', conversation: '', runId: '', step: 0, text: '', app: '', waiting: [], byReturn: false };

@Component
export struct PhoneBar {
  @Prop conversation: string = '';
  controller: FoundationController | undefined = undefined;
  @State private work: WorkState = IDLE;
  private unwatch?: () => void;
  aboutToAppear(): void {
    this.unwatch = this.phone()?.subscribe((): void => { this.work = this.phone()?.state ?? IDLE; });
    this.work = this.phone()?.state ?? IDLE;
  }
  aboutToDisappear(): void { this.unwatch?.(); }
  private phone(): PhoneWork | undefined { return this.controller?.ports.phone; }
  private mine(): boolean { return this.work.phase !== 'idle' && this.work.conversation === this.conversation; }
  private queued(): boolean { return this.work.waiting.includes(this.conversation); }
  private line(): ResourceStr {
    if (!this.mine()) return $r('app.string.phone_bar_waiting');
    if (this.work.phase === 'paused') return $r('app.string.phone_bar_paused');
    return this.work.step > 0 ? $r('app.string.trace_operate_step', this.work.step, this.work.text) : $r('app.string.phone_bar_running');
  }
  build() {
    Column() {
      if (this.mine() || this.queued()) {
        Row({ space: S.Sm }) {
          Text(this.line()).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight + 'fp').fontColor($r('app.color.pang_text_primary'))
            .layoutWeight(1).maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis }).id('phone-bar-text')
          if (this.mine()) {
            EtaTextButton({ controlId: 'phone-bar-toggle', small: true, minHeight: 34, text: this.work.phase === 'paused' ? $r('app.string.phone_bar_resume') : $r('app.string.phone_bar_pause'),
              primary: this.work.phase === 'paused', onAction: (): void => {
                if (this.work.phase === 'paused') { void this.phone()?.resume(); } else { this.phone()?.pause(); }
              } })
          }
          EtaTextButton({ controlId: 'phone-bar-stop', small: true, minHeight: 34, ghost: true, text: $r('app.string.phone_bar_stop'),
            onAction: (): void => { this.controller?.stop(); } })
        }.width('100%').padding({ left: S.Lg, right: S.Sm, top: S.Xs, bottom: S.Xs }).borderRadius(R.Lg)
          .backgroundColor($r('app.color.pang_surface_raised')).margin({ bottom: S.Sm }).id('phone-bar')
          .transition(TransitionEffect.OPACITY.animation({ duration: 180, curve: Curve.EaseOut }))
      }
    }.width('100%')
  }
}
