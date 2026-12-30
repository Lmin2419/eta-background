// SDK Previewer only. The normal app shell and desktop routes with in-memory
// workspace data from DesktopGroupTouch38Test.kt. No network access and no registration in main_pages.json.
import { desktopWorkspacePreview } from '../core/pang/desktop/linkedPreview';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangDesktopWorkspacePreview {
  @State private state:ShellState=emptyShellState();
  private controller=desktopWorkspacePreview();
  private release:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    // The reference display uses 320dpi. Previewer starts after the window
    // density adjustment, so expose the same ratio as the app window host.
    const layoutPixels=this.getUIContext().vp2px(100);
    AppStorage.setOrCreate('pangWindowUnitRatio51',layoutPixels>0?200/layoutPixels:1);
    AppStorage.setOrCreate('darkTheme',false);
    this.release=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.release?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})
    }.width('100%').height('100%')
  }
}
