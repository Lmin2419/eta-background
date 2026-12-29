// Home with both local stores available. The shared FoundationPreview must also
// exercise installations where no role library is available (scenario 53).
import { previewMemoryRepository } from '../core/foundation/localMemoryPreviewFixture';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangSidebarPreview49 {
  @Provide('pangWorkspaceState') private state:ShellState=emptyShellState();
  private controller=previewController(true,undefined,{localMemory:previewMemoryRepository()});
  private unsubscribe:()=>void=()=>{};
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.shellProperties();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe();}
  build(){Column(){PangShellWorkspace({controller:this.controller,preview:true})}.width('100%').height('100%')}
}
