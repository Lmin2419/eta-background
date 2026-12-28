// Harmony adapter for ui/app/ExecutionNotificationPermission.kt @ bc97071.
import { FoundationController, ShellState, emptyShellState } from '../../core/foundation/controller';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../core/eta/tokens';

@Component
export struct PangLocalChatNotice {
  @Prop preview: boolean = false;
  @Prop @Watch('sync') shell: ShellState = emptyShellState();
  controller: FoundationController | undefined = undefined;
  @State private visible:boolean=false;
  private previewOffered:boolean=false;
  @State private optedIn:boolean=false;
  @State private working:boolean=false;
  @State private failed:boolean=false;
  aboutToAppear():void {this.sync();}
  private sync():void {
    const notices=this.controller?.ports.chatNotifications;
    this.optedIn=notices?.enabled===true;
    this.working=notices?.busy===true;
    this.failed=notices?.failed===true;
    if(!this.shell.chat.active){this.visible=false;return;}
    if(!this.visible&&this.shell.screen==='chat'&&!this.shell.drawer&&this.shell.sheet==='none'){
      this.visible=this.preview?!this.previewOffered:notices?.takeOffer()===true;
      if(this.preview)this.previewOffered=true;
    }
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
    if (this.visible && this.shell.screen === 'chat' && !this.shell.drawer &&
        this.shell.sheet === 'none' && this.shell.chat.active && this.shell.chat.queuedMessages.length===0) {
      Row(){
        Button({type:ButtonType.Normal}){
          Text(this.preview||this.failed||this.working||this.optedIn?this.text():this.toggleText())
            .fontSize(F.Footnote1).fontColor($r('app.color.pang_text_primary'))
            .textAlign(TextAlign.Center).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
        }.id('pang-local-notice-toggle').accessibilityText(this.toggleText())
          .enabled(this.toggleEnabled()).layoutWeight(1).height(S.Dp48).padding({left:S.Dp4,right:S.Dp4})
          .borderRadius(S.Dp24).backgroundColor($r('app.color.pang_surface_sunken'))
          .onClick(()=>this.toggle())
        Button({type:ButtonType.Normal}){
          Image($r('app.media.ic_rounded_close')).width(S.Dp20).height(S.Dp20)
            .fillColor($r('app.color.pang_text_secondary'))
        }.width(S.Dp48).height(S.Dp48).padding(0).backgroundColor($r('app.color.eta_transparent'))
          .accessibilityText($r('app.string.action_cancel')).onClick(()=>{this.visible=false;})
      }.width('54%').constraintSize({maxWidth:220}).borderRadius(S.Dp24)
        .backgroundColor($r('app.color.pang_surface_raised'))
    }
  }
}
