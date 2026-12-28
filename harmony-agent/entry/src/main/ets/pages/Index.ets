import { preferences } from '@kit.ArkData';
import { WorkspaceMetrics as W, workspacePaneSizes } from '../core/pang/shell/workspaceSizing';
import { PangAdaptiveWorkspace } from '../ui/pang/shell/PangAdaptiveWorkspace';
import { PangWorkspaceConversationList } from '../ui/pang/shell/PangWorkspaceConversationList';
import { PangWorkspaceSettingsList } from '../ui/pang/shell/PangWorkspaceSettingsList';
import { PangSettingsCategory, PangSettingsCategoryKey, availableSettingsCategories, availableShellSettingRows } from '../core/pang/shell/settingsCategories';
import { WorkspaceListPage, workspaceListPage, workspaceSettingsCategoryAllowed } from '../core/pang/shell/workspaceRouting';
import { PangHomeTabs, PangHubTab } from '../ui/eta/components/PangHomeTabs';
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
    void this.controller.initialize();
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
  @State private viewport:number=0;
  private active():PangHubTab{
    if(this.state.screen==='projects')return 'projects';
    if(this.state.screen==='gallery')return 'gallery';
    if(this.state.screen==='tasks')return 'tasks';
    return 'chat';
  }
  private workspacePage():WorkspaceListPage{
    if(this.state.drawer||this.state.sheet!=='none'||this.state.chat.messageSelection.active)return 'none';
    return workspaceListPage(this.state.screen,this.state.localPanel,this.state.linePages.length);
  }
  private settingsCategory():PangSettingsCategoryKey|''{
    return this.state.localPanel?.kind==='settingsCategory'?this.state.localPanel.category:'';
  }
  private settingsCategories():PangSettingsCategory[]{
    const c=this.controller;
    if(!c)return [];
    const ready=this.state.ready;
    const rows=availableShellSettingRows({memory:!!c.memory,appearance:!!c.ports.appearance,language:!!c.ports.setLanguage,
      localImport:ready&&!!c.ports.chats.selectedId,localBackup:ready,localDiagnostics:ready,localRoles:ready&&!!c.ports.localRoles,
      harmonyEntries:true,runtimePreferences:!!c.ports.runtimePreferences,sourceLink:true,linePages:ready});
    return availableSettingsCategories(rows).filter(category=>!category.direct&&workspaceSettingsCategoryAllowed(category.key));
  }
  private selectCategory(key:PangSettingsCategoryKey):void{
    if(this.settingsCategories().some(category=>category.key===key))this.controller?.selectWorkspaceSettingsCategory(key);
  }
  @Builder private list(){
    if(this.workspacePage()==='settings'){
      PangWorkspaceSettingsList({categories:this.settingsCategories(),selected:this.settingsCategory(),interactive:!this.state.busy,onSelect:(key:PangSettingsCategoryKey)=>this.selectCategory(key)})
    }else if(this.workspacePage()==='chat'){
      PangWorkspaceConversationList({items:this.state.conversations,selectedId:this.state.chat.id,interactive:!this.state.busy,
      onNew:()=>{void this.controller?.newConversation();},
      onSearch:()=>{this.controller?.openLocalSearch();},
      onSettings:()=>this.controller?.navigate('settings'),
      onSelect:(id:string)=>{void this.controller?.selectConversation(id);}})
    }
  }
  @Builder private rail(){
    PangHomeTabs({active:this.active(),vertical:true,galleryInSidebar:true,onSelectDesktop:()=>{this.controller?.openLinePage('DesktopSessions');},interactive:!this.state.busy,onSelect:(tab:PangHubTab)=>this.controller?.navigateHub(tab)})
  }
  @Builder private detail(){
    AgentAppShell({state:this.state,keyboardVisible:this.keyboardVisible,controller:this.controller,
      externalWorkspaceRail:workspacePaneSizes(this.viewport,this.preferredVp,this.workspacePage()!=='none').railVp>0})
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
        PangAdaptiveWorkspace({showList:this.workspacePage()!=='none',preferredListVp:this.preferredVp,onResizeEnd:(width:number)=>this.resize(width),
          listContent:()=>{this.list();},railContent:()=>{this.rail();},detailContent:()=>{this.detail();}})
      }
    }.width('100%').height('100%').onAreaChange((_old,area)=>{
      const width=Number(area.width);
      if(Number.isFinite(width)&&width>=0&&this.viewport!==width)this.viewport=width;
    })
  }
}
