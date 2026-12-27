// Synthetic ordinary settings route fixture; excluded from production main_pages.
import { localCompactionSettingsPreviewController } from '../core/foundation/localCompactionSettingsPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangCompactionSettingsInAppPreview {
 @State private state:ShellState=emptyShellState();
 @State private witness:string='';
 private fixture=localCompactionSettingsPreviewController();
 private unsubscribe:(()=>void)|undefined;
 aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);this.unsubscribe=this.fixture.controller.subscribe(()=>{this.state=this.fixture.controller.snapshot();this.witness=this.fixture.receipt();});void this.fixture.controller.initialize();}
 aboutToDisappear():void{this.unsubscribe?.();}
 onBackPress():boolean{return this.fixture.controller.back();}
 build(){Column(){AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.fixture.controller}).layoutWeight(1);Text(this.witness).id('compaction-pref-receipt').fontSize(12).height(20)}.width('100%').height('100%')}
}
