// Local-only synthetic memory route evidence; excluded from production main_pages.
import { localMemoryPreviewController } from '../core/foundation/localMemoryPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangMemoryInAppPreview {
  @State private state:ShellState=emptyShellState();
  private controller=localMemoryPreviewController('synthetic memory fixture');
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){Column(){AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})}.width('100%').height('100%')}
}
