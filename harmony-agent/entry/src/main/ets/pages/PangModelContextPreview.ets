// Dedicated local existing provider/model editor Previewer. Not in production main_pages.
import { modelContextPreviewFixture } from '../core/pang/model/modelContextPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { ModelProviderDetailScreen } from '../ui/pang/model/ModelProviderDetailScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../core/eta/tokens';
@Entry
@Component
struct PangModelContextPreview {
  private fixture=modelContextPreviewFixture();
  @State private state:ShellState=emptyShellState();
  @State private ready:boolean=false;
  private unsubscribe:(()=>void)|undefined=undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.fixture.controller.subscribe(()=>{this.state=this.fixture.controller.snapshot();});
    void this.fixture.initializeLocal().then(()=>{this.ready=true;});
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  build(){
    Column({space:S.Dp12}){
      if(this.ready&&this.state.screen==='provider'){
        ModelProviderDetailScreen({state:this.state,controller:this.fixture.controller})
      }else if(this.ready){
        Text(String(this.fixture.persistedContext())).id('context41-persisted').fontSize(F.Body1)
        Text(String(this.fixture.disabledEmptyKey())).id('context41-disabled-empty-key').fontSize(F.Body1)
        Text(String(this.fixture.metadataUnchanged())).id('context41-metadata-unchanged').fontSize(F.Body1)
        Text(String(this.fixture.secretAttempts())).id('context41-secret-attempts').fontSize(F.Body1)
        Text(String(this.fixture.transportAttempts())).id('context41-transport-attempts').fontSize(F.Body1)
        Text(String(this.fixture.requestAttempts())).id('context41-request-attempts').fontSize(F.Body1)
        Button('模型参数').id('context41-open-local').onClick(()=>{void this.fixture.openLocal();})
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
  }
}
