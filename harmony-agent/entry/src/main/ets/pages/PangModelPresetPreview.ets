// Dedicated local preset management Previewer fixture. Not in production main_pages.
// Actual local preset repository over one bounded in-memory document; no native storage or model request claimed.
import { modelPickerPreviewFixture } from '../core/pang/model/modelPickerPreviewFixture';
import { ModelPresetRepository } from '../core/pang/model/modelPresets';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { ModelPresetsScreen } from '../ui/pang/model/ModelPresetsScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../core/eta/tokens';
@Entry
@Component
struct PangModelPresetPreview {
  private fixture=modelPickerPreviewFixture();
  private document:string='';
  private sequence:number=0;
  private repository=new ModelPresetRepository({
    read:async()=>this.document,write:async(value:string)=>{this.document=value;}
  },()=> 'preset41-'+String(++this.sequence));
  @State private state:ShellState=emptyShellState();
  @State private management:boolean=true;
  private unsubscribe:(()=>void)|undefined=undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.fixture.controller.subscribe(()=>{this.state=this.fixture.controller.snapshot();});
    void this.fixture.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  build(){
    Column({space:S.Dp12}){
      if(this.management&&this.state.ready){
        ModelPresetsScreen({state:this.state,controller:this.fixture.controller,repository:this.repository,onBack:()=>{this.management=false;}})
      }else if(this.state.ready){
        Text(this.state.picker.selectedModel?.displayName||'').id('preset41-fixture-selected').fontSize(F.Body1)
        Text(this.state.chat.profileId).id('preset41-fixture-profile').fontSize(F.Footnote1)
        Text(this.state.chat.model).id('preset41-fixture-model').fontSize(F.Footnote1)
        Text(String(this.fixture.controller.reasoningChoices(this.state.chat.id).override)).id('preset41-fixture-override').fontSize(F.Footnote1)
        Text(String(this.fixture.requestCount())).id('preset41-fixture-requests').fontSize(F.Footnote1)
        Button($r('app.string.model_presets_title')).id('preset41-fixture-open')
          .onClick(()=>{this.management=true;})
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
  }
}
