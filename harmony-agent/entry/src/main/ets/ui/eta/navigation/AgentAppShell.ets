// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppShell.kt, AgentAppRoot.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DockMode,stageCanvasHeight } from '../../../core/eta/browser/chatBrowserDock';
import { SearchReturn } from '../../../core/pang/shell/globalSearch';
import { browserCompanionPaneWidth } from '../../../core/eta/browser/browserCompanion';
import { BrowserHost } from '../../../platform/BrowserHost';
import { BrowserReceipt,BrowserReceiptOwner,recordedBrowserReceipts } from '../../../core/eta/browser/browserStrip';
import { BrowserPanel } from '../../../components/BrowserPanel';
import { ConversationPanePanel } from '../components/ConversationPanePanel';
import { productChatModelId } from '../../../platform/ChatProduct';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { localPanelDestination, destinationSettingsCategory } from '../../../core/eta/etaShellNavigation';
import { AppRouteName, encodeRoute } from '../../../core/eta/routes';
import { EtaPageDefaults as P, EtaProviderDefaults as ProviderMetrics, EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { modelCount } from '../../../core/eta/modelPicker';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { AgentHomeScreen } from '../screens/AgentHomeScreen';
import { RemoteModelImportSheet } from '../pages/providers/RemoteModelImportSheet';
import { CommunityCatalogScreen, CommunityCatalogProviderScreen } from '../pages/providers/CommunityCatalogScreens';
import { DiagnosticsPage } from '../screens/DiagnosticsPage';
import {McpServersScreen} from '../screens/McpServersScreen';
import { PangMemoryScreen } from '../../pang/library/PangMemoryScreen';
import { SettingsScreen } from '../screens/SettingsScreen';
import { AppearanceSettingsScreen } from '../screens/AppearanceSettingsScreen';
import { swipedBack } from '../../../core/pang/shell/runIndicators';
import { runningAtHome } from '../../../core/pang/shell/homeRunning';
import { CapsuleAction,capsuleAction,localTasksFor,performCapsuleAction } from '../../../core/tasks/localTaskView';
import { PangTaskCapsule } from '../../harmony/PangTaskCapsule';
import { PangLocalChatNotice } from '../../harmony/PangLocalChatNotice';
import { TasksPages } from '../../pang/tasks/TasksPages';
import { PangTrialScreen } from '../../harmony/PangTrialScreen';
import { LocalConversationImportScreen } from '../pages/import/LocalConversationImportScreen';
import { LocalProjectDeletionTarget, LocalProjectMoveDirection, LocalProjectOrderTarget, projectOrderAfterMove } from '../../../core/eta/presentation/localProjects';
import { editProjectDirectory } from '../../../core/pang/library/projectDirectory';
import { PangProjectsHubTab } from '../../pang/library/PangProjectsHubTab';
import { ModelPages } from '../../pang/model/ModelPages';
import { DataPages } from '../../pang/data/DataPages';
import { PangCharacterScreen } from '../../pang/library/PangCharacterScreen';
import { PangBackupInventoryScreen } from '../../harmony/PangBackupInventoryScreen';
import { canReadGalleryFull, GalleryFullOwner, GalleryFullAccess } from '../../../core/pang/data/galleryFullOwner';
import { ImageUndoToast } from '../../pang/media/ImageUndoToast';
import { HubBarEditor } from '../../pang/shell/HubBarEditor';
import { PangHomeTabs, PangHubTab, PangHomeTabMetrics } from '../components/PangHomeTabs';
import { ConversationDocument } from '../../../core/conversations';
import { PhoneOpsScreen } from '../../harmony/PhoneOpsScreen';
import { ConversationSidePaneScaffold } from '../components/ConversationSidePaneScaffold';
import { AgentTopBar } from './AgentTopBar';
import { ChatLongImagePreviewPage } from '../../pang/data/ChatLongImagePreviewPage';
import { LongImagePaletteInput } from '../../pang/data/PangLongImageMemoryPreview';
import { PangLinePage, linePageIdentity, linePageFromIdentity } from '../../../core/pang/base/linePages';
import { PangLinePages } from '../../pang/base/PangLinePages';
import { PangLocalSearch } from '../../pang/shell/PangLocalSearch';
import { PangSettingsCategoryKey, PangSettingsAvailability, availableShellSettingRows, availableSettingsCategories } from '../../../core/pang/shell/settingsCategories';
import { productChatProcessWitness } from '../../../platform/ChatProduct';

/** 还没搬进各条线的老页面。新页面走 linePages，不再加到这里。 */
const SPECIAL_SCREENS:Record<string,string>={'diagnostics':'HarmonyDiagnostics','phoneOps':'HarmonyPhoneOps','probe':'PangProbe','tasks':'PangTasks','gallery':'PangGallery',
  'localImport':'LocalConversationImport','localUsage':'PangUsage','backupInventory':'PangBackupInventory','localRoles':'PangLocalRoles','localDiagnostics':'PangLocalDiagnostics','projects':'PangProjects'};

@Component
export struct AgentAppShell {
  @Provide('pangFoldFinished') private foldFinished:boolean=true;
  @Prop @Watch('sync') state: ShellState = emptyShellState();
  controller: FoundationController | undefined = undefined;
  @Prop keyboardVisible: boolean = false;
  @Prop preview: boolean = false;
  // Only FoundationPreview may supply the explicit synthetic native palette.
  readLongImagePreviewFixturePalette:()=>LongImagePaletteInput|null=()=>null;
  // The candidate outer workspace owns the rail when explicitly supplied.
  // The normal product and all existing entry points keep the default false.
  @Prop externalWorkspaceRail:boolean=false;
  @Prop externalWorkspaceList:boolean=false;
  private pathStack: NavPathStack = new NavPathStack();
  private pathKey: string = '';
  private syncing: boolean = false;
  @State private startupNotice:string='';
  private startupTimer:number=-1;
  aboutToDisappear():void{clearTimeout(this.startupTimer);clearTimeout(this.dockUpdate);this.dockUpdate=-1;}
  private showStartupNotice():void{
    if(this.startupNotice||!this.state.ready||this.state.busy)return;
    const next=this.controller?.takeStartupNotice();
    if(!next)return;
    this.startupNotice=next;
    clearTimeout(this.startupTimer);
    this.startupTimer=setTimeout(()=>{
      this.startupNotice='';
      this.showStartupNotice();
    },next==='crash'?4000:2000);
  }
  @Builder private startupOverlay(){
    if(this.startupNotice!==''){
      Row({space:8}){
        Image($r('app.media.pang_paw')).width(16).height(16).objectFit(ImageFit.Contain)
          .fillColor($r('app.color.pang_accent')).accessibilityLevel('no')
        Text(this.startupNotice==='crash'?$r('app.string.crash_notice_last_exit'):$r('app.string.launcher_conversation_missing'))
          .fontSize(15).lineHeight('20fp').fontColor($r('app.color.pang_text_primary')).flexShrink(1)
        if(this.startupNotice==='crash'){
          Button($r('app.string.crash_notice_view')).id('startup-crash-view').fontSize(15)
            .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_accent'))
            .constraintSize({minWidth:48,minHeight:44}).padding({left:8,right:8}).enabled(!this.state.busy)
            .onClick(()=>{
              if(this.controller?.openLinePage('LocalDiagnostics')){
                clearTimeout(this.startupTimer);
                this.startupNotice='';
              }
            })
        }
      }.id('startup-notice').backgroundColor($r('app.color.pang_surface')).borderRadius(24)
        .shadow({radius:12,color:$r('app.color.eta_preference_divider')})
        .padding({left:16,right:12,top:6,bottom:6}).constraintSize({maxWidth:'92%',minHeight:44})
        .margin({bottom:96})
    }
  }
  private galleryFullOwner:GalleryFullOwner=new GalleryFullOwner();
  private legacyCharacterBack:(()=>boolean)|null=null;
  private attachLegacyCharacterBack(handler:()=>boolean):()=>void{this.legacyCharacterBack=handler;return ()=>{if(this.legacyCharacterBack===handler)this.legacyCharacterBack=null;};}
  @State private browserWidthVp:number=0;
  @Provide('pangSheetViewport') private sheetViewport:number=0;
  onBrowserFull:(active:boolean)=>void=()=>{};
  @State @Watch('browserStageChanged') private browserFull:boolean=false;
  private browserStageChanged():void{this.onBrowserFull(this.browserFull);}
  @State private browserMode:DockMode='expanded';
  private dockUpdate:number=-1;
  private postDockMode(mode:DockMode):void{
    // Prop watchers and Web teardown both run within ArkUI's render pass.
    // Coalesce notifications, then publish one layout after that pass.
    clearTimeout(this.dockUpdate);
    this.dockUpdate=setTimeout(()=>{
      this.dockUpdate=-1;
      if(this.state.browserOpen){
        this.browserMode=mode;
      }else{
        this.browserMode='expanded';
        this.browserFull=false;
        this.desktopCanvas=false;
      }
    },0);
  }
  @State private browserReopen:number=0;
  @State private composerHeight:number=118;
  @State private homeHeight:number=0;
  @State private desktopCanvas:boolean=false;
  private browserHeight():number {
    if(!this.state.browserOpen||this.browserFull||this.browserWidthVp>0||this.browserMode==='hidden')return 0;
    if(this.browserMode==='capsule')return 52;
    const canvas=stageCanvasHeight(this.desktopCanvas,this.widthVp-44,this.homeHeight+56);
    return canvas+56+48+44+12;
  }
  private browserReply():boolean{
    const messages=this.state.chat.messages;
    const last=messages[messages.length-1];
    return !!last&&last.kind==='assistant'&&last.isStreaming&&last.content.length>0;
  }
  @Provide('pangBrowserReceiptOwner') private browserReceipts:BrowserReceiptOwner={
    read:(step:string):BrowserReceipt[]=>this.readReceipts(step),
    watch:(update:()=>void):()=>void=>{
      const host=BrowserHost.current;
      if(!host||host.owner!==this.state.chat.id)return ()=>{};
      return host.receipts.watch(update);
    },
    open:(step:string):void=>{
      const id=this.state.chat.id;
      if(!this.controller?.canConfirmTool(id)||!this.readReceipts(step).length)return;
      if(this.controller.browserAvailable(id)){this.browserReopen++;return;}
      this.controller.toggleBrowser();
    }
  };
  private readReceipts(step:string):BrowserReceipt[]{
    const fallback=recordedBrowserReceipts(this.state.chat.messages,step);
    if(!fallback.length)return [];
    const current=BrowserHost.current;
    if(!current||current.owner!==this.state.chat.id||!current.frameReady())return fallback;
    const live=current.receipts.read();
    return live.length?live:fallback;
  }
  private openBrowser():void{
    if(this.state.browserOpen&&this.browserMode==='hidden'&&this.browserWidthVp===0){this.browserReopen++;return;}
    this.controller?.toggleBrowser();
  }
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
    return ():void=>{c.openLocalDiagnosticsLinePageFromSettings();};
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
    return {memory:!!this.controller?.memory,appearance:!!this.controller?.ports.appearance,haptics:!!this.controller?.ports.appearance,language:!!this.controller?.ports.setLanguage,runtimePreferences:!!this.controller?.ports.runtimePreferences,
      completionReview:!!this.controller?.ports.appearance,
      defaultEffort:(this.controller?.defaultEffortChoices().efforts.length??0)>1,
      localImport:!!this.localImportEntryAction(),localBackup:!!this.backupInventoryEntryAction(),localDiagnostics:!!this.localDiagnosticsEntryAction(),localRoles:!!this.localRolesEntryAction(),harmonyEntries:!!this.harmonyEntryAction(),sourceLink:true,linePages:this.localPanelsReady()};
  }
  private localPanelIdentity():string{
    const name=localPanelDestination(this.state.localPanel);
    return name?'PangLocalPanel:'+name:'';
  }
  private localCategoryAction():((key:PangSettingsCategoryKey)=>void)|undefined{
    return this.localPanelsReady()?(key:PangSettingsCategoryKey):void=>{this.controller?.openSettingsCategory(key);}:undefined;
  }
  private openSearchSetting(category:PangSettingsCategoryKey,row:string,origin:SearchReturn):void{
    if(!this.localPanelsReady()||this.state.localPanel?.kind!=='localSearch')return;
    const known=availableSettingsCategories(availableShellSettingRows(this.settingAvailability())).find(item=>item.key===category);
    if(known?.sections.some(section=>section.rows.includes(row)))this.controller?.openSettingsCategory(category,origin);
  }
  private historyArchiveMode(archived:boolean):void{
    if(archived&&this.state.localPanel?.kind==='history')this.controller?.openArchive();
    else if(!archived&&this.state.localPanel?.kind==='archive')this.controller?.back();
  }
  private sync(): void {
    if(!this.state.browserOpen&&(this.dockUpdate!==-1||this.browserFull||this.browserMode!=='expanded'||this.desktopCanvas)){
      this.postDockMode('expanded');
    }
    this.foldFinished=this.state.appearance.foldFinishedProcess!==false;
    this.showStartupNotice();
    this.galleryFullOwner.sync();
    this.sheetVisible = this.state.sheet === 'catalog';
    const routes = this.state.routes.slice(1);
    const localIdentity=this.localPanelIdentity();
    const special=SPECIAL_SCREENS[this.state.screen]||'';
    const pages=this.state.linePages.map((page:PangLinePage,depth:number)=>linePageIdentity(page,depth));
    const retained:string[]=this.state.screen==='appearance'&&routes[routes.length-1]?.name===AppRouteName.AppearanceSettings?
      this.controller?.navigation.appearanceParentIdentities()??[]:[];
    const key=[...routes.map(encodeRoute),...retained,special,localIdentity,...pages].join('\n');
    if (key === this.pathKey) return;
    this.pathKey = key;
    this.syncing = true;
    const existing = this.pathStack.getPathStack();
    // 没变的那几层沿用原来的，返回时下面的页还停在离开的位置。
    const path=(name:string,identity:string):NavPathInfo=>
      existing.find(item=>item.name===name&&item.param===identity)||new NavPathInfo(name,identity,()=>{this.nativePop(identity);});
    const paths:NavPathInfo[]=routes.map(route=>path(route.name,encodeRoute(route)));
    // A settings child must push over the original desktop pages, not
    // replace and rebuild both native destinations on every round trip.
    for(const identity of retained)paths.splice(paths.length-1,0,path(identity,identity));
    if(special)paths.push(path(special,special));
    if(localIdentity)paths.push(path(localPanelDestination(this.state.localPanel),localIdentity));
    for(const identity of pages)paths.push(path(identity,identity));
    this.pathStack.setPathStack(paths);
    this.syncing = false;
  }
  private nativePop(identity: string): void {
    if (this.syncing) return;
    this.pathKey = '';
    if(identity.startsWith('PangLocalPanel:')){if(identity===this.localPanelIdentity())this.controller?.back();return;}
    const pages=this.state.linePages;
    if(linePageFromIdentity(identity)){if(pages.length&&linePageIdentity(pages[pages.length-1],pages.length-1)===identity)this.controller?.back();return;}
    const route = this.state.routes[this.state.routes.length - 1];
    const special=SPECIAL_SCREENS[this.state.screen]||'';
    if(special?identity===special:route!==undefined&&encodeRoute(route)===identity)this.controller?.back();
  }
  @Builder private error() {
    if (this.state.error) {
      Row({ space: S.Dp8 }) {
        Text(this.state.error==='SUBAGENTS_UNAVAILABLE'?$r('app.string.subagent_read_failed'):this.state.error)
          .fontSize(F.Body2).fontColor($r('app.color.miuix_error')).layoutWeight(1).copyOption(CopyOptions.LocalDevice)
        Button($r('app.string.action_close')).backgroundColor($r('app.color.eta_transparent')).fontColor($r('app.color.miuix_error')).onClick(() => this.controller?.dismissError())
      }.width('100%').padding(S.Dp12)
    }
  }
  @Builder private homeContent() {
    Stack(){
      Column() {
        AgentTopBar({find:this.state.chat.find,canFind:!this.state.chat.messageEdit,portrait:this.state.chat.rows.length?this.state.chat.portrait||'':'',onBrowser:()=>this.openBrowser(),conversationTitle: this.state.chat.rows.length>0?this.state.chat.title:'', contextUsage:this.state.contextUsage,
          controller:this.controller,statsConversationId:this.state.chat.id,backgroundCompacting:this.state.chat.compaction==='background'||this.state.chat.compaction==='manual',route: AppRouteName.Home, isWide: this.widthVp >= P.WideScreenMinWidth, isEnabled: !this.state.busy&&!this.state.chat.messageSelection.active,
          conversationModel:this.state.picker.selectedModel?.displayName||this.state.chat.model,
          currentModelName:this.state.chat.model,modelButtonId:productChatModelId(this.state),
          queuedModel:!!this.state.chat.queuedModel,changedModel:this.state.chat.changedModel||'',
          canChooseModel:(!this.state.chat.active||!!this.state.chat.nextTurnModel)&&this.state.chat.compaction!=='manual'&&this.state.chat.compaction!=='background'&&modelCount(this.state.picker)>0,
          onChooseModel:()=>{hideKeyboard(this.getUIContext());this.controller?.openTitleModelPicker();},
          canCompact:this.state.chat.canCompact===true,onCompact:()=>{void this.controller?.compactContext(this.state.chat.id);},
          canSelectMessages:this.state.chat.messageSelection.eligibleIds.length>0&&!this.state.chat.messageSelection.active,
          selectionPageToken:this.state.chat.messageSelection.pageToken,selectionConversationId:this.state.chat.messageSelection.conversationId,
          onSelectMessages:(token:number,conversationId:string)=>{this.controller?.startMessageSelection(token,conversationId);},
          onOpenPane: () => this.controller?.drawer(true), onNewConversation: () => { void this.controller?.newConversation(); },localSearch:this.localPanelsReady(),onOpenLocalSearch:()=>{this.controller?.openLocalSearch();} })
          .visibility(this.state.browserOpen&&this.browserFull?Visibility.None:Visibility.Visible)
        this.error()
        // Both layouts keep one Web node alive. On narrow screens reserve
        // space above the existing composer so keyboard focus never moves.
        Stack({alignContent:Alignment.BottomEnd}){
          Column(){
            Stack({alignContent:Alignment.Top}) {
              AgentHomeScreen({state:this.state,keyboardVisible:this.keyboardVisible,controller:this.controller,
                browserHeight:this.browserHeight(),onComposerHeight:(height:number)=>{
                  if(height>0&&height!==this.composerHeight)this.composerHeight=height;
                }})
              Row({space:S.Dp4}) {
                if(!runningAtHome(this.controller,this.state,this.keyboardVisible).length){
                PangTaskCapsule({ view: localTasksFor(this.controller, this.state),
                  action:capsuleAction(this.state,localTasksFor(this.controller,this.state)),
                  onAct:(action:CapsuleAction)=>{if(this.controller)void performCapsuleAction(this.controller,action);},
                  onOpen: () => { this.controller?.navigate('tasks'); } })
                }
                PangLocalChatNotice({ shell: this.state, controller: this.controller, preview: this.preview })
              }.width('96%').justifyContent(FlexAlign.Center).hitTestBehavior(HitTestMode.Transparent)
            }.width('100%').layoutWeight(1)
          }.width('100%').height('100%').padding({right:this.state.browserOpen?this.browserWidthVp:0})
            .visibility(this.state.browserOpen&&this.browserFull?Visibility.None:Visibility.Visible)
          if(this.state.browserOpen){
            Column(){
              BrowserPanel({chatId:this.state.chat.id,fullScreen:this.browserFull,wide:this.browserWidthVp>0,compactBar:this.widthVp<380,
                running:this.state.chat.active,reply:this.browserReply(),requestOpen:this.browserReopen,
                keyboard:this.keyboardVisible,hasAttachments:!!this.state.chat.attachments?.length,
                onDesktop:(value:boolean)=>{this.desktopCanvas=value;},onDockMode:(mode:DockMode)=>{this.postDockMode(mode);},onFull:(active:boolean)=>{this.browserFull=active;},
                onClose:()=>{this.controller?.toggleBrowser();}})
            }.id(this.browserWidthVp>0?'pang-browser-companion':'pang-browser-inline')
              .width(this.browserFull?'100%':this.browserWidthVp>0?this.browserWidthVp:'100%')
              .height(this.browserFull||this.browserWidthVp>0?'100%':this.browserHeight())
              .margin({bottom:this.browserFull||this.browserWidthVp>0?0:this.composerHeight})
          }
        }.width('100%').layoutWeight(1).onAreaChange((_before:Area,current:Area)=>{
          const pane=browserCompanionPaneWidth(Number(current.width));
          if(this.browserWidthVp!==pane)this.browserWidthVp=pane;
          if(this.homeHeight!==Number(current.height))this.homeHeight=Number(current.height);
        })
      }.width('100%').height('100%').backgroundColor($r('app.color.miuix_background')).enabled(!this.state.chat.messageSelection.previewOpen)
        .accessibilityLevel(this.state.chat.messageSelection.previewOpen?'no-hide-descendants':'auto')
      if(this.state.chat.messageSelection.previewOpen){
        ChatLongImagePreviewPage({conversationId:this.state.chat.messageSelection.conversationId,session:this.state.chat.messageSelection.session,controller:this.controller,
          readPreviewFixturePalette:()=>this.preview?this.readLongImagePreviewFixturePalette():null}).width('100%').height('100%')
      }
    }.width('100%').height('100%')
  }
  @Builder private pane() {
    // Preserve the closing drawer until its spring finishes. Only the
    // active pane may present a conversation mutation dialog.
    if(this.localPanelsReady()){
      ConversationPanePanel({state:this.state,controller:this.controller,onCloseSidebar:()=>this.controller?.drawer(false),
        onOpenGallery:()=>this.controller?.navigateHub('gallery'),onOpenHistory:()=>{this.controller?.openHistory();},onOpenLocalSearch:()=>{this.controller?.openLocalSearch();}})
    }else{ConversationPanePanel({state:this.state,controller:this.controller})}
  }
  @Builder private localHistory(archived:boolean){
    ConversationPanePanel({state:this.state,controller:this.controller,viewMode:archived?'archive':'history',
      onHistoryBack:()=>{this.controller?.back();},onArchiveMode:(next:boolean)=>this.historyArchiveMode(next),
      onNewHistoryConversation:()=>{void this.controller?.newConversation();}})
  }
  @Builder private settingsContent(category:PangSettingsCategoryKey|''){
    SettingsScreen({state:this.state,controller:this.controller,category:category,onOpenCategory:this.localCategoryAction(),
      onBack:()=>{this.controller?.back();},localDataAvailable:false,localDiagnosticsAvailable:false,localRolesAvailable:false,
      onOpenLocalImport:this.localImportEntryAction(),onOpenBackupInventory:this.backupInventoryEntryAction(),
      onOpenLocalDiagnostics:this.localDiagnosticsEntryAction(),onOpenLocalRoles:this.localRolesEntryAction(),onOpenHarmonyEntry:this.harmonyEntryAction()})
  }
  private destinationBack(name:string):boolean{
    if((name==='PangGallery'||linePageFromIdentity(name)?.name==='ArtifactLibrary')&&this.galleryFullOwner.back())return true;
    if(name==='PangLocalRoles'&&this.legacyCharacterBack?.())return true;
    this.controller?.back();return true;
  }
  private finishSwipe(name:string,event:GestureEvent):void{
    const busy=this.state.busy||this.keyboardVisible||this.sheetVisible||this.state.sheet!=='none'||
      this.state.chat.messageSelection.previewOpen;
    if(swipedBack(this.state.appearance.swipeDismissEnabled,busy,this.widthVp,event.offsetX,event.offsetY,event.velocityX)){
      this.destinationBack(name);
    }
  }
  @Builder private destination(name: string) {
    NavDestination() {
      Column() {
        this.error()
        Column() {
          if (linePageFromIdentity(name)) { PangLinePages({ state:this.state, pickerEnabled:!this.preview&&this.state.ready, controller:this.controller, page:linePageFromIdentity(name),readArtifactSnapshot:()=>this.gallerySnapshot(),onOpenArtifactSource:(id:string)=>this.openGallerySource(id),attachArtifactFullOwner:(back:()=>boolean,sync:()=>void)=>this.attachGalleryFullOwner(back,sync) }) }
          // Retain the existing typed provider navigation and editor lifecycle; all three
          // product destinations render the model line's real Android-port pages.
          else if (name === AppRouteName.ModelProviders || name === AppRouteName.ModelProviderDetail || name === AppRouteName.ModelProviderNew) { ModelPages({state:this.state,controller:this.controller,name:name}) }
          else if (name === AppRouteName.CommunityCatalog) { CommunityCatalogScreen({state:this.state,controller:this.controller}) }
          else if (name === AppRouteName.CommunityCatalogProvider) { CommunityCatalogProviderScreen({state:this.state,controller:this.controller}) }
          else if (name === 'HarmonyDiagnostics') { DiagnosticsPage({ state: this.state, controller: this.controller }) }
          else if (name === 'LocalConversationImport') { LocalConversationImportScreen({ state: this.state, controller: this.controller, onBack: () => { this.controller?.back(); } }) }
          else if (name === 'PangBackupInventory') { PangBackupInventoryScreen({ pickerEnabled: !this.preview && this.state.ready, onBack: (): void => { this.controller?.back(); } }) }
          else if (name === 'PangLocalRoles') { PangCharacterScreen({ repository: this.controller?.ports.localRoles??null,language:this.state.language, onBack: (): void => { this.controller?.back(); },registerBack:(handler:()=>boolean)=>this.attachLegacyCharacterBack(handler) }) }
          // Legacy navigation identity can still be restored, but renders the same model-line page.
          else if (name === 'PangUsage') { ModelPages({state:this.state,controller:this.controller,name:'Usage'}) }
          else if (name === 'PangLocalDiagnostics') { DataPages({state:this.state,controller:this.controller,name:'LocalDiagnostics'}) }
          else if (name === 'PangProjects') { PangProjectsHubTab({ folders:this.controller?.ports.projectDirectory,
            takeProjectEditor:()=>this.controller?.takeProjectEditor()||'',returnToChat:()=>{this.controller?.back();},readSnapshot: () => this.gallerySnapshot(), onCreate: (name:string,guidance:string,uri:string) => this.createProject(name,guidance,uri), onRename: (id:string,name:string,guidance:string,uri:string) => this.renameProject(id,name,guidance,uri), onMove: (id:string,projectId:string|null) => this.moveProjectConversation(id,projectId), deletionAvailable:this.state.ready&&!!this.controller,onDelete:(target:LocalProjectDeletionTarget)=>this.deleteProject(target),reorderAvailable:this.state.ready&&!!this.controller,onReorder:(target:LocalProjectOrderTarget,direction:LocalProjectMoveDirection)=>this.reorderProject(target,direction),onOpenSource: (id:string) => this.openGallerySource(id),newChatAvailable:this.state.ready&&!!this.controller,onNewConversationInProject:async (id:string):Promise<boolean>=>await (this.controller?.newConversationInLocalProject(id)??Promise.resolve(false)) }) }
          else if (name === 'PangGallery') { DataPages({state:this.state,controller:this.controller,name:'ArtifactLibrary',readSnapshot:()=>this.gallerySnapshot(),onOpenSource:(id:string)=>this.openGallerySource(id),attachFullOwner:(back:()=>boolean,sync:()=>void)=>this.attachGalleryFullOwner(back,sync)}) }
          else if (name === 'PangTasks') { TasksPages({state:this.state,controller:this.controller,name:'Tasks'}) }
          else if (name === 'PangProbe') { PangTrialScreen({ preview: this.preview, blurEnabled: this.state.appearance.blurEnabled, progressiveBlur: this.state.appearance.topBarBlurStyle === 'progressive', onBack: () => { this.controller?.back(); } }) }
          else if (name === 'HarmonyPhoneOps') { PhoneOpsScreen({ shell: this.controller }) }
          else if (name === AppRouteName.Settings) { this.settingsContent('') }
          else if (destinationSettingsCategory(name)!=='') { this.settingsContent(destinationSettingsCategory(name)) }
          else if (name === 'PangLocalSearch') {
            PangLocalSearch({controller:this.controller,hapticEnabled:this.state.appearance.hapticsEnabled!==false,saving:this.state.busy,conversations:this.state.conversations,availableSettingRows:availableShellSettingRows(this.settingAvailability()),resultQuery:this.state.search,
              ready:this.state.ready,pending:this.controller?.searchPending()||false,failed:this.controller?.searchFailed()||false,onSearchChange:(query:string)=>this.controller?.searchConversations(query),
              onSelectConversation:(id:string)=>{void this.controller?.selectConversation(id);},
              onOpenSetting:(category:PangSettingsCategoryKey,row:string,origin:SearchReturn)=>this.openSearchSetting(category,row,origin),onBack:()=>{this.controller?.back();}})
          }
          else if (name === 'PangLocalHistory'||name === 'PangLocalArchive') { this.localHistory(name === 'PangLocalArchive') }
          else if (name === AppRouteName.McpServers || name === AppRouteName.McpServerDetail) { McpServersScreen({state:this.state,controller:this.controller,isDetail:name===AppRouteName.McpServerDetail}) }
          else if (name === AppRouteName.Memory) { PangMemoryScreen({state:this.state,controller:this.controller,keyboardVisible:this.keyboardVisible}) }
          else if (name === AppRouteName.AppearanceSettings) { AppearanceSettingsScreen({state:this.state,controller:this.controller}) }
        }.layoutWeight(1).width('100%')
      }.width('100%').height('100%')
    // 底色画在 NavDestination 上，才会一直铺到状态栏和屏幕底边，跟着页面一起滑。
    }.backgroundColor(name==='PangLocalHistory'||name==='PangLocalArchive'?$r('app.color.pang_canvas'):$r('app.color.pang_grouped_canvas'))
      .hideTitleBar(true).onBackPressed(()=>this.destinationBack(name))
      .gesture(PanGesture({direction:PanDirection.Right,distance:16})
        .onActionEnd((event:GestureEvent)=>this.finishSwipe(name,event)),GestureMask.Normal)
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
  private async createProject(name:string,guidance:string,uri:string):Promise<boolean> {
    const c=this.controller;if(!c||!this.state.ready||this.state.busy)return false;
    let id='';
    await editProjectDirectory(c.ports.chats,c.ports.projectDirectory,'',uri,async()=>{
      id=await c.ports.chats.createLocalProject(name,guidance,uri);
    }).catch((error:Error)=>{c.log('storage','project.create');throw error;});
    return c.ports.chats.snapshot().projects?.some(p=>p.id===id)===true;
  }
  private projectGrantWarning():void{
    try{this.getUIContext().getPromptAction().showToast({message:$r('app.string.project_grant_unconfirmed')});}
    catch(_){this.controller?.log('storage','project.directory.warning');}
  }
  private async renameProject(id:string,name:string,guidance:string,uri:string):Promise<boolean> {
    const c=this.controller;if(!c||!this.state.ready||this.state.busy)return false;
    const result=await editProjectDirectory(c.ports.chats,c.ports.projectDirectory,id,uri,async()=>{
      await c.ports.chats.renameLocalProject(id,name,guidance,uri);
    }).catch((error:Error)=>{c.log('storage','project.edit');throw error;});
    if(result==='savedWithGrantWarning')this.projectGrantWarning();
    return c.ports.chats.snapshot().projects?.some(p=>p.id===id)===true;
  }
  private async reorderProject(target:LocalProjectOrderTarget,direction:LocalProjectMoveDirection):Promise<boolean> {
    const c=this.controller,order=projectOrderAfterMove(target,direction);
    if(!c||!this.state.ready||this.state.busy||!order)return false;
    await c.ports.chats.reorderLocalProject(target,direction);
    const actual=c.ports.chats.snapshot().projects||[];
    return actual.length===order.length&&actual.every((project,index)=>project.id===order[index]);
  }
  private async deleteProject(target:LocalProjectDeletionTarget):Promise<boolean> {
    const c=this.controller;if(!c||!this.state.ready||this.state.busy)return false;
    const result=await editProjectDirectory(c.ports.chats,c.ports.projectDirectory,target.id,'',async()=>{
      await c.ports.chats.deleteLocalProject(target,true);
    }).catch((error:Error)=>{c.log('storage','project.delete');throw error;});
    if(result==='savedWithGrantWarning')this.projectGrantWarning();
    return !c.ports.chats.snapshot().projects?.some(p=>p.id===target.id);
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
    // Keep project navigation reachable from the active project and use the
    // existing tablet navigation rail. A normal phone chat has its own header.
    // In a two-pane workspace widthVp is the detail width, not the window.
    // Keep navigation in the detail pane unless the outer rail already owns it.
    if(!this.externalWorkspaceList&&this.state.screen==='chat'&&this.state.chat.rows.length&&
      !this.state.chat.projectId&&this.widthVp<P.WideScreenMinWidth)return false;
    return !(this.state.browserOpen&&this.browserFull) && !this.externalWorkspaceRail && !this.state.chat.messageSelection.active && this.state.ready && !this.state.localPanel && !this.state.linePages.length && !this.keyboardVisible && !(this.state.screen === 'chat' && this.state.drawer) &&
      (this.state.screen === 'chat' || this.state.screen === 'projects' || this.state.screen === 'gallery' || this.state.screen === 'tasks');
  }
  @Builder private tabs(vertical: boolean) {
    PangHomeTabs({controller:this.controller,running:this.state.runningCount??0,
      pending:this.state.pendingDesktopCount??-1,configured:this.state.appearance.barSlots,active:this.hubTab(),vertical:vertical,galleryInSidebar:true,onSelectDesktop:()=>{this.controller?.openLinePage('DesktopSessions');},interactive:!this.state.busy,onSelect:(tab:PangHubTab)=>this.controller?.navigateHub(tab)})
  }
  @Builder private navigationBody() {
    Navigation(this.pathStack) {
      ConversationSidePaneScaffold({ isOpen: this.state.drawer, isCurrent: this.state.screen === 'chat' && !this.state.chat.messageSelection.active && !this.state.localPanel && !this.state.linePages.length,
        pane: () => { this.pane(); }, content: () => { this.homeContent(); }, onOpenChange: (open: boolean) => this.controller?.drawer(open) })
        .accessibilityLevel(this.state.screen==='chat'&&!this.state.localPanel&&!this.state.linePages.length&&
          this.state.routes.length<=1?'auto':'no-hide-descendants')
    }.mode(NavigationMode.Stack).hideTitleBar(true).navDestination(this.destination)
      .width('100%').layoutWeight(1).backgroundColor($r('app.color.miuix_background'))
      .bindSheet($$this.sheetVisible, this.modelSheet, { height: (ProviderMetrics.SheetHeightFraction*100)+'%', showClose: false,
        backgroundColor: $r('app.color.miuix_surface'), onDisappear: () => { if(this.state.sheet === 'catalog') this.controller?.back(); } })
  }
  @Builder private shellBody49(){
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
      .onAreaChange((_old, area) => {const width=Number(area.width);if(this.widthVp!==width)this.widthVp=width;
        const height=Number(area.height);if(height>0&&height!==this.sheetViewport)this.sheetViewport=height;})
  }
  // Own the bottom bar, detail rail and task rail even in a standalone shell.
  @Provide({allowOverride:'pangHubBarEditing'}) private editingBar:boolean=false;
  @Builder private editBar(){
    HubBarEditor({controller:this.controller,configured:this.state.appearance.barSlots,onClose:()=>{this.editingBar=false;}})
  }
  build(){
    // Conditional content only. An empty overlay on Navigation intercepts its pointer hit tests.
    Stack({alignContent:Alignment.Bottom}){
      this.shellBody49()
      if(this.state.ready&&this.controller?.ports.images){ImageUndoToast({studio:this.controller?.ports.images})}
      this.startupOverlay()
    }.width('100%').height('100%')
      .bindSheet($$this.editingBar,this.editBar,{height:SheetSize.FIT_CONTENT,showClose:false,
        backgroundColor:$r('app.color.eta_transparent')})
  }
}
