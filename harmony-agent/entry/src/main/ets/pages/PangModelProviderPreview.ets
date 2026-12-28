// Dedicated provider UI preview. Excluded from product main_pages.
// Uses real provider editor/navigation with isolated synthetic storage and no network.
import { modelProviderPreviewFixture } from '../core/pang/model/modelProviderPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { ModelProviderListScreen } from '../ui/pang/model/ModelProviderListScreen';
import { ModelProviderDetailScreen } from '../ui/pang/model/ModelProviderDetailScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangModelProviderPreview {
  private fixture=modelProviderPreviewFixture();
  @State private state:ShellState=emptyShellState();
  private unsubscribe:(()=>void)|undefined=undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.fixture.controller.subscribe(()=>{this.state=this.fixture.controller.snapshot();});
    void this.fixture.controller.initialize().then(()=>{
      if(this.fixture.controller.snapshot().ready)this.fixture.controller.navigate('providers');
    });
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.fixture.controller.back();}
  build(){
    Column(){
      if(this.state.linePages.length>0&&this.state.linePages[this.state.linePages.length-1].name==='ModelProviderNew'){
        ModelProviderDetailScreen({state:this.state,controller:this.fixture.controller})
      }else if(this.state.screen==='providers'){
        ModelProviderListScreen({state:this.state,controller:this.fixture.controller,onBack:()=>this.fixture.controller.back()})
      }else if(this.state.screen==='provider'){
        ModelProviderDetailScreen({state:this.state,controller:this.fixture.controller})
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
  }
}
