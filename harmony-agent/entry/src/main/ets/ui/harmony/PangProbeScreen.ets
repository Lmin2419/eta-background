// 随身助手原创代码：PANG 40 号安全本应用诊断页。
import { common } from '@kit.AbilityKit';
import { PangProbeController, PangProbeSnapshot, ProbeForeground, ProbeNotification, ProbeStop, ProbeStorageStatus, emptyPangProbe } from '../../core/probe/pangProbe';
import { EtaCardDefaults, EtaComponentSizes as S, MiuixFontSizes as F } from '../../core/eta/tokens';
import { copyEtaText } from '../../platform/EtaTextActions';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';
import { EtaTextButton } from '../eta/components/EtaControls';
import { PangProbeRuntime } from './PangProbeRuntime';

@Component
export struct PangProbeScreen {
  @Prop preview: boolean = false;
  @Prop blurEnabled: boolean = true;
  @Prop progressiveBlur: boolean = false;
  onBack: () => void = () => {};
  @State private snapshot: PangProbeSnapshot = emptyPangProbe();
  @State private copyStatus: ResourceStr = '';
  @State private noticeBusy: boolean = false;
  private controller: PangProbeController | undefined = undefined;
  private unsubscribe: (() => void) | undefined = undefined;
  private generation: number = 0;

  aboutToAppear(): void {
    this.generation++;
    this.noticeBusy = false;
    this.copyStatus = '';
    const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
    const controller = PangProbeRuntime.get(context, this.preview);
    this.controller = controller;
    this.snapshot = controller.snapshot();
    this.unsubscribe = controller.subscribe((): void => { this.snapshot = controller.snapshot(); });
    controller.setPageVisible(true);
    void controller.initialize();
  }

  aboutToDisappear(): void {
    this.generation++;
    this.unsubscribe?.();
    this.unsubscribe = undefined;
    const controller = this.controller;
    if (controller) {
      controller.setPageVisible(false);
      void controller.flush();
    }
    this.controller = undefined;
  }

  private canInteract(): boolean {
    return this.snapshot.ready && this.snapshot.pageVisible && this.snapshot.foreground === 'foreground';
  }

  private async copyReport(): Promise<void> {
    const controller = this.controller;
    if (!controller) return;
    const generation = this.generation;
    try {
      await controller.flush();
      if (generation !== this.generation) return;
      await copyEtaText(controller.report());
      if (generation === this.generation) this.copyStatus = $r('app.string.pang_probe_copied');
    } catch (_) {
      if (generation === this.generation) this.copyStatus = $r('app.string.pang_probe_copy_failed');
    }
  }

  private async notice(): Promise<void> {
    const controller = this.controller;
    if (!controller || !this.canInteract() || this.noticeBusy) return;
    const generation = this.generation;
    this.noticeBusy = true;
    const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
    const status = await PangProbeRuntime.testNotification(context, this.preview,
      () => generation === this.generation && this.canInteract());
    controller.notification(status);
    if (generation === this.generation) this.noticeBusy = false;
  }

  private foregroundText(state: ProbeForeground): Resource {
    switch (state) {
      case 'foreground': return $r('app.string.pang_probe_foreground');
      case 'background': return $r('app.string.pang_probe_background');
      default: return $r('app.string.pang_probe_foreground_unknown');
    }
  }

  private stopText(state: ProbeStop): Resource {
    switch (state) {
      case 'manual': return $r('app.string.pang_probe_paused');
      case 'background': return $r('app.string.pang_probe_paused_background');
      case 'page-left': return $r('app.string.pang_probe_paused_page');
      case 'sample-limit': return $r('app.string.pang_probe_paused_limit');
      case 'time-limit': return $r('app.string.pang_probe_paused_time_limit');
      case 'interrupted': return $r('app.string.pang_probe_interrupted');
      case 'sampler-unavailable': return $r('app.string.pang_probe_sampler_unavailable');
      default: return $r('app.string.pang_probe_idle');
    }
  }

  private storageText(state: ProbeStorageStatus): Resource {
    switch (state) {
      case 'ready': return this.preview ? $r('app.string.pang_probe_storage_preview') : $r('app.string.pang_probe_storage_ready');
      case 'invalid': return $r('app.string.pang_probe_storage_invalid');
      case 'unavailable': return $r('app.string.pang_probe_storage_unavailable');
      case 'write-failed': return $r('app.string.pang_probe_storage_failed');
      default: return $r('app.string.pang_probe_storage_loading');
    }
  }

