// Harmony adapter for ui/app/ExecutionNotificationPermission.kt @ bc97071.
import { FoundationController, ShellState, emptyShellState } from '../../core/foundation/controller';
import { EtaComponentSizes as S, EtaControlDefaults as C, MiuixFontSizes as F } from '../../core/eta/tokens';

@Component
export struct PangLocalChatNotice {
  @Prop preview: boolean = false;
  @Prop @Watch('sync') shell: ShellState = emptyShellState();
  controller: FoundationController | undefined = undefined;
  @State private optedIn:boolean=false;
  @State private working:boolean=false;
  @State private failed:boolean=false;
  aboutToAppear():void {this.sync();}
  private sync():void {
    const notices=this.controller?.ports.chatNotifications;
    this.optedIn=notices?.enabled===true;
    this.working=notices?.busy===true;
    this.failed=notices?.failed===true;
  }
  private toggle():void {
    if(this.toggleEnabled())void this.controller?.ports.chatNotifications?.toggle();
  }
  private toggleText(): Resource {
    return this.optedIn ? $r('app.string.pang_local_notice_close') : $r('app.string.pang_local_notice_enable');
  }
  private toggleEnabled():boolean {return !this.preview && !this.working && this.controller?.ports.chatNotifications!==undefined;}
  private text():Resource {
    if(this.preview)return $r('app.string.pang_local_notice_preview');
    if(this.failed)return $r('app.string.pang_local_notice_failed');
    if(this.working)return $r('app.string.pang_local_notice_checking');
    return this.optedIn?$r('app.string.pang_local_notice_accepted'):$r('app.string.pang_local_notice_off');
  }
  build() {
    if (this.shell.screen === 'chat' && !this.shell.drawer && this.shell.sheet === 'none' &&
        this.shell.chat.active) {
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
        }.width('100%')
      }.width('100%').padding({ left: S.Dp16, right: S.Dp16, top: S.Dp8, bottom: S.Dp8 })
    }
  }
}
