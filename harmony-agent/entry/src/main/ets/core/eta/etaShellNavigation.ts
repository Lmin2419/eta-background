// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppRoot.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Compatibility intents for unported 0.9 pages; EtaNavigation owns the only page stack.
import { EtaNavigation } from './etaNavigation';
import { AppRoute, AppRouteName, NewProviderType, decodeRoutes, encodeRoutes } from './routes';
import { PangLinePage, PangLinePageStack, linePageIdentity } from '../pang/base/linePages';
import { PangSettingsCategoryKey, isPangSettingsCategoryKey } from '../pang/base/routeContract';
import { workspaceSettingsCategoryAllowed } from '../pang/shell/workspaceRouting';

// This closed local state is never serialized or accepted through AppRoute decoding.
export type PangLocalPanel = {kind:'settingsCategory';category:PangSettingsCategoryKey}|{kind:'localSearch'}|{kind:'history'}|{kind:'archive'};

// ArkUI keeps the outgoing destination visible until its pop animation finishes.
// Capture the category in the path name, never in serialized Eta routes.
const CATEGORY_DESTINATION='PangLocalSettingsCategory:';
export function localPanelDestination(panel:PangLocalPanel|null):string {
  if(!panel)return '';
  switch(panel.kind){
    case 'settingsCategory':return CATEGORY_DESTINATION+panel.category;
    case 'localSearch':return 'PangLocalSearch';
    case 'history':return 'PangLocalHistory';
    case 'archive':return 'PangLocalArchive';
  }
  return '';
}
export function destinationSettingsCategory(name:string):PangSettingsCategoryKey|'' {
  if(!name.startsWith(CATEGORY_DESTINATION))return '';
  const category=name.slice(CATEGORY_DESTINATION.length);
  return isPangSettingsCategoryKey(category)?category:'';
}

// A closing sidebar, history or archive can coexist with the next pane.
export function ownsPaneMutation(mode:'sidebar'|'history'|'archive',panel:PangLocalPanel|null):boolean {
  return panel ? mode===panel.kind : mode==='sidebar';
}

