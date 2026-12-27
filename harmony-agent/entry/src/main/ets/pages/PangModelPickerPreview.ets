// Dedicated model-line preview adapter, excluded from product main_pages and runtime.
// Real current-conversation select/reasoning operations, isolated synthetic profile, network forbidden.
import { modelPickerPreviewFixture } from '../core/pang/model/modelPickerPreviewFixture';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { AgentModelPicker } from '../ui/pang/model/AgentModelPicker';
import { ModelProviderListScreen } from '../ui/pang/model/ModelProviderListScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../core/eta/tokens';
@Entry
@Component
struct PangModelPickerPreview {
  private fixture=modelPickerPreviewFixture();
  @State private state:ShellState=emptyShellState();
  @State private sheetVisible:boolean=false;
  @State private sheetHeight:string='45%';
  private viewportWidth:number=0;
  private unsubscribe:(()=>void)|undefined=undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    this.unsubscribe=this.fixture.controller.subscribe(()=>{
      this.state=this.fixture.controller.snapshot();
      if(this.state.sheet==='models'){
        // Test wrapper displays only these two real fixture choices. Short window uses
        // adequate scrollable height; no text is hidden or cropped for comparison.
        this.sheetHeight=this.viewportWidth>0&&this.viewportWidth<300?'58%':'45%';
        this.sheetVisible=true;
      }else this.sheetVisible=false;
    });
    void this.fixture.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  @Builder private content(){
    AgentModelPicker({state:this.state,controller:this.fixture.controller})
  }
  build(){
    Column({space:S.Dp12}){
      if(this.state.screen==='providers'){
        ModelProviderListScreen({state:this.state,controller:this.fixture.controller,onBack:()=>{this.fixture.controller.back();}})
      }else{
        Text(this.state.picker.selectedModel?.displayName||'').id('model41-fixture-selected').fontSize(F.Body1)
        Text(this.state.chat.id).id('model41-fixture-chat').fontSize(F.Footnote1)
        Text(String(this.fixture.requestCount())).id('model41-fixture-requests').fontSize(F.Footnote1)
        Button($r('app.string.model_picker_title')).id('model41-fixture-open').enabled(this.state.ready&&!this.state.busy)
          .onClick(()=>this.fixture.controller.chooseModel())
          .bindSheet($$this.sheetVisible,this.content,{height:this.sheetHeight,showClose:true,
            title:{title:$r('app.string.model_picker_title')},backgroundColor:$r('app.color.pang_surface'),
            onDisappear:()=>{if(this.state.sheet==='models')this.fixture.controller.back();}})
      }
    }.width('100%').height('100%').padding(S.Dp16).backgroundColor($r('app.color.pang_surface'))
      .onAreaChange((_old,area)=>{this.viewportWidth=Number(area.width);})
  }
}
