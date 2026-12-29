// Only inject a pending local incident. Navigation and the expiry timer are the production ones.
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangStartupNoticePreview {
  @State private started:boolean=false;
  @State private state:ShellState=emptyShellState();
  private controller=previewController();
  private unsubscribe?:()=>void;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.controller.ports.claimStartupCrash=()=>true;
    this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.shellProperties();});
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.controller.back();}
  build(){
    Column(){
      if(this.started){
        AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})
      }else{
        Button($r('app.string.action_open')).id('start-notice-fixture').onClick(()=>{
          this.started=true;void this.controller.initialize();
        })
      }
    }.width('100%').height('100%')
  }
}
