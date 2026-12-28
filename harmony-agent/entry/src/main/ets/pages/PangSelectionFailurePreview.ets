// The SDK defaults to successful mocks for both APIs. Exercise a rejected
// write or a failed chooser without changing the production home or shell.
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangSelectionFailurePreview {
  @State private state:ShellState=emptyShellState();
  private failedOnce:boolean=false;
  private controller=previewController(false,undefined,{beforeChatWrite:(document:string):void=>{
    if(!this.failedOnce&&document.includes('"deletedAssistant":true')){
      this.failedOnce=true;
      throw Error('preview storage unavailable');
    }
  }});
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.controller.ports.copySelectionText=async(_text:string):Promise<void>=>{throw Error('clipboard unavailable');};
    this.controller.ports.shareSelectionText=async(_text:string):Promise<void>=>{throw Error('chooser unavailable');};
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
