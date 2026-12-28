// Dedicated test-only local catalog Previewer. Absent from production main_pages.
// Reads existing fixed rawfile only. No network adapter or keys are instantiated.
import { previewCatalog } from '../core/pang/model/previewCatalogAsset';
import { util } from '@kit.ArkTS';
import { modelCatalogPreviewFixture } from '../core/pang/model/modelCatalogPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { CommunityCatalogScreen,CommunityCatalogProviderScreen } from '../ui/eta/pages/providers/CommunityCatalogScreens';
import { ModelProviderDetailScreen } from '../ui/pang/model/ModelProviderDetailScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../core/eta/tokens';
@Entry
@Component
struct PangModelCatalogPreview {
  private fixture=modelCatalogPreviewFixture(async()=>{
    if(previewCatalog)return previewCatalog;
    const context=this.getUIContext().getHostContext();
    if(!context)throw Error('Bundled catalog unavailable');
    return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(await context.resourceManager.getRawFileContent('catalog/models-dev-api.json'));
  });
  @State private state:ShellState=emptyShellState();
  @State private ready:boolean=false;
  private unsubscribe:(()=>void)|undefined=undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.fixture.controller.subscribe(()=>{this.state=this.fixture.controller.shellProperties();});
    void this.fixture.initializeLocal().then(()=>{this.ready=true;});
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  build(){
    Column({space:S.Dp12}){
      if(this.ready&&this.state.screen==='community'){
        CommunityCatalogScreen({state:this.state,controller:this.fixture.controller})
      }else if(this.ready&&this.state.screen==='communityProvider'){
        CommunityCatalogProviderScreen({state:this.state,controller:this.fixture.controller})
      }else if(this.ready&&this.state.screen==='provider'){
        ModelProviderDetailScreen({state:this.state,controller:this.fixture.controller})
      }else if(this.ready){
        Text(String(this.fixture.fetchAttempts())).id('catalog41-fetch-attempts').fontSize(F.Body1)
        Text(String(this.fixture.requestAttempts())).id('catalog41-request-attempts').fontSize(F.Body1)
        Text(String(this.fixture.secretAttempts())).id('catalog41-secret-attempts').fontSize(F.Body1)
        Text(String(this.fixture.importedDisabledEmptyKey())).id('catalog41-disabled-empty-key').fontSize(F.Body1)
        Text(this.fixture.importedModels()).id('catalog41-imported-models').fontSize(F.Body1)
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
  }
}
