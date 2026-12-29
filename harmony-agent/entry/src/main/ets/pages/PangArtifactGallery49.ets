// Samples from ui/artifact/WebBar38Test.kt and ChartPlot screenshots @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ExportActions49 } from '../ui/pang/data/ExportActions49';
import { ChartPreview49 } from '../ui/pang/data/ChartPreview49';
import { registerEtaFonts } from '../platform/EtaFonts';
import { ChartMark,ChartKind,LocalChart } from '../core/eta/presentation/localArtifactCatalog';
import { ReplyArtifact } from '../core/pang/data/artifactHistory49';

@Entry
@Component
struct PangArtifactGallery49 {
  @State private page:number=0;
  private kinds:ChartKind[]=['bar','line','area','share','number'];
  private card:ReplyArtifact={kind:'html',body:'<html><title>周末旅行计划</title></html>',title:'周末旅行计划',complete:true};
  private reject:boolean=true;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
  }
  private sample():LocalChart{
    const points:ChartMark[]=[{label:'周一',value:12},{label:'周二',value:7},{label:'周三',value:15},{label:'周四',value:6}];
    return {title:'本周',kind:this.kinds[this.page-1],points:this.page===5?points.slice(0,1):points};
  }
  build(){
    Column(){
      if(this.page===0){
        Column(){
          ExportActions49({card:this.card,version:2,webBar:true,close:()=>{this.page=1;},write:async()=>{
            if(this.reject){this.reject=false;throw Error('synthetic save failure');}
            return true;
          }})
        }.width('100%').constraintSize({maxWidth:380})
      }else{
        ChartPreview49({chart:this.sample(),tag:'example-chart'})
        Blank().layoutWeight(1).id('next-chart').onClick(()=>{this.page=this.page%5+1;}).width('100%')
      }
    }.width('100%').height('100%').alignItems(HorizontalAlign.Start).padding(this.page?16:0)
      .backgroundColor($r('app.color.pang_canvas'))
  }
}
