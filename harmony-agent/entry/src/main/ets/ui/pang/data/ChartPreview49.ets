// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{ChartPreview,ChartPlot}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { homeTextLength,homeSpacing,scaledTextLength } from '../../../core/pang/shell/homeType50';
import { ChartMark,LocalChart } from '../../../core/eta/presentation/localArtifactCatalog';
import { tickLabel,chartSeries,chartSelection,chartToggleText,plotLayout,PlotLayout,GridLine,PlotPoint } from '../../../core/pang/data/chart49';

@Component
export struct ChartPreview49 {
  @Prop @Watch('reset') chart:LocalChart={kind:'bar',points:[],title:''};
  @Prop tag:string='chart';
  @Prop exportLayer:boolean=false;
  // Android ChartPreview inherits the spacing of the surrounding column.
  @Prop spacing:number=12;
  @State private typeScale:number=1;
  @State private selected:number=0;
  @State private table:boolean=false;
  @State private points:ChartMark[]=[];
  @State private chartWidth:number=0;
  @State private lineSize:number=14;
  @State private plot:PlotLayout={baseline:0,step:0,left:0,dots:[],line:'',fill:'',grid:[],radius:0};
  aboutToAppear():void{this.reset();}
  private reset():void{
    this.selected=0;this.table=false;
    this.updateScale();
    this.points=chartSeries(this.chart,this.getUIContext().getHostContext()!.resourceManager.getStringSync($r('app.string.artifact_others').id));
    this.layoutPlot(this.chartWidth);
  }
  private updateScale():void{
    const ui=this.getUIContext();
    const scale=ui.px2vp(ui.fp2px(1));
    if(scale>0&&Number.isFinite(scale)&&scale!==this.typeScale){
      this.typeScale=scale;this.lineSize=Math.max(12,ui.px2vp(ui.fp2px(14)));
    }
  }
  private textSize(size:number):string{return homeTextLength(size,size,this.typeScale);}
  private measure(text:string,size:number,weight:number=400):number{
    try{
      const ui=this.getUIContext();
      const width=ui.px2vp(ui.getMeasureUtils().measureText({textContent:text,fontSize:this.textSize(size),fontWeight:weight}));
      if(width>0&&Number.isFinite(width))return width;
    }catch(_){}
    return text.length*size*this.typeScale*.58;
  }
  private isShare():boolean{return this.chart.kind==='share';}
  private plotHeight():number{return this.isShare()?148:142+this.lineSize*4;}
  private layoutPlot(width:number):void{
    if(!(width>0)||!this.points.length)return;
    const ui=this.getUIContext();
    this.updateScale();
    this.chartWidth=width;
    this.plot=plotLayout(this.chart,this.points,width,this.plotHeight(),this.lineSize,ui.vp2px(1),(text:string):number=>Math.ceil(this.measure(text,12)));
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
      Text(this.measure(t.label,12)*.84<=this.plot.left-6?t.label:'').fontSize(12).minFontSize(10).maxFontSize(12).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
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
        .width(this.room(p)).position({x:p.x-this.room(p)/2,y:this.plotHeight()-this.lineSize*.8})
      if(this.points[i]&&this.measure(tickLabel(this.points[i].value),12)<=this.room(p)){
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
    }.width('100%').height(this.plotHeight()).id(this.tag+'-plot')
      .onAreaChange((_:Area,a:Area)=>this.layoutPlot(Number(a.width))).onClick((event:ClickEvent)=>this.choose(event))
  }
  private valueHeight():number{
    const ui=this.getUIContext();
    return ui.px2vp(ui.fp2px(18))+4;
  }
  private datumHeight(row:number):number{
    if(row<0)return this.valueHeight()+16;
    const ui=this.getUIContext();
    // Rounding a fractional row down on every line accumulates on narrow panels.
    const height=ui.px2vp(Math.ceil(ui.vp2px(this.valueHeight()+12)));
    return this.table?height:Math.max(44,height);
  }
  private toggleHeight():number{
    const ui=this.getUIContext();
    return Math.max(44,ui.px2vp(ui.fp2px(20.5))+20);
  }
  private label(row:number):string{
    return row<0?this.points[this.selected].label:String(row+1)+'. '+this.points[row].label;
  }
  private value(row:number):string{return String(this.points[row<0?this.selected:row].value);}
  private inline(row:number):boolean{
    if(!this.chartWidth)return true;
    const space=this.chartWidth-(row<0?24:!this.table&&this.isShare()?18:0);
    const label=Math.min(this.measure(this.label(row).slice(0,4),15),72*this.typeScale);
    return this.measure(this.value(row),17,600)+8+label<=space;
  }
  @Builder private datumValue(row:number){
    Text(this.value(row)).fontSize(scaledTextLength(17,17,this.typeScale,28.3)).fontWeight(600).fontColor($r('app.color.pang_text_primary')).maxLines(1)
      .lineHeight(homeTextLength(22,17,this.typeScale)).id(this.tag+'-value-'+String(row<0?this.selected:row))
  }
  @Builder private datum(row:number){
    Row({space:8}){
      if(!this.table&&this.isShare()){
        Circle().width(10).height(10).fill(this.colorAt(row<0?this.selected:row)).opacity(this.alphaAt(row<0?this.selected:row))
      }
      if(this.inline(row)){
        Row({space:8}){
          Text(this.label(row)).fontSize(this.textSize(15)).lineHeight(homeTextLength(21,15,this.typeScale))
            .fontColor($r('app.color.pang_text_primary')).layoutWeight(1).id(this.tag+'-label-'+String(row<0?this.selected:row))
          this.datumValue(row)
        }.layoutWeight(1).translate({y:this.table?.75*(1-homeSpacing(this.typeScale)):0})
      }else{
        Column({space:4}){
          Text(this.label(row)).fontSize(this.textSize(15)).lineHeight(homeTextLength(21,15,this.typeScale))
            .fontColor($r('app.color.pang_text_primary')).width('100%').id(this.tag+'-label-'+String(row<0?this.selected:row))
          Scroll(){this.datumValue(row)}
            .scrollable(ScrollDirection.Horizontal).width('100%').align(Alignment.Start).scrollBar(BarState.Off)
        }.alignItems(HorizontalAlign.Start).layoutWeight(1)
      }
    }.width('100%').constraintSize({minHeight:this.datumHeight(row)}).padding({top:row<0?8:6,bottom:row<0?8:6})
      .onClick(()=>{if(!this.table&&this.isShare())this.selected=row;})
  }
  build(){
    Column({space:this.spacing}){
      if(this.points.length){
        Column({space:this.exportLayer?8:this.spacing}){
          if(this.exportLayer&&this.chart.title.trim()){
            Text(this.chart.title).fontSize(this.textSize(17)).fontColor($r('app.color.pang_text_primary')).width('100%')
          }
          if(this.chart.kind==='number'){
            Scroll(){
              Text(String(this.points[0].value)).fontSize(scaledTextLength(43,43,this.typeScale,48)).lineHeight((54+6*homeSpacing(this.typeScale))+'vp').letterSpacing('-1vp').fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_text_primary')).maxLines(1)
            }.scrollable(ScrollDirection.Horizontal).width('100%').align(Alignment.TopStart).offset({x:-0.5,y:-1})
            Text(this.points[0].label).fontSize(this.textSize(15)).lineHeight(homeTextLength(20,15,this.typeScale))
              .fontColor($r('app.color.pang_text_secondary')).width('100%').offset({y:homeSpacing(this.typeScale)})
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
                .width('100%').backgroundColor($r('app.color.pang_control_fill')).borderRadius(10).padding({left:12,right:12})
            }
          }
        }.width('100%').padding(this.exportLayer?8:0).backgroundColor(this.exportLayer?$r('app.color.pang_canvas'):$r('app.color.eta_transparent')).id(this.tag+'-export')
        if(this.chart.kind!=='number'){
          Button(this.table?$r('app.string.artifact_view_chart'):$r('app.string.artifact_view_table'))
            .fontSize(chartToggleText(this.chartWidth,this.typeScale)).padding({left:16,right:16,top:this.chartWidth<320?2:2+homeSpacing(this.typeScale)}).borderRadius(this.toggleHeight()/2).fontWeight(FontWeight.Normal)
            .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
            .constraintSize({minHeight:this.toggleHeight()}).id(this.tag+'-toggle').onClick(()=>{this.table=!this.table;})
        }
      }
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}
