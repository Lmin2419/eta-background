// Uses the same home, controller and load action as the application. Only
// the first read fails. This wrapper is excluded from production main_pages.
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangChatRecoveryPreview {
  @State private state:ShellState=emptyShellState();
  private attempts:number=0;
  private controller=previewController(false,undefined,{beforeLoad:()=>{
    if(++this.attempts===1)throw Error('Initial load interrupted.');
  }});
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})
    }.width('100%').height('100%')
  }
}
