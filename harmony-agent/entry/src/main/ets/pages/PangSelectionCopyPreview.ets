// Clipboard and share receivers are in memory. Read exact text through
// ArkUI. This entry is excluded from production main_pages.
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangSelectionCopyPreview {
  @State private state:ShellState=emptyShellState();
  @State private copied:string='';
  @State private shared:string='';
  private controller=previewController();
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.controller.ports.copySelectionText=async(text:string):Promise<void>=>{this.copied=text;};
    this.controller.ports.shareSelectionText=async(text:string):Promise<void>=>{this.shared=text;};
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller}).layoutWeight(1)
      if(this.shared.length>0){
        Text(this.shared).id('pang-test-share').maxLines(3).width('100%')
      }
      if(this.copied.length>0){
        Text(this.copied).id('pang-test-clipboard').maxLines(3).width('100%')
      }
    }.width('100%').height('100%')
  }
}
