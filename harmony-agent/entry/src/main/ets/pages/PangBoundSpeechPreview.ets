// Drive the actual app shell with the bundled Android BoundSpeechScreenTest fixture.
import { seedSpeechExample } from '../core/speech/boundPreview';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangBoundSpeechPreview {
  @State private state:ShellState=emptyShellState();
  private controller=previewController(false,'zh-Hans');
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    void this.seed();
  }
  private async seed():Promise<void>{
    await seedSpeechExample(this.controller);
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    this.state=this.controller.snapshot();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})
    }.width('100%').height('100%')
  }
}
