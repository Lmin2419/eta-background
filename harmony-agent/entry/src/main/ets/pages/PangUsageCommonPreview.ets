// Dedicated synthetic retained usage Previewer; not production main_pages.
// Both actual repositories are preloaded local memory documents, no model/network/credentials.
import { UsageScreen } from '../ui/pang/model/UsageScreen';
import { usagePreviewFixture,USAGE_FIXTURE_DATE } from '../core/pang/model/usagePreviewFixture';
import { registerEtaFonts } from '../platform/EtaFonts';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../core/eta/tokens';
@Entry
@Component
struct PangUsageCommonPreview {
  private recorded=usagePreviewFixture('recorded');
  private empty=usagePreviewFixture('empty');
  private large=usagePreviewFixture('large');
  @State private ready:boolean=false;
  @State private view:string='host';
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    void Promise.all([this.recorded.load(),this.empty.load(),this.large.load()]).then(()=>{this.ready=true;});
  }
  build(){
    Column({space:S.Dp12}){
      if(this.ready&&this.view==='recorded'){
        UsageScreen({readSnapshot:()=>this.recorded.readSnapshot(),now:()=>USAGE_FIXTURE_DATE,onBack:()=>{this.view='host';}})
      }else if(this.ready&&this.view==='empty'){
        UsageScreen({readSnapshot:()=>this.empty.readSnapshot(),now:()=>USAGE_FIXTURE_DATE,onBack:()=>{this.view='host';}})
      }else if(this.ready&&(this.view==='largeZh'||this.view==='largeEn')){
        UsageScreen({readSnapshot:()=>this.large.readSnapshot(),now:()=>USAGE_FIXTURE_DATE,
          language:()=>this.view==='largeZh'?'zh-Hans':'en-US',onBack:()=>{this.view='host';}})
      }else if(this.ready){
        Text('2026-12-25 (synthetic)').fontSize(F.Body1).id('usage41-fixture-calendar')
        Text(String(this.recorded.readCount())).id('usage41-fixture-recorded-reads')
        Text(String(this.empty.readCount())).id('usage41-fixture-empty-reads')
        Text(String(this.recorded.unchanged()&&this.empty.unchanged())).id('usage41-fixture-unchanged')
        Text(String(this.recorded.writeCount()+this.empty.writeCount())).id('usage41-fixture-writes')
        Button('合成记录').id('usage41-open-recorded').onClick(()=>{this.view='recorded';})
        Button('合成空白').id('usage41-open-empty').onClick(()=>{this.view='empty';})
        Text(String(this.large.readCount())).id('usage43-fixture-large-reads')
        Text(String(this.large.unchanged())).id('usage43-fixture-large-unchanged')
        Text(String(this.large.writeCount())).id('usage43-fixture-large-writes')
        Button('Test-only large usage: 中文').id('usage43-open-large-zh').onClick(()=>{this.view='largeZh';})
        Button('Test-only large usage: English').id('usage43-open-large-en').onClick(()=>{this.view='largeEn';})
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
  }
}
