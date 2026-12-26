// 随身助手原创代码：PANG 40 当前聊天的显式普通通知选择。无系统快捷指令。
import { common } from '@kit.AbilityKit';
import { FoundationController, ShellState, emptyShellState } from '../../core/foundation/controller';
import { LocalChatNotice, LocalNoticeStatus, NoticeActivity } from '../../core/notices/localChatNotice';
import { EtaComponentSizes as S, EtaControlDefaults as C, MiuixFontSizes as F } from '../../core/eta/tokens';
import { PangLocalChatNotification } from '../../platform/PangLocalChatNotification';
import { EtaTextButton } from '../eta/components/EtaControls';

/** Integrator calls foreground() only from actual own-app lifecycle. Default false.
 * Single process owner prevents simultaneous old/new components from sharing the fixed OS ID.
 */
export class PangLocalChatNoticeRuntime {
  private static instance: LocalChatNotice | undefined = undefined;
  private static visible: boolean = false;
  private static owner: (() => void) | undefined = undefined;

  static attach(context: common.UIAbilityContext, sync: () => void): LocalChatNotice {
    if (PangLocalChatNoticeRuntime.owner) PangLocalChatNoticeRuntime.instance?.disable();
    if (!PangLocalChatNoticeRuntime.instance) {
      PangLocalChatNoticeRuntime.instance = new LocalChatNotice(new PangLocalChatNotification(context),
        () => { PangLocalChatNoticeRuntime.owner?.(); });
    }
    PangLocalChatNoticeRuntime.owner = sync;
    return PangLocalChatNoticeRuntime.instance;
  }

  static detach(sync: () => void): void {
    if (PangLocalChatNoticeRuntime.owner !== sync) return;
    PangLocalChatNoticeRuntime.owner = undefined;
    PangLocalChatNoticeRuntime.instance?.disable();
  }

  static owns(sync: () => void): boolean { return PangLocalChatNoticeRuntime.owner === sync; }
  static foreground(value: boolean): void {
    PangLocalChatNoticeRuntime.visible = value;
    if (!value) PangLocalChatNoticeRuntime.instance?.disable();
    PangLocalChatNoticeRuntime.owner?.();
  }
  static isForeground(): boolean { return PangLocalChatNoticeRuntime.visible; }
}

@Component
export struct PangLocalChatNotice {
  @Prop preview: boolean = false;
  @Prop @Watch('sync') shell: ShellState = emptyShellState();
  controller: FoundationController | undefined = undefined;
  @State private status: LocalNoticeStatus = 'off';
  @State private optedIn: boolean = false;
  @State private canEnable: boolean = false;
  @State private working: boolean = false;
  private notice: LocalChatNotice | undefined = undefined;
  private attached: boolean = false;
  private unsubscribe: (() => void) | undefined = undefined;
  private callback: () => void = () => { this.sync(); };

  aboutToAppear(): void {
    this.attached = true;
    if (!this.preview) {
      const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
      this.notice = PangLocalChatNoticeRuntime.attach(context, this.callback);
      // Immediate route/run changes revoke consent before the coalesced parent render.
      this.unsubscribe = this.controller?.subscribe(this.callback);
    }
    this.sync();
  }

  aboutToDisappear(): void {
    this.attached = false;
    this.unsubscribe?.();
    this.unsubscribe = undefined;
    if (!this.preview) PangLocalChatNoticeRuntime.detach(this.callback);
    this.notice = undefined;
  }

  /** Revalidate live selected identity, exact active run and real route on every intent. */
  private current(): NoticeActivity | undefined {
    const controller = this.controller;
    if (!this.attached || !controller || !this.shell.ready ||
        controller.navigation.screen !== 'chat' || controller.navigation.drawer ||
        controller.navigation.sheet !== 'none') return undefined;
    const id = controller.ports.chats.selectedId;
    if (!id || this.shell.chat.id !== id) return undefined;
    const run = controller.runtime.activity(id);
    if (!run?.active || run.conversationId !== id || !run.id) return undefined;
    return { id: run.id, conversationId: id, phase: run.phase, active: true };
  }

