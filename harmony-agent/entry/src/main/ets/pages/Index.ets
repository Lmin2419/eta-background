import { StartupGuard } from '../platform/StartupGuard';
import { PangLocalDiagnosticsScreen } from '../ui/harmony/PangLocalDiagnosticsScreen';
import { EtaTextButton } from '../ui/eta/components/EtaControls';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../core/eta/tokens';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaFonts.kt @ 3b1794d (font registration only).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { KeyboardAvoidMode, window } from '@kit.ArkUI';
import { FoundationHost } from '../platform/FoundationHost';
import { FoundationController, ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

/** Subscription lifetime only. Business actions live in the controller. */
@Entry
@Component
struct Index {
  @State private keyboardVisible: boolean = false;
  private keyboardWindow: window.Window | undefined;
  @State private safe:boolean=StartupGuard.blocked;
  @State private diagnostics:boolean=false;
  private attached: boolean = false;
  private keyboardChanged: (height:number)=>void = (height:number):void => { this.keyboardVisible=height>0; };
  @State private state: ShellState = emptyShellState();
  private controller: FoundationController | undefined;
  private unsubscribe: (() => void) | undefined;
  private timer: number = -1;
  aboutToAppear(): void {
    this.attached=true;
    registerEtaFonts(this.getUIContext());
    if(!this.safe)this.openApp();
  }
  private openApp():void {
    const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
    window.getLastWindow(context).then((main:window.Window)=>{if(this.attached){this.keyboardWindow=main;main.on('keyboardHeightChange',this.keyboardChanged);}}).catch(()=>{});
    this.getUIContext().setKeyboardAvoidMode(KeyboardAvoidMode.RESIZE);
    this.controller = FoundationHost.get(context).controller;
    this.unsubscribe = this.controller.subscribe((): void => {
      if (this.timer >= 0) return;
      this.timer = setTimeout((): void => { this.timer = -1; if (this.controller) this.state = this.controller.snapshot(); }, 32);
    });
    this.state = this.controller.snapshot();
    void this.controller.initialize();
  }
  aboutToDisappear(): void { this.attached=false;this.keyboardWindow?.off('keyboardHeightChange',this.keyboardChanged);this.keyboardWindow=undefined; this.unsubscribe?.(); clearTimeout(this.timer); this.timer = -1; this.controller?.editor.close(); void this.controller?.flush(); }
  onBackPress(): boolean { if(this.diagnostics){this.diagnostics=false;return true;} return this.controller?.back() || false; }
  @Builder private recovery(){
    Scroll(){
      Column({space:S.Dp16}){
        Text($r('app.string.safe_mode_title')).fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface'))
        Text($r('app.plural.safe_mode_summary',StartupGuard.crashes,StartupGuard.crashes)).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
        EtaTextButton({text:$r('app.string.safe_mode_continue'),primary:true,onAction:()=>{
          StartupGuard.resume();this.openApp();this.safe=false;
        }})
        EtaTextButton({text:$r('app.string.safe_mode_diagnostics'),onAction:()=>{this.diagnostics=true;}})
      }.padding(S.Dp24).width('100%')
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
  }
  build() {
    Column(){
      if(this.diagnostics){PangLocalDiagnosticsScreen({onBack:()=>{this.diagnostics=false;}})}
      else if(this.safe){this.recovery()}
      else{AgentAppShell({state:this.state,keyboardVisible:this.keyboardVisible,controller:this.controller})}
    }.width('100%').height('100%')
  }
}
