// DeviceModeScreensTest.safeMode, crashes = 2 @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { registerEtaFonts } from '../platform/EtaFonts';
import { SafeModeScreen } from '../ui/pang/shell/SafeModeScreen';
import { PangLocalDiagnosticsScreen } from '../ui/harmony/PangLocalDiagnosticsScreen';

@Entry
@Component
struct PangSafeModePreview49 {
  @State private diagnostics:boolean=false;
  @State private safe:boolean=true;
  @Provide('pangWorkspaceState') private state:ShellState=emptyShellState();
  private controller=previewController(true);
  private unsubscribe:()=>void=()=>{};
  aboutToAppear():void{registerEtaFonts(this.getUIContext());}
  aboutToDisappear():void{this.unsubscribe();}
  onBackPress():boolean{if(!this.diagnostics)return false;this.diagnostics=false;return true;}
  build(){
    Column(){
      if(this.diagnostics){PangLocalDiagnosticsScreen({safeMode:true,onBack:()=>{this.diagnostics=false;}})}
      else if(this.safe){
        SafeModeScreen({crashes:2,onShowDiagnostics:()=>{this.diagnostics=true;},onContinue:()=>{
          this.unsubscribe=this.controller.subscribe(()=>{this.state=this.controller.shellProperties();});
          this.safe=false;
          void this.controller.initialize();
        }})
      }else{PangShellWorkspace({controller:this.controller,preview:true})}
    }.width('100%').height('100%')
  }
}
