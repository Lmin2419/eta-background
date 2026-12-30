import { productProvidesModel } from '../platform/ChatProduct';
import { firstGuide } from '../core/pang/shell/onboarding49';
import { RuntimeHealth } from '../platform/RuntimeHealth';
import { preferences } from '@kit.ArkData';
import { WorkspaceMetrics as W } from '../core/pang/shell/workspaceSizing';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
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
  @Provide('pangWorkspaceState') private state: ShellState = emptyShellState();
  private controller: FoundationController | undefined;
  private unsubscribe: (() => void) | undefined;
  private timer: number = -1;
  aboutToAppear(): void {
    this.attached=true;
    const fontsAt=RuntimeHealth.time();
    registerEtaFonts(this.getUIContext());
    RuntimeHealth.step('fonts',fontsAt);
    RuntimeHealth.firstFrame(this.getUIContext());
    if(!this.safe)this.openApp();
  }
  private openApp():void {
    const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
    try{
      this.layoutStore=preferences.getPreferencesSync(context,{name:'pang_workspace_layout'});
      const saved=Number(this.layoutStore.getSync('listVp',W.DefaultListWidth));
      if(saved>=W.ListMinWidth&&saved<=W.ListMaxWidth)this.preferredVp=saved;
    }catch(_){console.warn('Workspace layout unavailable');}
    window.getLastWindow(context).then((main:window.Window)=>{if(this.attached){this.keyboardWindow=main;main.on('keyboardHeightChange',this.keyboardChanged);}}).catch(()=>{});
    this.getUIContext().setKeyboardAvoidMode(KeyboardAvoidMode.RESIZE);
    this.controller = FoundationHost.get(context).controller;
    this.unsubscribe = this.controller.subscribe((): void => {
      if (this.timer >= 0) return;
      this.timer = setTimeout((): void => { this.timer = -1; if (this.controller) this.state = this.controller.shellProperties(); }, 32);
    });
    this.state = this.controller.shellProperties();
    void this.controller.initialize().then(()=>this.guideOnce());
  }
  private guideOnce():void{
    if(!this.attached||!this.controller||!this.layoutStore||!StartupGuard.plainLaunch)return;
    const current=this.controller.shellProperties();
    if(current.screen!=='chat'||current.sheet!=='none'||current.localPanel||current.linePages.length||current.drawer)return;
    try{
      const seen=this.layoutStore.getSync('onboarding_seen',false)===true;
      const guide=firstGuide(seen,StartupGuard.plainLaunch,current.ready,this.controller.ports.profiles.document.profiles,productProvidesModel(current));
      if(!guide.remember)return;
      if(guide.show&&!this.controller.openLinePage('Onboarding'))return;
      this.layoutStore.putSync('onboarding_seen',true);
      this.layoutStore.flushSync();
    }catch(_){this.controller.log('app','onboarding.seen','Could not save first launch status');}
  }
  aboutToDisappear(): void { this.attached=false;this.keyboardWindow?.off('keyboardHeightChange',this.keyboardChanged);this.keyboardWindow=undefined; this.unsubscribe?.(); clearTimeout(this.timer); this.timer = -1; this.controller?.editor.close(); void this.controller?.flush(); }
  onBackPress(): boolean { if(this.diagnostics){this.diagnostics=false;return true;} return this.controller?.back() || false; }
  private layoutStore:preferences.Preferences|undefined;
  @State private preferredVp:number=W.DefaultListWidth;
  private resize(width:number):void{
    this.preferredVp=width;
    try{
      this.layoutStore?.putSync('listVp',width);
      this.layoutStore?.flushSync();
    }catch(_){console.warn('Could not save workspace layout');}
  }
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
      if(this.diagnostics){PangLocalDiagnosticsScreen({safeMode:this.safe,onBack:()=>{this.diagnostics=false;}})}
      else if(this.safe){this.recovery()}
      else{
        PangShellWorkspace({controller:this.controller,keyboardVisible:this.keyboardVisible,
          preferredVp:this.preferredVp,onResizeEnd:(width:number)=>this.resize(width)})
      }
    }.width('100%').height('100%')
  }
}
