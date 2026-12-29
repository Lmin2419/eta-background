// Preview-only fixtures for Android's ModelProviders, ModelProviderDetail and ModelPresets.
// No live transport: store a fresh set of built-ins in the isolated provider repository.
import { modelProviderPreviewFixture } from '../core/pang/model/modelProviderPreviewFixture';
import { ModelPresetRepository } from '../core/pang/model/modelPresets';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { ModelProviderListScreen } from '../ui/pang/model/ModelProviderListScreen';
import { ModelProviderDetailScreen } from '../ui/pang/model/ModelProviderDetailScreen';
import { ModelPresetsScreen } from '../ui/pang/model/ModelPresetsScreen';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangModelGallery49 {
  private fixture=modelProviderPreviewFixture(true);
  private document:string='{"version":1,"presets":[{"id":"day","name":"日常","profileId":"example","modelId":"small","effort":"off"},{"id":"deep","name":"深度","profileId":"example","modelId":"large","effort":"high"}]}';
  private sequence:number=0;
  private repository=new ModelPresetRepository({
    read:async()=>this.document,write:async(value:string)=>{this.document=value;}
  },()=> 'gallery49-'+String(++this.sequence));
  @State private state:ShellState=emptyShellState();
  @State private page:string='';
  @State private dark:boolean=false;
  private unsubscribe:()=>void=()=>{};
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.fixture.controller.subscribe(()=>{this.state=this.fixture.controller.shellProperties();});
    void this.fixture.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe();}
  onBackPress():boolean{return this.fixture.controller.back();}
  private show(page:string):void{
    AppStorage.setOrCreate('darkTheme',this.dark);
    this.page=page;
    if(page==='providers')this.fixture.controller.navigate('providers');
  }
  build(){
    Column(){
      if(this.page==='presets'){
        ModelPresetsScreen({state:this.state,controller:this.fixture.controller,repository:this.repository,onBack:()=>{this.page='';}})
      }else if(this.state.linePages.length>0&&this.state.linePages[this.state.linePages.length-1].name==='ModelProviderNew'){
        ModelProviderDetailScreen({state:this.state,controller:this.fixture.controller})
      }else if(this.state.screen==='providers'){
        ModelProviderListScreen({state:this.state,controller:this.fixture.controller,onBack:()=>this.fixture.controller.back()})
      }else if(this.state.screen==='provider'){
        ModelProviderDetailScreen({state:this.state,controller:this.fixture.controller})
      }else{
        Button(this.dark?'Light':'Dark').id('model-gallery-theme').onClick(()=>{this.dark=!this.dark;})
        Button('Providers').id('model-gallery-providers').enabled(this.state.ready).onClick(()=>this.show('providers'))
        Button('Presets').id('model-gallery-presets').enabled(this.state.ready).onClick(()=>this.show('presets'))
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
  }
}
