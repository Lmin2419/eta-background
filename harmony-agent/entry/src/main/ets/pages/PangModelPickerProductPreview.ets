// Test-only host of the real app shell and actual composer. All fixture transports reject.
import { modelPickerPreviewFixture } from '../core/pang/model/modelPickerPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';
import { EtaComponentSizes as S } from '../core/eta/tokens';

@Entry
@Component
struct PangModelPickerProductPreview {
  private fixture=modelPickerPreviewFixture(true);
  @State private state:ShellState=emptyShellState();
  @State private denyNextRead:boolean=false;
  private unsubscribe:(()=>void)|undefined=undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.fixture.controller.subscribe(()=>{this.state=this.fixture.controller.snapshot();if(this.state.sheet==='models')this.denyNextRead=false;});
    void this.fixture.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.fixture.controller.back();}
  build(){
    Column(){
      Text(String(this.fixture.requestCount())).id('model44-product-requests').fontSize(S.Dp12)
      Text(this.denyNextRead?'Preset read rejection armed':this.state.picker.selectedModel?.displayName||'')
        .id('model44-product-selected').fontSize(S.Dp12)
        .onClick(()=>{this.fixture.rejectNextPresetRead();this.denyNextRead=true;})
      AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.fixture.controller}).layoutWeight(1)
    }.width('100%').height('100%')
  }
}
