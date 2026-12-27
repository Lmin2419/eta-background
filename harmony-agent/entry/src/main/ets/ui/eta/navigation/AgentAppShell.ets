// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppShell.kt, AgentAppRoot.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationPanePanel } from '../components/ConversationPanePanel';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { AppRouteName, encodeRoute } from '../../../core/eta/routes';
import { EtaPageDefaults as P, EtaProviderDefaults as ProviderMetrics, EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { AgentHomeScreen } from '../screens/AgentHomeScreen';
import { ModelProviderListScreen } from '../pages/providers/ModelProviderListScreen';
import { ModelProviderDetailScreen } from '../pages/providers/ModelProviderDetailScreen';
import { RemoteModelImportSheet } from '../pages/providers/RemoteModelImportSheet';
import { CommunityCatalogScreen, CommunityCatalogProviderScreen } from '../pages/providers/CommunityCatalogScreens';
import { DiagnosticsPage } from '../screens/DiagnosticsPage';
import {McpServersScreen} from '../screens/McpServersScreen';
import {AgentMemoryScreen} from '../screens/AgentMemoryScreen';
import { SettingsScreen } from '../screens/SettingsScreen';
import { AppearanceSettingsScreen } from '../screens/AppearanceSettingsScreen';
import { localTasksFor } from '../../../core/tasks/localTaskView';
import { PangTaskCapsule } from '../../harmony/PangTaskCapsule';
import { PangLocalChatNotice } from '../../harmony/PangLocalChatNotice';
import { PangTaskCenter } from '../../harmony/PangTaskCenter';
import { PangTrialScreen } from '../../harmony/PangTrialScreen';
import { LocalConversationImportScreen } from '../pages/import/LocalConversationImportScreen';
import { PangProjectsScreen } from '../../harmony/PangProjectsScreen';
import { PangUsageScreen } from '../../harmony/PangUsageScreen';
import { PangLocalDiagnosticsScreen } from '../../harmony/PangLocalDiagnosticsScreen';
import { PangLocalRoleScreen } from '../../harmony/PangLocalRoleScreen';
import { PangBackupInventoryScreen } from '../../harmony/PangBackupInventoryScreen';
import { canReadGalleryFull, GalleryFullOwner, GalleryFullAccess } from '../../../core/pang/data/galleryFullOwner';
import { PangGalleryScreen } from '../../harmony/PangGalleryScreen';
import { PangHomeTabs, PangHubTab, PangHomeTabMetrics } from '../components/PangHomeTabs';
import { ConversationDocument } from '../../../core/conversations';
import { PhoneOpsScreen } from '../../harmony/PhoneOpsScreen';
import { ConversationSidePaneScaffold } from '../components/ConversationSidePaneScaffold';
import { AgentTopBar } from './AgentTopBar';
import { PangLocalSearch } from '../../pang/shell/PangLocalSearch';
import { PangSettingsCategoryKey, PangSettingsAvailability, availableShellSettingRows, availableSettingsCategories } from '../../../core/pang/shell/settingsCategories';
import { productChatProcessWitness } from '../../../platform/ChatProduct';

@Component
export struct AgentAppShell {
  @Prop @Watch('sync') state: ShellState = emptyShellState();
  controller: FoundationController | undefined = undefined;
  @Prop keyboardVisible: boolean = false;
  @Prop preview: boolean = false;
  private pathStack: NavPathStack = new NavPathStack();
  private pathKey: string = '';
  private syncing: boolean = false;
  private galleryFullOwner:GalleryFullOwner=new GalleryFullOwner();
  @State private widthVp: number = S.Dp0;
  @State private sheetVisible: boolean = false;
  aboutToAppear(): void { this.sync(); }
  private localPanelsReady():boolean{return this.state.ready&&this.controller!==undefined;}
  // These four specific callbacks bind only the existing local destinations below.
  // Each controller entry independently checks actual current Settings/category,
  // readiness, modal/busy state and the required store. No action inside the
  // destination (picker, copy, append, delete) is performed by this routing layer.
  private localImportEntryAction():(()=>void)|undefined{
    const c=this.controller;if(!c||!this.localPanelsReady()||!c.snapshot().ready||!c.ports.chats.selectedId)return undefined;
    return ():void=>{c.openLocalImportFromSettings();};
  }
  private backupInventoryEntryAction():(()=>void)|undefined{
    const c=this.controller;if(!c||!this.localPanelsReady()||!c.snapshot().ready)return undefined;
    return ():void=>{c.openBackupInventoryFromSettings();};
  }
  private localDiagnosticsEntryAction():(()=>void)|undefined{
    const c=this.controller;if(!c||!this.localPanelsReady()||!c.snapshot().ready)return undefined;
    return ():void=>{c.openLocalDiagnosticsFromSettings();};
  }
  private harmonyEntryAction():((row:string)=>void)|undefined{
    const c=this.controller;if(!c||!this.localPanelsReady()||!c.snapshot().ready)return undefined;
    return (row:string):void=>{c.openHarmonyEntryFromSettings(row);};
  }
  private localRolesEntryAction():(()=>void)|undefined{
    const c=this.controller;if(!c||!this.localPanelsReady()||!c.snapshot().ready||!c.ports.localRoles)return undefined;
    return ():void=>{c.openLocalRolesFromSettings();};
  }
  private settingAvailability():PangSettingsAvailability{
    return {memory:!!this.controller?.memory,appearance:!!this.controller?.ports.appearance,language:!!this.controller?.ports.setLanguage,
      localImport:!!this.localImportEntryAction(),localBackup:!!this.backupInventoryEntryAction(),localDiagnostics:!!this.localDiagnosticsEntryAction(),localRoles:!!this.localRolesEntryAction(),harmonyEntries:!!this.harmonyEntryAction(),sourceLink:true};
  }
  private localCategory():PangSettingsCategoryKey|''{const panel=this.state.localPanel;return panel?.kind==='settingsCategory'?panel.category:'';}
  private localPanelDestination():string{
    const panel=this.state.localPanel;
    if(!panel)return '';
    if(panel.kind==='settingsCategory')return 'PangLocalSettingsCategory';
    if(panel.kind==='localSearch')return 'PangLocalSearch';
    if(panel.kind==='history')return 'PangLocalHistory';
    if(panel.kind==='archive')return 'PangLocalArchive';
    return '';
  }
  private localPanelIdentity():string{
    const name=this.localPanelDestination();if(!name)return '';
    return 'PangLocalPanel:'+name+(this.state.localPanel?.kind==='settingsCategory'?':'+this.localCategory():'');
  }
  private localCategoryAction():((key:PangSettingsCategoryKey)=>void)|undefined{
    return this.localPanelsReady()?(key:PangSettingsCategoryKey):void=>{this.controller?.openSettingsCategory(key);}:undefined;
  }
  private openSearchSetting(category:PangSettingsCategoryKey,row:string):void{
    if(!this.localPanelsReady()||this.state.localPanel?.kind!=='localSearch')return;
    const known=availableSettingsCategories(availableShellSettingRows(this.settingAvailability())).find(item=>item.key===category);
    if(known?.sections.some(section=>section.rows.includes(row)))this.controller?.openSettingsCategory(category);
  }
  private historyArchiveMode(archived:boolean):void{
    if(archived&&this.state.localPanel?.kind==='history')this.controller?.openArchive();
    else if(!archived&&this.state.localPanel?.kind==='archive')this.controller?.back();
  }
  private sync(): void {
    this.galleryFullOwner.sync();
    this.sheetVisible = this.state.sheet === 'catalog';
    const routes = this.state.routes.slice(1);
    const localIdentity=this.localPanelIdentity();
    const key = routes.map(encodeRoute).join('\n') + (this.state.screen === 'diagnostics' ? '\nHarmonyDiagnostics' : '') + (this.state.screen === 'phoneOps' ? '\nHarmonyPhoneOps' : '') + (this.state.screen === 'probe' ? '\nPangProbe' : '') + (this.state.screen === 'tasks' ? '\nPangTasks' : '') + (this.state.screen === 'gallery' ? '\nPangGallery' : '') + (this.state.screen === 'localImport' ? '\nLocalConversationImport' : '') + (this.state.screen === 'projects' ? '\nPangProjects' : '') + (this.state.screen === 'localUsage' ? '\nPangUsage' : '') + (this.state.screen === 'localDiagnostics' ? '\nPangLocalDiagnostics' : '') + (this.state.screen === 'localRoles' ? '\nPangLocalRoles' : '') + (this.state.screen === 'backupInventory' ? '\nPangBackupInventory' : '')+(localIdentity?'\n'+localIdentity:'');
    if (key === this.pathKey) return;
    this.pathKey = key;
    this.syncing = true;
    const existing = this.pathStack.getPathStack();
    const paths: NavPathInfo[] = routes.map(route => {
      const identity = encodeRoute(route);
      const retained = existing.find(path => path.name === route.name && path.param === identity);
      return retained || new NavPathInfo(route.name, identity, () => { this.nativePop(identity); });
    });
    if (this.state.screen === 'diagnostics') paths.push(new NavPathInfo('HarmonyDiagnostics', '', () => { this.nativePop('HarmonyDiagnostics'); }));
    if (this.state.screen === 'phoneOps') paths.push(new NavPathInfo('HarmonyPhoneOps', '', () => { this.nativePop('HarmonyPhoneOps'); }));
    if (this.state.screen === 'probe') paths.push(new NavPathInfo('PangProbe', '', () => { this.nativePop('PangProbe'); }));
    if (this.state.screen === 'tasks') paths.push(new NavPathInfo('PangTasks', '', () => { this.nativePop('PangTasks'); }));
    if (this.state.screen === 'gallery') paths.push(new NavPathInfo('PangGallery', '', () => { this.nativePop('PangGallery'); }));
    if (this.state.screen === 'localImport') paths.push(new NavPathInfo('LocalConversationImport', '', () => { this.nativePop('LocalConversationImport'); }));
    if (this.state.screen === 'localUsage') paths.push(new NavPathInfo('PangUsage', '', () => { this.nativePop('PangUsage'); }));
    if (this.state.screen === 'backupInventory') paths.push(new NavPathInfo('PangBackupInventory', '', () => { this.nativePop('PangBackupInventory'); }));
    if (this.state.screen === 'localRoles') paths.push(new NavPathInfo('PangLocalRoles', '', () => { this.nativePop('PangLocalRoles'); }));
    if (this.state.screen === 'localDiagnostics') paths.push(new NavPathInfo('PangLocalDiagnostics', '', () => { this.nativePop('PangLocalDiagnostics'); }));
    if (this.state.screen === 'projects') paths.push(new NavPathInfo('PangProjects', '', () => { this.nativePop('PangProjects'); }));
    if(localIdentity)paths.push(new NavPathInfo(this.localPanelDestination(),localIdentity,()=>{this.nativePop(localIdentity);}));
    this.pathStack.setPathStack(paths);
    this.syncing = false;
  }
  private nativePop(identity: string): void {
    if (this.syncing) return;
    this.pathKey = '';
    if(identity.startsWith('PangLocalPanel:')){if(identity===this.localPanelIdentity())this.controller?.back();return;}
    const route = this.state.routes[this.state.routes.length - 1];
    if (identity === 'PangBackupInventory' ? this.state.screen === 'backupInventory' : identity === 'PangLocalRoles' ? this.state.screen === 'localRoles' : identity === 'PangUsage' ? this.state.screen === 'localUsage' : identity === 'PangLocalDiagnostics' ? this.state.screen === 'localDiagnostics' : identity === 'PangProjects' ? this.state.screen === 'projects' : identity === 'LocalConversationImport' ? this.state.screen === 'localImport' : identity === 'PangGallery' ? this.state.screen === 'gallery' : identity === 'PangTasks' ? this.state.screen === 'tasks' : identity === 'PangProbe' ? this.state.screen === 'probe' : identity === 'HarmonyPhoneOps' ? this.state.screen === 'phoneOps' : identity === 'HarmonyDiagnostics' ? this.state.screen === 'diagnostics' : route !== undefined && encodeRoute(route) === identity) this.controller?.back();
  }
  @Builder private error() {
    if (this.state.error) {
      Row({ space: S.Dp8 }) {
        Text(this.state.error).fontSize(F.Body2).fontColor($r('app.color.miuix_error')).layoutWeight(1).copyOption(CopyOptions.LocalDevice)
        Button($r('app.string.action_close')).backgroundColor($r('app.color.eta_transparent')).fontColor($r('app.color.miuix_error')).onClick(() => this.controller?.dismissError())
      }.width('100%').padding(S.Dp12)
    }
  }
  @Builder private homeContent() {
    Column() {
      AgentTopBar({ conversationTitle: this.state.chat.rows.length>0?this.state.chat.title:'', contextUsage:this.state.contextUsage, route: AppRouteName.Home, isWide: this.widthVp >= P.WideScreenMinWidth, isEnabled: !this.state.busy,
        onOpenPane: () => this.controller?.drawer(true), onNewConversation: () => { void this.controller?.newConversation(); },localSearch:this.localPanelsReady(),onOpenLocalSearch:()=>{this.controller?.openLocalSearch();} })
      this.error()
      PangTaskCapsule({ view: localTasksFor(this.controller, this.state), onOpen: () => { this.controller?.navigate('tasks'); } })
      PangLocalChatNotice({ shell: this.state, controller: this.controller, preview: this.preview })
      Column() {
        AgentHomeScreen({state:this.state,keyboardVisible:this.keyboardVisible,controller:this.controller})
      }.width('100%').layoutWeight(1)
    }.width('100%').height('100%').backgroundColor($r('app.color.miuix_background'))
  }
  @Builder private pane() {
    // The navigation body stays mounted behind a native destination. Only one
    // ConversationPanePanel may own the existing mutation confirmation host.
    if(this.state.localPanel){Blank().width('100%').height('100%')}
    else if(this.localPanelsReady()){
      ConversationPanePanel({state:this.state,controller:this.controller,onCloseSidebar:()=>this.controller?.drawer(false),
        onOpenHistory:()=>{this.controller?.openHistory();},onOpenLocalSearch:()=>{this.controller?.openLocalSearch();}})
    }else{ConversationPanePanel({state:this.state,controller:this.controller})}
  }
  @Builder private localHistory(){
    if(this.state.localPanel?.kind==='history'||this.state.localPanel?.kind==='archive'){
      ConversationPanePanel({state:this.state,controller:this.controller,viewMode:this.state.localPanel?.kind==='archive'?'archive':'history',
        onHistoryBack:()=>{this.controller?.back();},onArchiveMode:(archived:boolean)=>this.historyArchiveMode(archived),
        onNewHistoryConversation:()=>{void this.controller?.newConversation();}})
    }
  }
  @Builder private settingsContent(category:PangSettingsCategoryKey|''){
    SettingsScreen({state:this.state,controller:this.controller,category:category,onOpenCategory:this.localCategoryAction(),
      onBack:()=>{this.controller?.back();},localDataAvailable:false,localDiagnosticsAvailable:false,localRolesAvailable:false,
      onOpenLocalImport:this.localImportEntryAction(),onOpenBackupInventory:this.backupInventoryEntryAction(),
      onOpenLocalDiagnostics:this.localDiagnosticsEntryAction(),onOpenLocalRoles:this.localRolesEntryAction(),onOpenHarmonyEntry:this.harmonyEntryAction()})
  }
  @Builder private destination(name: string) {
    NavDestination() {
      Column() {
        this.error()
        Column() {
          if (name === AppRouteName.ModelProviders) { ModelProviderListScreen({ state: this.state, controller: this.controller }) }
          else if (name === AppRouteName.ModelProviderDetail || name === AppRouteName.ModelProviderNew) { ModelProviderDetailScreen({ state: this.state, controller: this.controller }) }
          else if (name === AppRouteName.CommunityCatalog) { CommunityCatalogScreen({state:this.state,controller:this.controller}) }
          else if (name === AppRouteName.CommunityCatalogProvider) { CommunityCatalogProviderScreen({state:this.state,controller:this.controller}) }
          else if (name === 'HarmonyDiagnostics') { DiagnosticsPage({ state: this.state, controller: this.controller }) }
          else if (name === 'LocalConversationImport') { LocalConversationImportScreen({ state: this.state, controller: this.controller, onBack: () => { this.controller?.back(); } }) }
          else if (name === 'PangBackupInventory') { PangBackupInventoryScreen({ pickerEnabled: !this.preview && this.state.ready, onBack: (): void => { this.controller?.back(); } }) }
          else if (name === 'PangLocalRoles') { PangLocalRoleScreen({ repository: this.controller?.ports.localRoles??null, onBack: (): void => { this.controller?.back(); } }) }
          else if (name === 'PangUsage') { PangUsageScreen({ readSnapshot: () => this.gallerySnapshot(), onBack: (): void => { this.controller?.back(); } }) }
          else if (name === 'PangLocalDiagnostics') { PangLocalDiagnosticsScreen({ appReady: this.state.ready, appBusy: this.state.busy, blurEnabled: this.state.appearance.blurEnabled, progressiveBlur: this.state.appearance.topBarBlurStyle === 'progressive', onBack: (): void => { this.controller?.back(); } }) }
          else if (name === 'PangProjects') { PangProjectsScreen({ readSnapshot: () => this.gallerySnapshot(), onCreate: (name:string) => this.createProject(name), onRename: (id:string,name:string) => this.renameProject(id,name), onMove: (id:string,projectId:string|null) => this.moveProjectConversation(id,projectId), onOpenSource: (id:string) => this.openGallerySource(id), onBack: () => { this.controller?.back(); } }) }
          else if (name === 'PangGallery') { PangGalleryScreen({ readSnapshot: () => this.gallerySnapshot(), onOpenSource: (id: string) => this.openGallerySource(id), onBack: () => { this.controller?.back(); },attachFullOwner:(back:()=>boolean,sync:()=>void)=>this.attachGalleryFullOwner(back,sync) }) }
          else if (name === 'PangTasks') { PangTaskCenter({ view: localTasksFor(this.controller, this.state), controller: this.controller, blurEnabled: this.state.appearance.blurEnabled, progressiveBlur: this.state.appearance.topBarBlurStyle === 'progressive', onBack: () => { this.controller?.back(); } }) }
          else if (name === 'PangProbe') { PangTrialScreen({ preview: this.preview, blurEnabled: this.state.appearance.blurEnabled, progressiveBlur: this.state.appearance.topBarBlurStyle === 'progressive', onBack: () => { this.controller?.back(); } }) }
          else if (name === 'HarmonyPhoneOps') { PhoneOpsScreen({ shell: this.controller }) }
          else if (name === AppRouteName.Settings) { this.settingsContent('') }
          else if (name === 'PangLocalSettingsCategory'&&this.state.localPanel?.kind==='settingsCategory') { this.settingsContent(this.localCategory()) }
          else if (name === 'PangLocalSearch'&&this.state.localPanel?.kind==='localSearch') {
            PangLocalSearch({conversations:this.state.conversations,availableSettingRows:availableShellSettingRows(this.settingAvailability()),resultQuery:this.state.search,
              ready:this.state.ready,failed:false,onSearchChange:(query:string)=>this.controller?.searchConversations(query),
              onSelectConversation:(id:string)=>{void this.controller?.selectConversation(id);},
              onOpenSetting:(category:PangSettingsCategoryKey,row:string)=>this.openSearchSetting(category,row),onBack:()=>{this.controller?.back();}})
          }
          else if ((name === 'PangLocalHistory'&&this.state.localPanel?.kind==='history')||(name === 'PangLocalArchive'&&this.state.localPanel?.kind==='archive')) { this.localHistory() }
          else if (name === AppRouteName.McpServers || name === AppRouteName.McpServerDetail) { McpServersScreen({state:this.state,controller:this.controller,isDetail:name===AppRouteName.McpServerDetail}) }
          else if (name === AppRouteName.Memory) { AgentMemoryScreen({state:this.state,controller:this.controller,keyboardVisible:this.keyboardVisible}) }
          else if (name === AppRouteName.AppearanceSettings) { AppearanceSettingsScreen({state:this.state,controller:this.controller}) }
        }.layoutWeight(1).width('100%')
      }.width('100%').height('100%')
    // 底色画在 NavDestination 上，才会一直铺到状态栏和屏幕底边，跟着页面一起滑。
    }.backgroundColor(name==='PangLocalHistory'||name==='PangLocalArchive'?$r('app.color.pang_canvas'):$r('app.color.pang_grouped_canvas'))
      .hideTitleBar(true).onBackPressed(() => { if(name==='PangGallery'&&this.galleryFullOwner.back())return true;this.controller?.back(); return true; })
  }
  @Builder private modelSheet() { RemoteModelImportSheet({ state: this.state, controller: this.controller }) }
  private attachGalleryFullOwner(back:()=>boolean,sync:()=>void):GalleryFullAccess|null {
    const owner=this.controller;if(!owner)return null;
    return this.galleryFullOwner.attach(()=>{
      const same=owner===this.controller;
      if(!same||!canReadGalleryFull(this.state,true,owner.runtime.active()))return false;
      return canReadGalleryFull(owner.snapshot(),same,owner.runtime.active());
    },(id:string)=>owner.ports.chats.get(id)??null,back,sync);
  }
  private gallerySnapshot(): ConversationDocument | null {
    return this.state.ready && this.controller ? this.controller.ports.chats.snapshot() : null;
  }
  private async openGallerySource(id: string): Promise<boolean> {
    const c = this.controller;
    if (!c || !this.state.ready || this.state.busy || !c.ports.chats.get(id)) return false;
    await c.selectConversation(id);
    return c.ports.chats.selectedId === id && c.navigation.screen === 'chat';
  }
  private async createProject(name:string):Promise<boolean> {
    const c=this.controller;if(!c||!this.state.ready||this.state.busy)return false;
    const id=await c.ports.chats.createLocalProject(name);
    return c.ports.chats.snapshot().projects?.some(p=>p.id===id)===true;
  }
  private async renameProject(id:string,name:string):Promise<boolean> {
    const c=this.controller;if(!c||!this.state.ready||this.state.busy)return false;
    await c.ports.chats.renameLocalProject(id,name);
    return c.ports.chats.snapshot().projects?.some(p=>p.id===id)===true;
  }
  private async moveProjectConversation(id:string,projectId:string|null):Promise<boolean> {
    const c=this.controller;if(!c||!this.state.ready||this.state.busy)return false;
    await c.ports.chats.moveLocalConversation(id,projectId);
    return (c.ports.chats.get(id)?.projectId??null)===projectId;
  }
  private hubTab(): PangHubTab {
    if (this.state.screen === 'projects') return 'projects';
    if (this.state.screen === 'gallery') return 'gallery';
    if (this.state.screen === 'tasks') return 'tasks';
    return 'chat';
  }
  private showHub(): boolean {
    return this.state.ready && !this.state.localPanel && !this.keyboardVisible && !(this.state.screen === 'chat' && this.state.drawer) &&
      (this.state.screen === 'chat' || this.state.screen === 'projects' || this.state.screen === 'gallery' || this.state.screen === 'tasks');
  }
  @Builder private tabs(vertical: boolean) {
    PangHomeTabs({active:this.hubTab(),vertical:vertical,interactive:!this.state.busy,onSelect:(tab:PangHubTab)=>this.controller?.navigateHub(tab)})
  }
  @Builder private navigationBody() {
    Navigation(this.pathStack) {
      ConversationSidePaneScaffold({ isOpen: this.state.drawer, isCurrent: this.state.screen === 'chat' && !this.state.localPanel,
        pane: () => { this.pane(); }, content: () => { this.homeContent(); }, onOpenChange: (open: boolean) => this.controller?.drawer(open) })
    }.mode(NavigationMode.Stack).hideTitleBar(true).navDestination(this.destination)
      .width('100%').layoutWeight(1).backgroundColor($r('app.color.miuix_background'))
      .bindSheet($$this.sheetVisible, this.modelSheet, { height: (ProviderMetrics.SheetHeightFraction*100)+'%', showClose: false,
        backgroundColor: $r('app.color.miuix_surface'), onDisappear: () => { if(this.state.sheet === 'catalog') this.controller?.back(); } })
  }
  build() {
    Row() {
      if(this.showHub()&&this.widthVp>=PangHomeTabMetrics.WideThreshold){this.tabs(true)}
      Column() {
        this.navigationBody()
        if(this.showHub()&&this.widthVp<PangHomeTabMetrics.WideThreshold){this.tabs(false)}
        // Test-only self process evidence; default product and nonfixture states return empty.
        if(productChatProcessWitness(this.state)!==''){
          Text(productChatProcessWitness(this.state)).id('eta-fixture-process-witness').fontSize(F.Footnote1)
            .height(S.Dp20).width('100%').textAlign(TextAlign.Center).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        }
      }.layoutWeight(1).height('100%')
    }.width('100%').height('100%').backgroundColor($r('app.color.miuix_background'))
      .onAreaChange((_old, area) => {const width=Number(area.width);if(this.widthVp!==width)this.widthVp=width;})
  }
}
