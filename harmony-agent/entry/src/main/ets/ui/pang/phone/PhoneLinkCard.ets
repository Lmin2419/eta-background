// Ported from ui/screens/permissions/HarmonyLinkCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// 权限页最上面的卡片：连上手机自己的无线调试，把每样能力试一遍，能用、不能用都直接列出来。
import { LinkCheck, LinkProblem, LinkState, parseEndpoint, PhoneLink } from '../../../core/pang/phone/phoneLink';
import { PhoneWork } from '../../../core/pang/phone/phoneWork';
import { TypedText } from '../../../core/eta/typedText';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaCard } from '../../eta/components/EtaCard';
import { EtaTextButton } from '../../eta/components/EtaControls';

const NOTHING: LinkState = { phase: 'idle', checks: [], paired: false };

@Component
export struct PhoneLinkCard {
  work: PhoneWork | undefined = undefined;
  @State private link: LinkState = NOTHING;
  @State private address: string = '';
  private typed: TypedText = new TypedText();
  private unwatch?: () => void;
  aboutToAppear(): void {
    this.unwatch = this.work?.subscribe((): void => this.refresh());
    this.refresh();
    void this.work?.load();
  }
  aboutToDisappear(): void { this.unwatch?.(); }
  private refresh(): void { this.link = this.work?.link.state ?? NOTHING; }
  private source(): PhoneLink | undefined { return this.work?.link; }
  private busy(): boolean { return this.link.phase === 'connecting' || this.link.phase === 'trust' || this.link.phase === 'checking'; }
  private ready(): boolean { return this.link.phase === 'ready'; }
  private addressOk(): boolean { return this.address.trim() === '' || parseEndpoint(this.address) !== undefined; }
  private problemText(problem: LinkProblem): Resource {
    switch (problem) {
      case 'port': return $r('app.string.harmony_link_problem_port');
      case 'refused': return $r('app.string.harmony_link_problem_refused');
      case 'denied': return $r('app.string.harmony_link_problem_denied');
      case 'timeout': return $r('app.string.harmony_link_problem_timeout');
      default: return $r('app.string.harmony_link_problem_failed');
    }
  }
  private checkText(check: LinkCheck): Resource {
    switch (check.id) {
      case 'system': return $r('app.string.harmony_check_system');
      case 'screenshot': return $r('app.string.harmony_check_screenshot');
      case 'layout': return $r('app.string.harmony_check_layout');
      case 'input': return $r('app.string.harmony_check_input');
      default: return $r('app.string.harmony_check_apps');
    }
  }
  @Builder private note(text: ResourceStr, color: ResourceColor) {
    Text(text).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight + 'fp').fontColor(color).width('100%')
  }
  @Builder private head() {
    Row({ space: S.Md }) {
      Stack() {
        Image($r('app.media.ic_rounded_admin_panel_settings')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
      }.width(36).height(36).borderRadius(R.Sm).backgroundColor($r('app.color.pang_surface_sunken')).accessibilityLevel('no')
      Text($r('app.string.harmony_link_title')).fontSize(T.Headline).lineHeight(T.HeadlineLineHeight + 'fp').fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      Text(this.busy() ? $r('app.string.harmony_link_status_busy') : this.ready() ? $r('app.string.harmony_link_status_ready') : $r('app.string.harmony_link_status_off'))
        .fontSize(T.Caption).lineHeight(T.CaptionLineHeight + 'fp').padding({ left: S.Sm, right: S.Sm, top: 3, bottom: 3 }).borderRadius(R.Sm)
        .fontColor(this.ready() ? $r('app.color.pang_success') : $r('app.color.pang_text_secondary'))
        .backgroundColor(this.ready() ? $r('app.color.pang_success_soft') : $r('app.color.pang_surface_sunken')).id('phone-link-status')
    }.width('100%')
  }
  @Builder private check(item: LinkCheck) {
    Row({ space: S.Sm }) {
      Image(item.ok ? $r('app.media.pang_symbol_check_circle_filled') : $r('app.media.ic_rounded_error_outline')).width(16).height(16)
        .fillColor(item.ok ? $r('app.color.pang_success') : $r('app.color.pang_attention'))
        .accessibilityText(item.ok ? $r('app.string.harmony_check_ok') : $r('app.string.harmony_check_failed'))
      Text(this.checkText(item)).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight + 'fp').fontColor($r('app.color.pang_text_primary'))
      Text(item.detail).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight + 'fp').fontColor($r('app.color.pang_text_secondary'))
        .layoutWeight(1).textAlign(TextAlign.End).maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis })
    }.width('100%')
  }
  @Builder private field() {
    Column({ space: S.Xs }) {
      this.note($r('app.string.harmony_link_port_label'), $r('app.color.pang_text_secondary'))
      TextInput({ text: this.typed.show(this.address), placeholder: '192.168.1.5:43210' }).id('phone-link-address')
        .type(InputType.Normal).maxLength(24).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary'))
        .placeholderColor($r('app.color.pang_text_tertiary')).caretColor($r('app.color.pang_text_primary'))
        .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md).height(S.MinTouchTarget).width('100%')
        .enterKeyType(EnterKeyType.Done).onChange((value: string): void => { this.address = this.typed.typed(value); })
    }.width('100%')
  }
  build() {
    Column() {
      EtaCard({ insidePadding: S.Lg, content: () => { this.body(); } })
    }.width('100%').padding({ left: S.Lg, right: S.Lg, bottom: S.Md }).id('phone-link-card')
  }
  @Builder private body() {
    Column({ space: S.Md }) {
      this.head()
      Text($r('app.string.harmony_link_summary')).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight + 'fp')
        .fontColor($r('app.color.pang_text_secondary')).width('100%')
      if (this.link.phase === 'trust') { this.note($r('app.string.harmony_link_trust'), $r('app.color.pang_attention')) }
      else if (this.busy()) { this.note($r('app.string.harmony_link_working'), $r('app.color.pang_text_secondary')) }
      else if (!this.ready()) { this.note($r('app.string.harmony_link_steps'), $r('app.color.pang_text_secondary')) }
      if (this.link.phase === 'failed' && this.link.problem !== undefined) {
        Column() { this.note(this.problemText(this.link.problem), $r('app.color.pang_attention')) }.width('100%').id('phone-link-problem')
      }
      if (this.link.checks.length > 0 && !this.busy()) {
        Column({ space: S.Sm }) {
          ForEach(this.link.checks, (item: LinkCheck) => { this.check(item) }, (item: LinkCheck) => item.id + '-' + String(item.ok) + '-' + item.detail)
        }.width('100%').id('phone-link-checks')
      }
      if (!this.ready() && !this.busy()) { this.field() }
      Row({ space: S.Sm }) {
        EtaTextButton({ controlId: 'phone-link-connect', text: this.ready() ? $r('app.string.harmony_link_action_check') : $r('app.string.harmony_link_action_connect'),
          primary: !this.ready(), small: true, minHeight: 34, isEnabled: !this.busy() && this.addressOk(),
          onAction: (): void => { void this.source()?.connect(this.address); } })
        if (this.ready()) {
          EtaTextButton({ controlId: 'phone-link-forget', text: $r('app.string.harmony_link_action_forget'), small: true, minHeight: 34, ghost: true,
            onAction: (): void => { void this.source()?.forget(); } })
        }
      }.width('100%')
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}
