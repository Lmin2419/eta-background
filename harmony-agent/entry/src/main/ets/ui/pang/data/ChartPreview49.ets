// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{ChartPreview,ChartPlot}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChartMark,LocalChart } from '../../../core/eta/presentation/localArtifactCatalog';
import { tickLabel,chartSeries,chartSelection,plotLayout,PlotLayout,GridLine,PlotPoint } from '../../../core/pang/data/chart49';

@Component
export struct ChartPreview49 {
  @Prop @Watch('reset') chart:LocalChart={kind:'bar',points:[],title:''};
  @Prop tag:string='chart';
  @Prop exportLayer:boolean=false;
  @State private selected:number=0;
  @State private table:boolean=false;
  @State private points:ChartMark[]=[];
  @State private chartWidth:number=0;
  @State private lineSize:number=14;
  @State private plot:PlotLayout={baseline:0,step:0,left:0,dots:[],line:'',fill:'',grid:[],radius:0};
  aboutToAppear():void{this.reset();}
  private reset():void{
    this.selected=0;this.table=false;
    this.points=chartSeries(this.chart,this.getUIContext().getHostContext()!.resourceManager.getStringSync($r('app.string.artifact_others').id));
    this.layoutPlot(this.chartWidth);
  }
  private isShare():boolean{return this.chart.kind==='share';}
  private plotHeight():number{return this.isShare()?148:142+this.lineSize*4;}
  private layoutPlot(width:number):void{
    if(!(width>0)||!this.points.length)return;
    const ui=this.getUIContext();
    this.lineSize=Math.max(12,ui.px2vp(ui.fp2px(14)));
    this.chartWidth=width;
    this.plot=plotLayout(this.chart,this.points,width,this.plotHeight(),this.lineSize,ui.vp2px(1));
  }
  private choose(event:ClickEvent):void{
    const index=chartSelection(this.chart,this.points,event.x,event.y,this.chartWidth,this.plotHeight(),this.plot.left);
    if(index>=0)this.selected=index;
  }
  private colorAt(i:number):ResourceColor{return i===this.selected?$r('app.color.pang_accent'):$r('app.color.pang_text_primary');}
  private alphaAt(i:number):number{return i===this.selected?1:.88-.11*i;}
  private barWidth():number{return Math.min(this.plot.step*.6,44);}
  @Builder private tick(t:GridLine){
    Row(){
      Text(t.label).fontSize(12).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
        .textAlign(TextAlign.End).width(Math.max(0,this.plot.left-6)).margin({right:6})
      Divider().color(t.origin?$r('app.color.pang_outline_strong'):$r('app.color.pang_outline')).strokeWidth(1).layoutWeight(1)
    }.height(this.lineSize).width('100%').position({x:0,y:t.y-this.lineSize/2})
  }
  private skip():number{return Math.max(1,Math.ceil(Math.max(34,this.lineSize*1.8)/this.plot.step));}
  private room(p:PlotPoint):number{
    return this.skip()===1?this.plot.step:Math.min(this.plot.step*this.skip(),Math.min(p.x-this.plot.left,this.chartWidth-p.x)*2);
  }
  @Builder private mark(p:PlotPoint,i:number){
    if(this.chart.kind==='bar'){
      Rect().width(this.barWidth()).height(Math.abs(p.y-this.plot.baseline))
        .radius(Math.min(6,this.barWidth()/2,Math.abs(p.y-this.plot.baseline)/2))
        .fill(i===this.selected?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))
        .position({x:p.x-this.barWidth()/2,y:Math.min(p.y,this.plot.baseline)})
    }else if(i===this.selected||this.plot.step>=11){
      Circle().width(i===this.selected?12:8).height(i===this.selected?12:8)
        .fill($r('app.color.pang_accent')).stroke($r('app.color.pang_surface_raised')).strokeWidth(1.5)
        .position({x:p.x-(i===this.selected?6:4),y:p.y-(i===this.selected?6:4)})
    }
    if(i%this.skip()===Math.floor(Math.min(this.skip(),this.points.length)/2)&&this.room(p)>=this.lineSize){
      Text(p.label).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).textAlign(TextAlign.Center)
        .fontSize(12).fontColor($r('app.color.pang_text_secondary')).height(this.lineSize)
        .width(this.room(p)).position({x:p.x-this.room(p)/2,y:this.plotHeight()-this.lineSize})
      if(this.points[i]&&tickLabel(this.points[i].value).length*this.lineSize*.5<=this.room(p)){
        Text(tickLabel(this.points[i].value)).fontSize(12).fontColor($r('app.color.pang_text_primary'))
          .maxLines(1).textAlign(TextAlign.Center).height(this.lineSize).width(this.room(p))
          .position({x:p.x-this.room(p)/2,y:this.points[i].value>=0?p.y-this.lineSize-6:p.y+6})
      }
    }
  }
  @Builder private graph(){
    Stack({alignContent:Alignment.TopStart}){
      if(this.isShare()){
        ForEach(this.plot.dots,(p:PlotPoint,i:number)=>{
          if(p.arc){
            Path().commands(p.arc).width('100%').height('100%').fill(Color.Transparent)
              .stroke(this.colorAt(i)).strokeWidth(this.plot.radius*(i===this.selected?.72:.55)).opacity(this.alphaAt(i))
          }
        },(p:PlotPoint,i:number)=>String(i)+p.arc)
      }else{
        ForEach(this.plot.grid,(t:GridLine)=>{this.tick(t)},(t:GridLine)=>JSON.stringify(t))
        if(this.plot.dots.length>1&&this.chart.kind==='area'){
          Path().commands(this.plot.fill).width('100%').height('100%').fill($r('app.color.pang_accent')).opacity(.16)
        }
        if(this.plot.dots.length>1&&(this.chart.kind==='line'||this.chart.kind==='area')){
          Path().commands(this.plot.line).width('100%').height('100%').fill(Color.Transparent)
            .stroke($r('app.color.pang_accent')).strokeWidth(2)
        }
        ForEach(this.plot.dots,(p:PlotPoint,i:number)=>{this.mark(p,i)},(p:PlotPoint,i:number)=>String(i)+JSON.stringify(p))
      }
    }.width('100%').height(this.plotHeight()).clip(true).id(this.tag+'-plot')
      .onAreaChange((_:Area,a:Area)=>this.layoutPlot(Number(a.width))).onClick((event:ClickEvent)=>this.choose(event))
  }
  private valueHeight():number{
    const ui=this.getUIContext();
    return ui.px2vp(ui.fp2px(18))+4;
  }
  private toggleHeight():number{
    const ui=this.getUIContext();
    return Math.max(44,ui.px2vp(ui.fp2px(20.5))+20);
  }
  @Builder private datum(row:number){
    Row({space:8}){
      if(!this.table&&this.isShare()){
        Circle().width(10).height(10).fill(this.colorAt(row<0?this.selected:row)).opacity(this.alphaAt(row<0?this.selected:row))
      }
      Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.SpaceBetween,alignItems:ItemAlign.Center}){
        Text(row>=0?String(row+1)+'. '+this.points[row].label:this.points[this.selected].label).fontSize(15).fontColor($r('app.color.pang_text_primary'))
          .constraintSize({maxWidth:'100%'}).margin({right:8}).id(this.tag+'-label-'+String(row<0?this.selected:row))
        Scroll(){
          Text(String(this.points[row<0?this.selected:row].value)).fontSize(17).fontColor($r('app.color.pang_text_primary')).maxLines(1)
            .id(this.tag+'-value-'+String(row<0?this.selected:row))
        }.scrollable(ScrollDirection.Horizontal).constraintSize({maxWidth:'100%'})
      }.layoutWeight(1)
    }.width('100%').constraintSize({minHeight:row<0?this.valueHeight()+16:this.table?this.valueHeight()+12:Math.max(44,this.valueHeight()+12)}).padding({top:row<0?8:6,bottom:row<0?8:6})
      .onClick(()=>{if(!this.table&&this.isShare())this.selected=row;})
  }
  build(){
    Column({space:12}){
      if(this.points.length){
        Column({space:this.exportLayer?8:12}){
          if(this.exportLayer&&this.chart.title.trim()){
            Text(this.chart.title).fontSize(17).fontColor($r('app.color.pang_text_primary')).width('100%')
          }
          if(this.chart.kind==='number'){
            Scroll(){
              Text(String(this.points[0].value)).fontSize(44).lineHeight('50fp').fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_text_primary')).maxLines(1)
            }.scrollable(ScrollDirection.Horizontal).width('100%').align(Alignment.TopStart)
            Text(this.points[0].label).fontSize(15).fontColor($r('app.color.pang_text_secondary')).width('100%')
          }else{
            if(!this.table){this.graph()}
            if(this.table||this.isShare()){
              Column(){
                ForEach(this.points,(p:ChartMark,i:number)=>{
                  if(i>0){Divider().strokeWidth(1).color($r('app.color.pang_outline'))}
                  this.datum(i)
                },(p:ChartMark,i:number)=>String(i)+JSON.stringify(p))
              }.width('100%').id(this.tag+'-rows')
            }else{
              Column(){this.datum(-1)}
                .width('100%').backgroundColor($r('app.color.pang_control_fill')).borderRadius(8).padding({left:12,right:12})
            }
          }
        }.width('100%').padding(this.exportLayer?8:0).backgroundColor(this.exportLayer?$r('app.color.pang_canvas'):$r('app.color.eta_transparent')).id(this.tag+'-export')
        if(this.chart.kind!=='number'){
          Button(this.table?$r('app.string.artifact_view_chart'):$r('app.string.artifact_view_table'))
            .fontSize(16).padding({left:16,right:16}).fontWeight(FontWeight.Normal)
            .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
            .constraintSize({minHeight:this.toggleHeight()}).id(this.tag+'-toggle').onClick(()=>{this.table=!this.table;})
        }
      }
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}