  private noticeText(state: ProbeNotification): Resource {
    switch (state) {
      case 'disabled': return $r('app.string.pang_probe_notice_disabled');
      case 'request-accepted': return $r('app.string.pang_probe_notice_accepted');
      case 'failed': return $r('app.string.pang_probe_notice_failed');
      case 'unavailable': return $r('app.string.pang_probe_notice_unavailable');
      default: return $r('app.string.pang_probe_notice_idle');
    }
  }

  @Builder private localClicks() {
    Column({ space: S.Dp8 }) {
      Text($r('app.string.pang_probe_clicks', this.snapshot.manualClicks))
        .fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).width('100%')
      EtaTextButton({ text: $r('app.string.pang_probe_click'), isEnabled: this.canInteract(), primary: true,
        onAction: () => { this.controller?.manualClick(); } }).width('100%')
    }.width('100%')
  }

  @Builder private localTimer() {
    Column({ space: S.Dp8 }) {
      Text(this.foregroundText(this.snapshot.foreground)).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      Text(this.snapshot.running ? $r('app.string.pang_probe_running') : this.stopText(this.snapshot.stop))
        .fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface')).width('100%')
      Text($r('app.string.pang_probe_samples', this.snapshot.samples)).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).width('100%')
      Text($r('app.string.pang_probe_max_gap', this.snapshot.maxSampleGapMs)).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).width('100%')
      Text($r('app.string.pang_probe_max_away', this.snapshot.maxAwayMs)).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).width('100%')
      Text($r('app.string.pang_probe_callbacks', this.snapshot.foregroundEvents, this.snapshot.backgroundEvents))
        .fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface')).width('100%')
      if (this.snapshot.clockUncertain) {
        Text($r('app.string.pang_probe_clock_uncertain')).fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      }
      EtaTextButton({
        text: this.snapshot.running ? $r('app.string.pang_probe_pause') : $r('app.string.pang_probe_start'),
        primary: true, isEnabled: this.canInteract(),
        onAction: () => {
          if (this.snapshot.running) this.controller?.pause();
          else this.controller?.start();
        },
      }).width('100%')
      Text($r('app.string.pang_probe_background_samples', this.snapshot.backgroundSamples)).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).width('100%')
      Text($r('app.string.pang_probe_last_gap', this.snapshot.lastSampleGapMs)).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).width('100%')
      Text($r('app.string.pang_probe_background_limit')).fontSize(F.Footnote1)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
    }.width('100%')
  }

  @Builder private localNotice() {
    Column({ space: S.Dp8 }) {
      Text(this.noticeText(this.snapshot.notification)).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).width('100%')
      EtaTextButton({ text: $r('app.string.pang_probe_notice_test'), isEnabled: this.canInteract() && !this.noticeBusy,
        onAction: () => { void this.notice(); } }).width('100%')
      Text($r('app.string.pang_probe_float_ball')).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
    }.width('100%')
  }

  @Builder private content() {
    Column({ space: S.Dp12 }) {
      Text($r('app.string.pang_probe_scope')).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      if (this.preview) {
        Text($r('app.string.pang_probe_preview')).fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      }
      // These are display groups, not clickable cards. Keep only the explicit
      // buttons interactive; the parent scaffold's vertical Scroll owns drags.
      Column() { this.localClicks(); }.width('100%').padding(S.Dp16)
        .backgroundColor($r('app.color.miuix_surface_container')).borderRadius(EtaCardDefaults.CornerRadius)
      Column() { this.localTimer(); }.width('100%').padding(S.Dp16)
        .backgroundColor($r('app.color.miuix_surface_container')).borderRadius(EtaCardDefaults.CornerRadius)
      Column() { this.localNotice(); }.width('100%').padding(S.Dp16)
        .backgroundColor($r('app.color.miuix_surface_container')).borderRadius(EtaCardDefaults.CornerRadius)
      Text(this.storageText(this.snapshot.storage)).fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).width('100%')
      if (this.snapshot.restored) {
        Text($r('app.string.pang_probe_restored')).fontSize(F.Footnote1)
          .fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      }
      EtaTextButton({ text: $r('app.string.pang_probe_copy'), primary: true,
        isEnabled: this.snapshot.ready, onAction: () => { void this.copyReport(); } }).width('100%')
      if (this.copyStatus !== '') {
        Text(this.copyStatus).fontSize(F.Body2).fontColor($r('app.color.eta_settings_primary')).width('100%')
      }
    }.width('100%').padding({ left: S.Dp16, right: S.Dp16 })
  }

  build() {
    MiuixScaffoldPage({
      title: $r('app.string.pang_probe_title'), blurEnabled: this.blurEnabled,
      progressiveBlur: this.progressiveBlur, content: () => { this.content(); },
      onBack: this.onBack,
    })
  }
}
