// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{ChartPreview,ChartPlot}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChartMark,LocalChart } from '../../../core/eta/presentation/localArtifactCatalog';
import { chartSeries,chartSelection,plotLayout,PlotLayout,GridLine,PlotPoint } from '../../../core/pang/data/chart49';

@Component
export struct ChartPreview49 {
  @Prop @Watch('reset') chart:LocalChart={kind:'bar',points:[],title:''};
  @Prop tag:string='chart';
  @State private selected:number=0;
  @State private table:boolean=false;
  @State private points:ChartMark[]=[];
  @State private chartWidth:number=0;
  @State private lineSize:number=16;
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
    this.lineSize=Math.max(12,ui.px2vp(ui.fp2px(16)));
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
      Text(t.label).fontSize(13).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
        .textAlign(TextAlign.End).width(Math.max(0,this.plot.left-6)).margin({right:6})
      Divider().color(t.origin?$r('app.color.pang_outline_strong'):$r('app.color.pang_outline')).strokeWidth(1).layoutWeight(1)
    }.height(this.lineSize).width('100%').position({x:0,y:t.y-this.lineSize/2})
  }
  @Builder private mark(p:PlotPoint,i:number){
    if(this.chart.kind==='bar'){
      Rect().width(this.barWidth()).height(Math.abs(p.y-this.plot.baseline))
        .fill($r('app.color.pang_accent')).opacity(i===this.selected?1:.45)
        .position({x:p.x-this.barWidth()/2,y:Math.min(p.y,this.plot.baseline)})
    }else if(i===this.selected||this.plot.step>=11){
      Circle().width(i===this.selected?12:8).height(i===this.selected?12:8)
        .fill($r('app.color.pang_accent')).stroke($r('app.color.pang_surface_raised')).strokeWidth(1.5)
        .position({x:p.x-(i===this.selected?6:4),y:p.y-(i===this.selected?6:4)})
    }
    if(this.plot.step>=32||i===this.selected){
      Text(p.label).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).textAlign(TextAlign.Center)
        .fontSize(13).fontColor(i===this.selected?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))
        .width(Math.max(32,this.plot.step)).position({x:p.x-Math.max(32,this.plot.step)/2,y:this.plotHeight()-2*this.lineSize})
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
  @Builder private datum(row:number){
    Row({space:8}){
      if(!this.table&&this.isShare()){
        Circle().width(10).height(10).fill(this.colorAt(row<0?this.selected:row)).opacity(this.alphaAt(row<0?this.selected:row))
      }
      Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.SpaceBetween,alignItems:ItemAlign.Center}){
        Text(this.table?String(row+1)+'. '+this.points[row].label:this.points[row<0?this.selected:row].label).fontSize(15).fontColor($r('app.color.pang_text_primary'))
          .constraintSize({maxWidth:'100%'}).margin({right:8}).id(this.tag+'-label-'+String(row<0?this.selected:row))
        Scroll(){
          Text(String(this.points[row<0?this.selected:row].value)).fontSize(17).fontColor($r('app.color.pang_text_primary')).maxLines(1)
            .id(this.tag+'-value-'+String(row<0?this.selected:row))
        }.scrollable(ScrollDirection.Horizontal).constraintSize({maxWidth:'100%'})
      }.layoutWeight(1)
    }.width('100%').constraintSize({minHeight:this.table?0:44}).padding({top:6,bottom:6})
      .onClick(()=>{if(!this.table&&this.isShare())this.selected=row;})
  }
  build(){
    Column({space:8}){
      if(this.points.length){
        Column({space:8}){
          if(this.chart.title.trim()){
            Text(this.chart.title).fontSize(17).fontColor($r('app.color.pang_text_primary')).width('100%')
          }
          if(this.chart.kind==='number'){
            Scroll(){
              Text(String(this.points[0].value)).fontSize(34).fontColor($r('app.color.pang_text_primary')).maxLines(1)
            }.scrollable(ScrollDirection.Horizontal).width('100%')
            Text(this.points[0].label).fontSize(15).fontColor($r('app.color.pang_text_secondary')).width('100%')
          }else{
            if(!this.table){this.graph()}
            if(this.table||this.isShare()){
              Column(){
                ForEach(this.points,(p:ChartMark,i:number)=>{
                  if(i>0){Divider().color($r('app.color.pang_outline'))}
                  this.datum(i)
                },(p:ChartMark,i:number)=>String(i)+JSON.stringify(p))
              }.width('100%').id(this.tag+'-rows')
            }else{
              Column(){this.datum(-1)}
                .width('100%').backgroundColor($r('app.color.pang_control_fill')).borderRadius(8).padding({left:12,right:12})
            }
          }
        }.width('100%').padding(8).backgroundColor($r('app.color.pang_canvas')).id(this.tag+'-export')
        if(this.chart.kind!=='number'){
          Button(this.table?$r('app.string.artifact_view_chart'):$r('app.string.artifact_view_table'))
            .constraintSize({minHeight:44}).id(this.tag+'-toggle').onClick(()=>{this.table=!this.table;})
        }
      }
    }.width('100%')
  }
}