  private ownsForeground(): boolean {
    return !this.preview && this.attached && PangLocalChatNoticeRuntime.owns(this.callback) &&
      PangLocalChatNoticeRuntime.isForeground();
  }

  private sync(): void {
    if (!this.attached || !this.notice || !PangLocalChatNoticeRuntime.owns(this.callback)) return;
    const notice = this.notice;
    notice.observe(this.current(), this.ownsForeground());
    this.status = notice.status;
    this.optedIn = notice.optedIn;
    this.working = notice.working;
    this.canEnable = notice.canEnable && this.ownsForeground() && this.current() !== undefined;
  }

  private toggle(): void {
    const notice = this.notice;
    if (!notice || !this.ownsForeground()) return;
    if (notice.optedIn) notice.disable();
    else notice.enable(this.current(), true);
    this.sync();
  }

  private toggleText(): Resource {
    return this.optedIn ? $r('app.string.pang_local_notice_close') : $r('app.string.pang_local_notice_enable');
  }

  private toggleEnabled(): boolean { return !this.preview && (this.optedIn || this.canEnable); }

  private text(): Resource {
    if (this.preview) return $r('app.string.pang_local_notice_preview');
    if (!this.optedIn && this.working) return $r('app.string.pang_local_notice_closing');
    switch (this.status) {
      case 'checking': return $r('app.string.pang_local_notice_checking');
      case 'request-accepted': return $r('app.string.pang_local_notice_accepted');
      case 'disabled': return $r('app.string.pang_local_notice_disabled');
      case 'dismissed': return $r('app.string.pang_local_notice_dismissed');
      case 'failed': return $r('app.string.pang_local_notice_failed');
      case 'cleanup-failed': return $r('app.string.pang_local_notice_cleanup_failed');
      default: return $r('app.string.pang_local_notice_off');
    }
  }

  build() {
    if (this.shell.screen === 'chat' && !this.shell.drawer && this.shell.sheet === 'none' &&
        (this.shell.chat.active || this.optedIn || this.working || this.status === 'cleanup-failed')) {
      Column({ space: S.Dp8 }) {
        Text(this.text()).width('100%').fontSize(F.Body2)
          .fontColor($r('app.color.miuix_on_surface'))
        Row({ space: S.Dp8 }) {
          Button({ type: ButtonType.Normal }) {
            Text(this.toggleText()).fontSize(F.Button)
              .fontColor(this.toggleEnabled() ? $r('app.color.miuix_on_secondary_variant') :
                $r('app.color.miuix_disabled_on_secondary_variant'))
          }.id('pang-local-notice-toggle').accessibilityText(this.toggleText())
            .enabled(this.toggleEnabled()).layoutWeight(1)
            .constraintSize({ minHeight: C.ButtonMinHeight }).borderRadius(C.ButtonCornerRadius)
            .padding({ left: C.ButtonPadding.horizontal, right: C.ButtonPadding.horizontal,
              top: C.ButtonPadding.vertical, bottom: C.ButtonPadding.vertical })
            .backgroundColor(this.toggleEnabled() ? $r('app.color.miuix_secondary_variant') :
              $r('app.color.miuix_disabled_secondary_variant'))
            .onClick(() => { if (this.toggleEnabled()) this.toggle(); })
          if (this.optedIn && this.status === 'request-accepted') {
            EtaTextButton({ text: $r('app.string.pang_local_notice_refresh'), isEnabled: !this.working,
              onAction: () => { if (this.ownsForeground() && this.current()) this.notice?.refresh(); } }).layoutWeight(1)
          }
        }.width('100%')
      }.width('100%').padding({ left: S.Dp16, right: S.Dp16, top: S.Dp8, bottom: S.Dp8 })
    }
  }
}
