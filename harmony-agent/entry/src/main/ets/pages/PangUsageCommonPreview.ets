// Dedicated synthetic retained usage Previewer; not production main_pages.
// Both actual repositories are preloaded local memory documents, no model/network/credentials.
import { PangUsageScreen } from '../ui/harmony/PangUsageScreen';
import { usagePreviewFixture,USAGE_FIXTURE_DATE } from '../core/pang/model/usagePreviewFixture';
import { registerEtaFonts } from '../platform/EtaFonts';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../core/eta/tokens';
@Entry
@Component
struct PangUsageCommonPreview {
  private recorded=usagePreviewFixture('recorded');
  private empty=usagePreviewFixture('empty');
  @State private ready:boolean=false;
  @State private view:string='host';
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    void Promise.all([this.recorded.load(),this.empty.load()]).then(()=>{this.ready=true;});
  }
  build(){
    Column({space:S.Dp12}){
      if(this.ready&&this.view==='recorded'){
        PangUsageScreen({readSnapshot:()=>this.recorded.readSnapshot(),now:()=>USAGE_FIXTURE_DATE,onBack:()=>{this.view='host';}})
      }else if(this.ready&&this.view==='empty'){
        PangUsageScreen({readSnapshot:()=>this.empty.readSnapshot(),now:()=>USAGE_FIXTURE_DATE,onBack:()=>{this.view='host';}})
      }else if(this.ready){
        Text('2026-12-25 (synthetic)').fontSize(F.Body1).id('usage41-fixture-calendar')
        Text(String(this.recorded.readCount())).id('usage41-fixture-recorded-reads')
        Text(String(this.empty.readCount())).id('usage41-fixture-empty-reads')
        Text(String(this.recorded.unchanged()&&this.empty.unchanged())).id('usage41-fixture-unchanged')
        Text(String(this.recorded.writeCount()+this.empty.writeCount())).id('usage41-fixture-writes')
        Button('合成记录').id('usage41-open-recorded').onClick(()=>{this.view='recorded';})
        Button('合成空白').id('usage41-open-empty').onClick(()=>{this.view='empty';})
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
  }
}
