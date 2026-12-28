// PANG 原创代码（40 号工单第 1 步）：设置 → 试一试。按钮在上，结果写在按钮下面，最后一个复制报告。
import { bundleManager, common } from '@kit.AbilityKit';
import { deviceInfo } from '@kit.BasicServicesKit';
import { BackgroundSnapshot } from '../../core/trial/backgroundTrial';
import { PhoneTrialSnapshot, TrialStep } from '../../core/trial/phoneTrial';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../core/eta/tokens';
import { copyEtaText } from '../../platform/EtaTextActions';
import { TrialPlatform } from '../../platform/TrialPlatform';
import { EtaCard } from '../eta/components/EtaCard';
import { EtaTextButton } from '../eta/components/EtaControls';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';

/** 一行结果。用带 @Prop 的子组件，状态变了文字才会跟着变。 */
@Component
struct TrialLine {
  @Prop text: string = '';
  @Prop bad: boolean = false;
  build() {
    Text(this.text).fontSize(F.Body2).lineHeight(S.Dp24).width('100%')
      .fontColor(this.bad ? $r('app.color.miuix_error') : $r('app.color.miuix_on_surface'))
  }
}

@Component
export struct PangTrialScreen {
  @Prop preview: boolean = false;
  @Prop blurEnabled: boolean = true;
  @Prop progressiveBlur: boolean = false;
  onBack: () => void = () => {};
  @State private phone: PhoneTrialSnapshot | null = null;
  @State private alive: BackgroundSnapshot | null = null;
  @State private aliveLines: string[] = [];
  @State private address: string = '';
  @State private addressBad: boolean = false;
  @State private copied: string = '';
  private platform: TrialPlatform | undefined = undefined;
  private unsubscribe: (() => void) | undefined = undefined;

  aboutToAppear(): void {
    const platform = TrialPlatform.get(this.getUIContext().getHostContext() as common.UIAbilityContext, this.preview);
    this.platform = platform;
    this.unsubscribe = platform.subscribe((): void => { this.refresh(); });
    this.refresh();
  }
  aboutToDisappear(): void { this.unsubscribe?.(); this.unsubscribe = undefined; }

  private refresh(): void {
    if (this.platform === undefined) return;
    this.phone = this.platform.phone.snapshot();
    this.alive = this.platform.background.snapshot();
    this.aliveLines = this.alive.startedAt === 0 ? [] : this.platform.background.report();
  }
  private busy(): boolean { return this.phone !== null && (this.phone.phase === 'linking' || this.phone.phase === 'trust' || this.phone.phase === 'operating'); }
  private lineOf(step: TrialStep): string { return (step.state === 'ok' ? '✓ ' : step.state === 'bad' ? '✕ ' : '· ') + step.title + '：' + step.detail; }