export type Screen = 'chat' | 'providers' | 'provider' | 'settings' | 'diagnostics' | 'appearance' | 'community' | 'communityProvider' | 'memory' | 'mcp' | 'mcpDetail' | 'phoneOps' | 'probe' | 'tasks' | 'gallery' | 'localImport' | 'projects' | 'localUsage' | 'localDiagnostics' | 'localRoles' | 'backupInventory';
export type Sheet = 'none' | 'models' | 'catalog';
export class EtaShellNavigation {
  readonly eta = new EtaNavigation();
  readonly linePages = new PangLinePageStack();
  sheet: Sheet = 'none';
  private panel:PangLocalPanel|null=null;
  private panelOriginDrawer=false;
  // Runtime only. A cold launch must not restore a link to an old computer.
  private desktopAppearanceReturn:PangLinePage[]=[];
  private desktopTaskReturn:PangLinePage[]=[];
  private guideReturn:Screen|null=null;
  private suspendedSettingsCategory:PangSettingsCategoryKey|null=null;
  get localPanel():PangLocalPanel|null {
    const panel=this.panel;
    return panel?.kind==='settingsCategory'?{kind:'settingsCategory',category:panel.category}:panel?{kind:panel.kind}:null;
  }
  clearLocalPanel():void {this.desktopTaskReturn=[];this.desktopAppearanceReturn=[];this.guideReturn=null;this.linePages.clear();this.panel=null;this.panelOriginDrawer=false;this.suspendedSettingsCategory=null;}
  // Only the reviewed, existing local settings descendants may retain a category.
  private leavePanelForSettingsChild():void {
    this.desktopTaskReturn=[];
    this.desktopAppearanceReturn=[];
    this.linePages.clear();
    if(this.panel?.kind==='settingsCategory')this.suspendedSettingsCategory=this.panel.category;
    else if(this.panel)this.suspendedSettingsCategory=null;
    this.panel=null;this.panelOriginDrawer=false;
  }
  private restoreSettingsCategory():void {
    if(!this.suspendedSettingsCategory)return;
    if(this.screen==='settings'&&this.eta.snapshot().current?.name===AppRouteName.Settings){
      const category=this.suspendedSettingsCategory;this.suspendedSettingsCategory=null;
      this.panel={kind:'settingsCategory',category};
    }else if(this.screen==='chat')this.clearLocalPanel();
  }
  private leavePanelForScreen(screen:Screen):void {
    if(screen==='providers'||screen==='provider'||screen==='localImport'||screen==='backupInventory'||screen==='localDiagnostics'||screen==='localRoles'||screen==='localUsage'||screen==='diagnostics'||screen==='phoneOps'||screen==='probe'){
      this.leavePanelForSettingsChild();
    }else this.clearLocalPanel();
  }
  private openChatPanel(kind:'localSearch'|'history'):boolean {
    if(this.screen!=='chat'||this.sheet!=='none'||this.panel)return false;
    this.panelOriginDrawer=this.drawer;this.drawer=false;this.panel={kind};return true;
  }
  openLocalSearch():boolean{return this.openChatPanel('localSearch');}
  openHistory():boolean{return this.openChatPanel('history');}
  openArchive():boolean {
    if(this.sheet!=='none'||this.panel?.kind!=='history')return false;
    this.panel={kind:'archive'};return true;
  }
  openSettingsCategory(key:PangSettingsCategoryKey):boolean {
    if(!isPangSettingsCategoryKey(key)||this.sheet!=='none')return false;
    if(this.panel?.kind==='localSearch'&&this.screen==='chat')this.push('settings');
    if(this.screen!=='settings'||this.panel)return false;
    this.panel={kind:'settingsCategory',category:key};return true;
  }
  /** Android AdaptiveWorkspace category list replaces the current category.
   * The old root/search category action above remains unchanged. This is a
   * separate explicit local UI intent; never open from a child or modal. */
  selectWorkspaceSettingsCategory(key:PangSettingsCategoryKey,available?:readonly PangSettingsCategoryKey[]):boolean {
    // The standalone workspace only supplies core routes. The application passes
    // the visible destinations backed by its current stores and registered pages.
    if(!isPangSettingsCategoryKey(key)||!(available?available.includes(key):workspaceSettingsCategoryAllowed(key)))return false;
    if(this.sheet!=='none'||this.screen!=='settings'||this.linePages.size!==0)return false;
    if(this.panel&&(this.panel.kind!=='settingsCategory'||this.panel.category===key))return false;
    if(key==='Computer'){
      if(!this.linePages.open('DesktopBridgeSettings'))return false;
      this.panel=null;
      return true;
    }
    this.panel={kind:'settingsCategory',category:key};
    return true;
  }
  private backLocalPanel():boolean {
    const panel=this.panel;if(!panel)return false;
    if(panel.kind==='archive'){this.panel={kind:'history'};return true;}
    const origin=this.panelOriginDrawer;this.clearLocalPanel();
    if(panel.kind==='history'||panel.kind==='localSearch')this.drawer=origin;
    return true;
  }
  // The Harmony diagnostic view is a platform destination, not a fabricated Eta route.
  private diagnostics = false;
  private phoneOpsOpen = false;
  private probeOpen = false;
  private tasksOpen = false;
  private galleryOpen = false;
  private localImportOpen = false;
  private projectsOpen = false;
  private localUsageOpen = false;
  private localDiagnosticsOpen = false;
  private localRolesOpen = false;
  private backupInventoryOpen = false;
  get drawer(): boolean { return this.eta.snapshot().conversationPaneOpen; }
  set drawer(value: boolean) { this.eta.setConversationPaneOpen(value); }
  get routes(): AppRoute[] { return this.eta.snapshot().routes; }
  get screen(): Screen {
    if (this.backupInventoryOpen) return 'backupInventory';
    if (this.localRolesOpen) return 'localRoles';
    if (this.localUsageOpen) return 'localUsage';
    if (this.localDiagnosticsOpen) return 'localDiagnostics';
    if (this.projectsOpen) return 'projects';
    if (this.localImportOpen) return 'localImport';
    if (this.galleryOpen) return 'gallery';
    if (this.tasksOpen) return 'tasks';
    if (this.probeOpen) return 'probe';
    if (this.diagnostics) return 'diagnostics';
    if (this.phoneOpsOpen) return 'phoneOps';
    switch (this.eta.snapshot().current?.name) {
      case AppRouteName.ModelProviders: return 'providers';
      case AppRouteName.ModelProviderNew:
      case AppRouteName.ModelProviderDetail: return 'provider';
      case AppRouteName.Settings: return 'settings';
      case AppRouteName.CommunityCatalog: return 'community';
      case AppRouteName.CommunityCatalogProvider: return 'communityProvider';
      case AppRouteName.AppearanceSettings: return 'appearance';
      case AppRouteName.Memory: return 'memory';
      case AppRouteName.McpServers:return 'mcp';
      case AppRouteName.McpServerDetail:return 'mcpDetail';
      default: return 'chat';
    }
  }
  push(screen: Screen): void {
    const active=this.linePages.snapshot();
    if(screen==='providers'&&active[active.length-1]?.name==='Onboarding')this.guideReturn=this.screen;
    this.leavePanelForScreen(screen);
    if(screen==='tasks'&&active[active.length-1]?.name==='DesktopChat')this.desktopTaskReturn=active;
    this.sheet = 'none'; this.diagnostics = screen === 'diagnostics'; this.phoneOpsOpen = screen === 'phoneOps'; this.probeOpen = screen === 'probe'; this.tasksOpen = screen === 'tasks'; this.galleryOpen = screen === 'gallery'; this.localImportOpen = screen === 'localImport'; this.projectsOpen = screen === 'projects'; this.localUsageOpen = screen === 'localUsage'; this.localDiagnosticsOpen = screen === 'localDiagnostics'; this.localRolesOpen = screen === 'localRoles'; this.backupInventoryOpen = screen === 'backupInventory';
    if (screen === 'chat') this.eta.home();
    else if (screen === 'providers') this.eta.push(new AppRoute(AppRouteName.ModelProviders));
    else if (screen === 'settings') this.eta.push(new AppRoute(AppRouteName.Settings));
    else if (screen === 'provider') this.provider('');
  }
  community(id=''):void{this.clearLocalPanel();this.sheet='none';this.diagnostics=false;this.probeOpen=false;this.tasksOpen=false;this.galleryOpen=false;this.localImportOpen=false;this.projectsOpen=false;this.localUsageOpen=false;this.localDiagnosticsOpen=false;this.localRolesOpen=false;this.backupInventoryOpen=false;this.eta.push(new AppRoute(id?AppRouteName.CommunityCatalogProvider:AppRouteName.CommunityCatalog,id||null));}
  mcp(id=''):void{this.clearLocalPanel();this.sheet='none';this.diagnostics=false;this.probeOpen=false;this.tasksOpen=false;this.galleryOpen=false;this.localImportOpen=false;this.projectsOpen=false;this.localUsageOpen=false;this.localDiagnosticsOpen=false;this.localRolesOpen=false;this.backupInventoryOpen=false;this.eta.push(new AppRoute(id?AppRouteName.McpServerDetail:AppRouteName.McpServers,id||null));}
  memory():void{this.leavePanelForSettingsChild();this.sheet='none';this.diagnostics=false;this.probeOpen=false;this.tasksOpen=false;this.galleryOpen=false;this.localImportOpen=false;this.projectsOpen=false;this.localUsageOpen=false;this.localDiagnosticsOpen=false;this.localRolesOpen=false;this.backupInventoryOpen=false;this.eta.push(new AppRoute(AppRouteName.Memory));}
  // Keep the underlying ArkUI destinations mounted while Appearance owns
  // back. They are not active line pages and must never enter saveStack().
  appearanceParentIdentities():string[]{
    return this.screen==='appearance'?this.desktopAppearanceReturn.map(linePageIdentity):[];
  }
  appearance():void{
    const pages=this.linePages.snapshot();
    this.leavePanelForSettingsChild();
    if(pages[pages.length-1]?.name==='DesktopBridgeSettings')this.desktopAppearanceReturn=pages;
    this.sheet='none';this.diagnostics=false;this.probeOpen=false;this.tasksOpen=false;this.galleryOpen=false;this.localImportOpen=false;this.projectsOpen=false;this.localUsageOpen=false;this.localDiagnosticsOpen=false;this.localRolesOpen=false;this.backupInventoryOpen=false;this.phoneOpsOpen=false;this.eta.push(new AppRoute(AppRouteName.AppearanceSettings));}
  phoneOps():void{this.clearLocalPanel();this.sheet='none';this.diagnostics=false;this.probeOpen=false;this.tasksOpen=false;this.galleryOpen=false;this.localImportOpen=false;this.projectsOpen=false;this.localUsageOpen=false;this.localDiagnosticsOpen=false;this.localRolesOpen=false;this.backupInventoryOpen=false;this.phoneOpsOpen=true;}
  provider(id: string): void {
    this.leavePanelForSettingsChild();
    this.sheet = 'none'; this.diagnostics = false; this.probeOpen = false; this.tasksOpen = false; this.galleryOpen = false; this.localImportOpen = false; this.projectsOpen = false; this.localUsageOpen = false; this.localDiagnosticsOpen = false; this.localRolesOpen = false; this.backupInventoryOpen = false;
    this.eta.push(id ? new AppRoute(AppRouteName.ModelProviderDetail,id) : new AppRoute(AppRouteName.ModelProviderNew,null,NewProviderType.OpenAiCompatible));
  }
  back(): boolean {
    if(this.sheet !== 'none') { this.sheet = 'none'; return true; }
    if(this.linePages.back())return true;
    if(this.backLocalPanel())return true;
    if(this.backupInventoryOpen) { this.backupInventoryOpen = false; this.restoreSettingsCategory(); return true; }
    if(this.localRolesOpen) { this.localRolesOpen = false; this.restoreSettingsCategory(); return true; }
    if(this.localUsageOpen) { this.localUsageOpen = false; this.restoreSettingsCategory(); return true; }
    if(this.localDiagnosticsOpen) { this.localDiagnosticsOpen = false; this.restoreSettingsCategory(); return true; }
    if(this.projectsOpen) { this.projectsOpen = false; return true; }
    if(this.localImportOpen) { this.localImportOpen = false; this.restoreSettingsCategory(); return true; }
    if(this.galleryOpen) { this.galleryOpen = false; return true; }
    if(this.tasksOpen){
      this.tasksOpen=false;
      for(const page of this.desktopTaskReturn)this.linePages.open(page.name,page.argument);
      this.desktopTaskReturn=[];return true;
    }
    if(this.probeOpen) { this.probeOpen = false; this.restoreSettingsCategory(); return true; }
    if(this.diagnostics) { this.diagnostics = false; this.restoreSettingsCategory(); return true; }
    if(this.phoneOpsOpen) { this.phoneOpsOpen = false; this.restoreSettingsCategory(); return true; }
    const desktop=this.screen==='appearance'?this.desktopAppearanceReturn:[];
    const handled=this.eta.back();
    if(handled){
      this.desktopAppearanceReturn=[];
      this.restoreSettingsCategory();
      for(const page of desktop)this.linePages.open(page.name,page.argument);
      if(this.guideReturn===this.screen){
        this.guideReturn=null;
        this.linePages.open('Onboarding');
      }
    }
    return handled;
  }
  providersAfterDelete(): void {
    this.leavePanelForSettingsChild();this.sheet='none'; this.diagnostics=false;this.probeOpen=false;this.tasksOpen=false;this.galleryOpen=false;this.localImportOpen=false;this.projectsOpen=false;this.localUsageOpen=false;this.localDiagnosticsOpen=false;this.localRolesOpen=false;this.backupInventoryOpen=false;
    this.eta.replace(new AppRoute(AppRouteName.ModelProviders));
  }
  restore(encoded: string): boolean {
    // Do not resurrect unported pages or an unsaved credential editor after process death.
    const supported=[AppRouteName.Home,AppRouteName.Settings,AppRouteName.AppearanceSettings,AppRouteName.ModelProviders];
    try {
      if(!this.eta.restoreStack(encodeRoutes(decodeRoutes(encoded).filter(route=>supported.includes(route.name))))) return false;
    } catch { return false; }
    this.clearLocalPanel();this.sheet='none'; this.diagnostics=false;this.probeOpen=false;this.tasksOpen=false;this.galleryOpen=false;this.localImportOpen=false;this.projectsOpen=false;this.localUsageOpen=false;this.localDiagnosticsOpen=false;this.localRolesOpen=false;this.backupInventoryOpen=false; return true;
  }
}
