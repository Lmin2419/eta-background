// Dedicated Previewer-only own-app workspace: the actual reusable layout
// and AgentAppShell composer with a synthetic local controller. This is not
// production integration or a physical device/fold/rotation test.
import { createWorkspacePreviewFixture, WorkspacePreviewFixture } from '../core/pang/shell/workspacePreviewFixture';
import { workspacePaneSizes } from '../core/pang/shell/workspaceSizing';
import { PangAdaptiveWorkspace } from '../ui/pang/shell/PangAdaptiveWorkspace';
import { PangWorkspaceConversationList } from '../ui/pang/shell/PangWorkspaceConversationList';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { PangHomeTabs, PangHubTab } from '../ui/eta/components/PangHomeTabs';
import { registerEtaFonts } from '../platform/EtaFonts';

@Component
struct WorkspacePreviewDetail {
  @Prop state:ShellState=emptyShellState();
  @Prop externalRail:boolean=false;
  fixture:WorkspacePreviewFixture=createWorkspacePreviewFixture();
  @State private mount:number=0;
  aboutToAppear():void{this.mount=this.fixture.nextDetailMount();}
  build(){
    Column(){
      Text('Detail mount: '+String(this.mount)).id('pang-workspace-detail-mount').fontSize(12).height(20).width('100%')
      Column(){AgentAppShell({state:this.state,controller:this.fixture.controller,keyboardVisible:false,preview:true,
        externalWorkspaceRail:this.externalRail})}.layoutWeight(1).width('100%')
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
  @Builder private list(){
    PangWorkspaceConversationList({items:this.state.conversations,selectedId:this.state.chat.id,interactive:!this.state.busy,
      onNew:()=>{void this.fixture.controller.newConversation();},
      onSearch:()=>{this.fixture.controller.openLocalSearch();},
      onSettings:()=>this.fixture.controller.navigate('settings'),
      onSelect:(id:string)=>{void this.fixture.controller.selectConversation(id);}})
  }
  @Builder private rail(){
    PangHomeTabs({active:this.active(),vertical:true,interactive:!this.state.busy,onSelect:(tab:PangHubTab)=>this.fixture.controller.navigateHub(tab)})
  }
  @Builder private detail(){
    WorkspacePreviewDetail({state:this.state,fixture:this.fixture,
      externalRail:workspacePaneSizes(this.widthVp,312).railVp>0})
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
        PangAdaptiveWorkspace({preferredListVp:312,listContent:()=>{this.list();},railContent:()=>{this.rail();},detailContent:()=>{this.detail();}})
      }.width(this.widthVp).layoutWeight(1)
    }.width('100%').height('100%').alignItems(HorizontalAlign.Center).backgroundColor($r('app.color.pang_canvas'))
  }
}
