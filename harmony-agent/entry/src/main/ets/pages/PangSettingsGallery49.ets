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
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe();}
  build(){Column(){PangShellWorkspace({controller:this.controller,preview:true,gallerySettings:true})}.width('100%').height('100%')}
}
