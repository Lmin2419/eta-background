// SDK Previewer only. The normal app shell and MCP routes with in-memory
// presentation data. No network access and no registration in main_pages.json.
import { seedSavedMcp, previewMcpCatalog } from '../core/pang/tools/savedMcpPreview';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangMcpSavedPreview {
  @State private state:ShellState=emptyShellState();
  private controller=previewController(false,undefined,undefined,undefined,undefined,previewMcpCatalog);
  private release:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.release=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.prepare();
  }
  private async prepare():Promise<void>{
    await seedSavedMcp(this.controller);
    await this.controller.initialize();
  }
  aboutToDisappear():void{this.release?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})
    }.width('100%').height('100%')
  }
}
