import { productProvidesModel } from '../platform/ChatProduct';
import { firstGuide } from '../core/pang/shell/onboarding49';
import { RuntimeHealth } from '../platform/RuntimeHealth';
import { preferences } from '@kit.ArkData';
import { WorkspaceMetrics as W } from '../core/pang/shell/workspaceSizing';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { StartupGuard } from '../platform/StartupGuard';
import { PangLocalDiagnosticsScreen } from '../ui/harmony/PangLocalDiagnosticsScreen';
import { SafeModeScreen } from '../ui/pang/shell/SafeModeScreen';
import { TrialPlatform } from '../platform/TrialPlatform';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaFonts.kt @ 3b1794d (font registration only).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { WorkspaceKeyboard } from '../platform/WorkspaceKeyboard';
import { FoundationHost } from '../platform/FoundationHost';
import { FoundationController, ShellState, emptyShellState } from '../core/foundation/controller';
import { registerEtaFonts } from '../platform/EtaFonts';

/** Subscription lifetime only. Business actions live in the controller. */
@Entry
@Component
struct Index {
  @State private keyboardVisible: boolean = false;
  private keyboard:WorkspaceKeyboard=new WorkspaceKeyboard();
  @State private safe:boolean=StartupGuard.blocked;
  @State private diagnostics:boolean=false;
  private attached: boolean = false;
  @Provide('pangWorkspaceState') private state: ShellState = emptyShellState();
  private controller: FoundationController | undefined;
  private unsubscribe: (() => void) | undefined;
  aboutToAppear(): void {
    this.attached=true;
    const fontsAt=RuntimeHealth.time();
    registerEtaFonts(this.getUIContext());
    RuntimeHealth.step('fonts',fontsAt);
    RuntimeHealth.firstFrame(this.getUIContext());
    if(!this.safe)this.openApp();
  }
  private generation:number=0;
  private writes:Promise<void>=Promise.resolve();
  private openApp():void {
    const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
    const generation=++this.generation;
    this.keyboardVisible=false;
    void this.keyboard.attach(context,this.getUIContext(),(visible:boolean)=>{this.keyboardVisible=visible;});
    this.controller = FoundationHost.get(context).controller;
    const controller=this.controller;
    // Initialize storage in parallel but never show the split view at a
    // temporary width. A previous window must not reopen onboarding.
    const layout=this.loadLayout(context,controller,generation);
    void controller.initialize().then(async()=>{
      const seen=await layout;
      if(this.attached&&generation===this.generation)this.guideOnce(seen);
    });
  }
  private async loadLayout(context:common.UIAbilityContext,controller:FoundationController,generation:number):Promise<boolean>{
    let seen=true;
    this.layoutStore=undefined;
    try{
      await this.writes;
      const store=await preferences.getPreferences(context,{name:'pang_workspace_layout'});
      const saved=Number(await store.get('listVp',W.DefaultListWidth));
      seen=await store.get('onboarding_seen',false)===true;
      if(!this.attached||generation!==this.generation)return true;
      if(saved>=W.ListMinWidth&&saved<=W.ListMaxWidth)this.preferredVp=saved;
      this.layoutStore=store;
    }catch(_){console.warn('Workspace layout unavailable');}
    if(this.attached&&generation===this.generation){
      this.unsubscribe=controller.subscribeShell((state:ShellState)=>{this.state=state;});
      this.state=controller.shellProperties();
    }
    return seen;
  }
  private guideOnce(seen:boolean):void{
    if(!this.attached||!this.controller||!this.layoutStore||!StartupGuard.plainLaunch)return;
    const current=this.controller.shellProperties();
    if(current.screen!=='chat'||current.sheet!=='none'||current.localPanel||current.linePages.length||current.drawer)return;
    try{
      const guide=firstGuide(seen,StartupGuard.plainLaunch,current.ready,this.controller.ports.profiles.document.profiles,productProvidesModel(current));
      if(!guide.remember)return;
      if(guide.show&&!this.controller.openLinePage('Onboarding'))return;
      const store=this.layoutStore;
      this.writes=this.writes.then(async()=>{
        await store.put('onboarding_seen',true);
        await store.flush();
      }).catch(()=>{this.controller?.log('app','onboarding.seen','Could not save first launch status');});
    }catch(_){this.controller.log('app','onboarding.seen','Could not save first launch status');}
  }
  aboutToDisappear(): void {
    this.attached=false;this.generation++;
    this.keyboard.detach();
    this.unsubscribe?.();
    this.controller?.editor.close();
    void this.controller?.flush();
  }
  onBackPress(): boolean { if(this.resuming)return true;if(this.diagnostics){this.diagnostics=false;return true;} return this.controller?.back() || false; }
  private layoutStore:preferences.Preferences|undefined;
  @State private preferredVp:number=W.DefaultListWidth;
  private resize(width:number):void{
    this.preferredVp=width;
    const store=this.layoutStore;
    if(!store)return;
    this.writes=this.writes.then(async()=>{
      await store.put('listVp',width);
      await store.flush();
    }).catch(()=>{console.warn('Could not save workspace layout');});
  }
  @State private resuming:boolean=false;
  private visible:boolean=true;
  onPageShow():void{this.visible=true;}
  onPageHide():void{this.visible=false;}
  private async resumeApp():Promise<void>{
    if(this.resuming||!this.safe)return;
    this.resuming=true;
    try{
      if(!await StartupGuard.continueStartup()||!this.attached)return;
      this.openApp();
      this.safe=false;
      this.controller?.foreground(this.visible);
      TrialPlatform.foreground(this.visible);
    }catch(_){
      console.warn('Could not resume startup');
      this.getUIContext().getPromptAction().showToast({message:$r('app.string.safe_mode_resume_failed')});
    }finally{this.resuming=false;}
  }
  private leave():void{
    if(this.resuming)return;
    const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
    void context.terminateSelf().catch(()=>{console.warn('Could not close recovery');});
  }
  build() {
    Column(){
      if(this.diagnostics){PangLocalDiagnosticsScreen({safeMode:this.safe,onBack:()=>{this.diagnostics=false;}})}
      else if(this.safe){
        SafeModeScreen({crashes:StartupGuard.crashes,waiting:this.resuming,onContinue:()=>{void this.resumeApp();},
          onShowDiagnostics:()=>{this.diagnostics=true;},onLeave:()=>this.leave()})
      }
      else{
        PangShellWorkspace({controller:this.controller,keyboardVisible:this.keyboardVisible,
          preferredVp:this.preferredVp,onResizeEnd:(width:number)=>this.resize(width)})
      }
    }.width('100%').height('100%')
  }
}
