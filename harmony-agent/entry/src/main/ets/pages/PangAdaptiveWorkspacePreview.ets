// Dedicated Previewer-only own-app workspace: the actual reusable layout
// and AgentAppShell composer with a synthetic local controller. This is not
// production integration or a physical device/fold/rotation test.
import { createWorkspacePreviewFixture, WorkspacePreviewFixture } from '../core/pang/shell/workspacePreviewFixture';
import { workspacePaneSizes } from '../core/pang/shell/workspaceSizing';
import { PangAdaptiveWorkspace } from '../ui/pang/shell/PangAdaptiveWorkspace';
import { PangWorkspaceConversationList } from '../ui/pang/shell/PangWorkspaceConversationList';
import { PangWorkspaceSettingsList } from '../ui/pang/shell/PangWorkspaceSettingsList';
import { PangSettingsCategory, PangSettingsCategoryKey, availableSettingsCategories, availableShellSettingRows } from '../core/pang/shell/settingsCategories';
import { WorkspaceListPage, workspaceListPage, workspaceSettingsCategoryAllowed } from '../core/pang/shell/workspaceRouting';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { PangHomeTabs, PangHubTab } from '../ui/eta/components/PangHomeTabs';
import { registerEtaFonts } from '../platform/EtaFonts';

@Component
struct WorkspacePreviewDetail {
  @Prop state:ShellState=emptyShellState();
  @Prop externalRail:boolean=false;
  @Prop externalList:boolean=false;
  fixture:WorkspacePreviewFixture=createWorkspacePreviewFixture();
  @State private mount:number=0;
  aboutToAppear():void{this.mount=this.fixture.nextDetailMount();}
  build(){
    Column(){
      Text('Detail mount: '+String(this.mount)).id('pang-workspace-detail-mount').fontSize(12).height(20).width('100%')
      Column(){AgentAppShell({state:this.state,controller:this.fixture.controller,keyboardVisible:false,preview:true,
        externalWorkspaceRail:this.externalRail,externalWorkspaceList:this.externalList})}.layoutWeight(1).width('100%')
    }.width('100%').height('100%')
  }
}

@Entry
@Component
struct PangAdaptiveWorkspacePreview {
  @State private state:ShellState=emptyShellState();
  @State private widthVp:number=411;
  @State private receipt:string='';
  private fixture=createWorkspacePreviewFixture();
  private unsubscribe:(()=>void)|undefined;
  private unsubscribeDraft:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.fixture.controller.subscribe(()=>{
      this.state=this.fixture.controller.snapshot();
      this.refreshReceipt();
    });
    this.unsubscribeDraft=this.fixture.subscribePersistedDraft(()=>this.refreshReceipt());
    void this.fixture.controller.initialize();
  }
  private refreshReceipt():void{
    // Only this fixture-only witness observes the actual delayed memory write.
    // Leave the production shell snapshot unaffected by composer keystrokes.
    this.receipt='Fixture draft: '+this.fixture.persistedDraftText()+'; transport: '+String(this.fixture.transportAttempts());
  }
  aboutToDisappear():void{this.unsubscribe?.();this.unsubscribeDraft?.();}
  onBackPress():boolean{return this.fixture.controller.back();}
  private active():PangHubTab{
    if(this.state.screen==='projects')return 'projects';
    if(this.state.screen==='gallery')return 'gallery';
    if(this.state.screen==='tasks')return 'tasks';
    return 'chat';
  }
  private workspacePage():WorkspaceListPage{
    return workspaceListPage(this.state.screen,this.state.localPanel,this.state.linePages.length);
  }
  private settingsCategory():PangSettingsCategoryKey|''{
    return this.state.localPanel?.kind==='settingsCategory'?this.state.localPanel.category:'';
  }
  private settingsCategories():PangSettingsCategory[]{
    const c=this.fixture.controller,ready=this.state.ready&&c.snapshot().ready;
    // Same concrete availability gates as the current AgentAppShell, for this
    // own-app fixture. Do not invent empty/direct pages.
    const rows=availableShellSettingRows({memory:!!c.memory,appearance:!!c.ports.appearance,language:!!c.ports.setLanguage,
      localImport:ready&&!!c.ports.chats.selectedId,localBackup:ready,localDiagnostics:ready,localRoles:ready&&!!c.ports.localRoles,
      harmonyEntries:false,sourceLink:true,linePages:ready});
    return availableSettingsCategories(rows).filter(category=>!category.direct&&workspaceSettingsCategoryAllowed(category.key));
  }
  private selectCategory(key:PangSettingsCategoryKey):void{
    if(this.settingsCategories().some(category=>category.key===key))this.fixture.controller.selectWorkspaceSettingsCategory(key);
  }
  @Builder private list(){
    if(this.workspacePage()==='settings'){
      PangWorkspaceSettingsList({categories:this.settingsCategories(),selected:this.settingsCategory(),interactive:!this.state.busy,onSelect:(key:PangSettingsCategoryKey)=>this.selectCategory(key)})
    }else if(this.workspacePage()==='chat'){
      PangWorkspaceConversationList({items:this.state.conversations,selectedId:this.state.chat.id,interactive:!this.state.busy,
      onNew:()=>{void this.fixture.controller.newConversation();},
      onSearch:()=>{this.fixture.controller.openLocalSearch();},
      onSettings:()=>this.fixture.controller.navigate('settings'),
      onSelect:(id:string)=>{void this.fixture.controller.selectConversation(id);}})
    }
  }
  @Builder private rail(){
    PangHomeTabs({active:this.active(),vertical:true,interactive:!this.state.busy,onSelect:(tab:PangHubTab)=>this.fixture.controller.navigateHub(tab)})
  }
  @Builder private detail(){
    WorkspacePreviewDetail({state:this.state,fixture:this.fixture,
      externalList:workspacePaneSizes(this.widthVp,312,this.workspacePage()!=='none').listVp>0,
      externalRail:workspacePaneSizes(this.widthVp,312,this.workspacePage()!=='none').railVp>0})
  }
  build(){
    Column(){
      Row({space:4}){
        ForEach([411,600,750,840,1100],(size:number)=>{
          Button(String(size)).id('pang-workspace-fixture-width-'+String(size)).height(40).onClick(()=>{this.widthVp=size;})
        },(size:number)=>String(size))
      }.width('100%').justifyContent(FlexAlign.Center)
      Text('Fixture viewport: '+String(this.widthVp)+'vp; '+this.receipt).id('pang-workspace-fixture-receipt').fontSize(12).width('100%').height(24)
      Column(){
        PangAdaptiveWorkspace({showList:this.workspacePage()!=='none',preferredListVp:312,listContent:()=>{this.list();},railContent:()=>{this.rail();},detailContent:()=>{this.detail();}})
      }.width(this.widthVp).layoutWeight(1)
    }.width('100%').height('100%').alignItems(HorizontalAlign.Center).backgroundColor($r('app.color.pang_canvas'))
  }
}
