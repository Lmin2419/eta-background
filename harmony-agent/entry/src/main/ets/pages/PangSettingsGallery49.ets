// SettingsCategoryScreensTest.homeUnfolded @ bc970716. Preview-only.
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangSettingsGallery49 {
  @Provide('pangWorkspaceState') private state:ShellState=emptyShellState();
  private controller=previewController(false,'zh-Hans',{settingsGallery:true});
  private unsubscribe:()=>void=()=>{};
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.shellProperties();});
    void this.prepare();
  }
  // MainHubScreensTest.barEditor uses the same project as the project hub test.
  private async prepare():Promise<void>{
    await this.controller.initialize();
    const repo=this.controller.ports.chats;
    const project=await repo.createLocalProject('工作');
    const chat=await repo.create();
    const turn=await repo.begin(chat,'季度复盘提纲','local synthetic','','chat');
    await repo.finish(chat,turn.turnId,'completed','synthetic fixture response');
    await repo.moveLocalConversation(chat,project);
    await repo.create('preview');
    this.controller.changed();
  }
  aboutToDisappear():void{this.unsubscribe();}
  build(){Column(){PangShellWorkspace({controller:this.controller,preview:true,gallerySettings:true})}.width('100%').height('100%')}
}
