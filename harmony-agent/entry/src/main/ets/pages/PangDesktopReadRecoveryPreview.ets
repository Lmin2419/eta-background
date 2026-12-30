// SDK Previewer only. The normal app shell and desktop routes with in-memory
// storage failures. No network access and no registration in main_pages.json.
import { desktopReadRecoveryPreview } from '../core/pang/desktop/linkedPreview';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangDesktopReadRecoveryPreview {
  @State private state:ShellState=emptyShellState();
  private controller=desktopReadRecoveryPreview();
  private release:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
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
