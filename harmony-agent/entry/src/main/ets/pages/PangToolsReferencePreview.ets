// SDK only. Same offline inputs as Android SettingsPages36Test.
import { settingsReferenceController } from '../core/pang/tools/settingsReference';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangToolsReferencePreview {
  @State private state:ShellState=emptyShellState();
  private controller=settingsReferenceController();
  private release:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.release=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.prepare();
  }
  private async prepare():Promise<void>{
    await this.controller.ports.subagents?.load();
    await this.controller.ports.userSkills?.load();
    await this.controller.ports.activeSkills?.load();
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