  private connect(): void {
    this.getUIContext().getFocusController().clearFocus();
    this.platform?.phone.connect(this.address).then((right: boolean): void => { this.addressBad = !right; }).catch((): void => {});
  }
  private linkText(): Resource {
    if (this.phone?.phase === 'trust') return $r('app.string.pang_trial_trust');
    return this.phone?.phase === 'linking' ? $r('app.string.pang_trial_linking') : $r('app.string.pang_trial_link');
  }
  private toggleBackground(): void {
    const trial = this.platform?.background;
    if (trial === undefined) return;
    if (this.alive?.running) void trial.stop(); else void trial.start();
  }
  private backText(): Resource {
    if (this.alive?.starting) return $r('app.string.pang_trial_back_starting');
    return this.alive?.running ? $r('app.string.pang_trial_back_stop') : $r('app.string.pang_trial_back_start');
  }
  private async copy(): Promise<void> {
    const platform = this.platform;
    if (platform === undefined) return;
    try {
      const resources = this.getUIContext().getHostContext()!.resourceManager;
      const version = this.preview ? resources.getStringSync($r('app.string.pang_report_preview').id) : bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).versionName;
      const head = [resources.getStringSync($r('app.string.pang_report_title').id, version),
        resources.getStringSync($r('app.string.pang_report_system').id, deviceInfo.osFullName, String(deviceInfo.sdkApiVersion))];
      await copyEtaText(head.concat(platform.phone.report(), platform.background.report()).join('\n'));
      this.copied = 'ok';
    } catch (_) { this.copied = 'bad'; }
  }

  @Builder private title(text: Resource) {
    Text(text).fontSize(F.Headline1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).width('100%')
  }
  @Builder private note(text: Resource) {
    Text(text).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
  }
  @Builder private linkCard() {
    Column({ space: S.Dp12 }) {
      this.title($r('app.string.pang_trial_link_title'))
      if (this.phone !== null && !this.phone.available) { this.note($r('app.string.pang_trial_no_library')) }
      TextInput({ text: this.address, placeholder: $r('app.string.pang_trial_address_hint') })
        .id('pang-trial-address').fontSize(F.Body1).enabled(!this.busy())
        .onChange((value: string) => { this.address = value; this.addressBad = false; })
      if (this.addressBad) {
        Text($r('app.string.pang_trial_address_bad')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_error')).width('100%')
      }
      EtaTextButton({ fill: true, controlId: 'pang-trial-link', text: this.linkText(), primary: true, isEnabled: this.phone !== null && this.phone.available && !this.busy(),
        onAction: () => { this.connect(); } })
      ForEach(this.phone === null ? [] : this.phone.links, (step: TrialStep) => {
        TrialLine({ text: this.lineOf(step), bad: step.state === 'bad' })
      }, (step: TrialStep) => step.title + step.state + step.detail)
    }.width('100%')
  }
  @Builder private actCard() {
    Column({ space: S.Dp12 }) {
      this.title($r('app.string.pang_trial_act_title'))
      this.note($r('app.string.pang_trial_act_note'))
      EtaTextButton({ fill: true, controlId: 'pang-trial-act', text: this.phone?.phase === 'operating' ? $r('app.string.pang_trial_acting') : $r('app.string.pang_trial_act'), primary: true,
        isEnabled: this.phone !== null && this.phone.connected && !this.busy(), onAction: () => { void this.platform?.operate(); } })
      ForEach(this.phone === null ? [] : this.phone.actions, (step: TrialStep) => {
        TrialLine({ text: this.lineOf(step), bad: step.state === 'bad' })
      }, (step: TrialStep) => step.id + step.state + step.detail)
    }.width('100%')
  }
  @Builder private backCard() {
    Column({ space: S.Dp12 }) {
      this.title($r('app.string.pang_trial_back_title'))
      this.note($r('app.string.pang_trial_back_note'))
      this.note($r('app.string.pang_trial_back_other'))
      EtaTextButton({ fill: true, controlId: 'pang-trial-back', text: this.backText(), primary: true, isEnabled: this.alive !== null && this.alive.ready && !this.alive.starting,
        onAction: () => { this.toggleBackground(); } })
      // 每秒都在变：整段放在同一个文字里原地更新，不重建行，才不会闪。
      if (this.aliveLines.length > 0) { TrialLine({ text: this.aliveLines.join('\n') }) }
    }.width('100%')
  }
  @Builder private content() {
    Column({ space: S.Dp12 }) {
      this.note($r('app.string.pang_trial_intro'))
      if (this.preview) { this.note($r('app.string.pang_trial_preview')) }
      EtaCard({ insidePadding: S.Dp16, content: () => { this.linkCard(); } })
      EtaCard({ insidePadding: S.Dp16, content: () => { this.actCard(); } })
      EtaCard({ insidePadding: S.Dp16, content: () => { this.backCard(); } })
      this.note($r('app.string.pang_trial_ball'))
      EtaTextButton({ fill: true, controlId: 'pang-trial-copy', text: $r('app.string.pang_trial_copy'), primary: true, onAction: () => { void this.copy(); } })
      if (this.copied !== '') {
        Text(this.copied === 'ok' ? $r('app.string.pang_trial_copied') : $r('app.string.pang_trial_copy_failed'))
          .fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface')).width('100%')
      }
    }.width('100%').padding({ left: S.Dp16, right: S.Dp16, bottom: S.Dp16 })
  }
  build() {
    MiuixScaffoldPage({ title: $r('app.string.pang_probe_title'), blurEnabled: this.blurEnabled, progressiveBlur: this.progressiveBlur,
      content: () => { this.content(); }, onBack: this.onBack })
  }
}
