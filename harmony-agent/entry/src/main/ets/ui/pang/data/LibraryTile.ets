// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/library/LibraryScreen.kt
// and data/library/LibraryPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ColorMetrics } from '@kit.ArkUI';
import { galleryType } from '../../../core/pang/data/galleryType';
import { LocalPreview,LocalChart,ChartMark } from '../../../core/eta/presentation/localArtifactCatalog';
import { PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct LibraryTile {
  @Prop galleryScale:number=1;
  @Prop kind:string='';
  @Prop photo:string='';
  @Prop filePresent:boolean=false;
  @StorageProp('darkTheme') @Watch('draw') private dark:boolean=false;
  load:()=>LocalPreview|null=()=>null;
  @State private marks:ChartMark[]=[];
  @State private focus:number=0;
  @State private chartKind:string='';
  @State private rows:string[][]=[];
  private context:CanvasRenderingContext2D=new CanvasRenderingContext2D(new RenderingContextSettings(true));
  aboutToAppear():void{
    const sample=this.load();
    if(sample?.kind==='chart')this.plot(sample.chart);
    if(sample?.kind==='table')this.rows=sample.rows;
  }
  private plot(chart:LocalChart):void{
    this.chartKind=chart.kind;
    const points=chart.points;
    if(points.length<=6||chart.kind==='line'||chart.kind==='area')this.marks=points;
    else{
      const other=this.getUIContext().getHostContext()?.resourceManager.getStringSync($r('app.string.artifact_others').id)||'';
      this.marks=points.slice(0,5).concat([{label:other,value:points.slice(5).reduce((s:number,p:ChartMark)=>s+p.value,0)}]);
    }
    this.focus=this.marks.reduce((best:number,value:ChartMark,i:number)=>
      Math.abs(value.value)>Math.abs(this.marks[best].value)?i:best,0);
  }
  private color(resource:Resource):string{
    return ColorMetrics.resourceColor(resource).color;
  }
  private draw():void{
    const points=this.marks,c=this.context,w=c.width,h=c.height;
    if(!points.length||!w||!h)return;
    const ink=this.color($r('app.color.pang_text_primary')),accent=this.color($r('app.color.pang_accent'));
    c.clearRect(0,0,w,h);
    let low=0,high=0;
    points.forEach((p:ChartMark)=>{low=Math.min(low,p.value);high=Math.max(high,p.value);});
    const step=w/points.length;
    const y=(v:number):number=>h*(1-(v-low)/(high-low||1)),baseline=y(0);
    if(this.chartKind==='bar'){
      c.strokeStyle=this.color($r('app.color.pang_outline_strong'));c.lineWidth=1;
      c.beginPath();c.moveTo(0,baseline);c.lineTo(w,baseline);c.stroke();
      points.forEach((point:ChartMark,i:number)=>{
        c.fillStyle=this.focus===i?accent:ink;
        const end=y(point.value);
        c.fillRect((i+0.2)*step,Math.min(end,baseline),step*0.6,Math.abs(end-baseline));
      });
    }else if(this.chartKind==='share'){
      const sum=points.reduce((total:number,p:ChartMark)=>total+p.value,0);
      let start=-Math.PI/2;
      points.forEach((p:ChartMark,i:number)=>{
        const end=start+2*Math.PI*p.value/sum;
        c.globalAlpha=this.focus===i?1:Math.max(0.25,0.9-i*0.12);c.fillStyle=this.focus===i?accent:ink;
        c.beginPath();c.moveTo(w/2,h/2);c.arc(w/2,h/2,Math.min(w,h)/2,start,end);c.closePath();c.fill();start=end;
      });
      c.globalAlpha=1;
    }else{
      if(this.chartKind==='area'){
        c.beginPath();c.moveTo(step/2,baseline);
        points.forEach((p:ChartMark,i:number)=>c.lineTo((i+0.5)*step,y(p.value)));
        c.lineTo(w-step/2,baseline);c.closePath();c.fillStyle=accent;c.globalAlpha=0.22;c.fill();c.globalAlpha=1;
      }
      c.strokeStyle=ink;c.lineWidth=2;c.beginPath();c.moveTo(step/2,y(points[0].value));
      for(let i=1;i<points.length;i++)c.lineTo((i+0.5)*step,y(points[i].value));
      c.stroke();
      if(points.length===1){c.fillStyle=accent;c.beginPath();c.arc(step/2,y(points[0].value),3,0,2*Math.PI);c.fill();}
    }
  }
  private compact():boolean{return this.kind==='page'||this.kind==='graphic'||this.kind==='file';}
  @Builder private sample(){
    if(this.kind==='image'&&this.photo){
      Image(this.photo).width('100%').height('100%').objectFit(ImageFit.Contain)
        .accessibilityText($r('app.string.library39_image')).id('library-image-preview')
    }else if(this.marks.length){
      if(this.chartKind==='number'){
        Text(String(this.marks[0].value)).fontSize(galleryType(T.Headline,this.galleryScale)).fontColor($r('app.color.pang_text_primary')).maxLines(2)
      }else{
        Column({space:2}){
          Text(this.marks[this.focus].label+' · '+String(this.marks[this.focus].value)).width('100%').maxLines(2)
            .fontSize(galleryType(T.Footnote,this.galleryScale)).lineHeight(galleryType(T.FootnoteLineHeight-1,this.galleryScale)).fontColor($r('app.color.pang_text_primary'))
          Canvas(this.context).width('100%').layoutWeight(1).onReady(()=>this.draw())
        }.width('100%').height('100%')
      }
    }else if(this.rows.length){
      Column({space:this.galleryScale>1?5:4}){
        ForEach(this.rows,(row:string[],i:number)=>{
          if(i>0){Divider().strokeWidth(1).color($r('app.color.pang_outline'))}
          Row({space:4}){
            ForEach(row,(cell:string)=>{
              Text(cell).layoutWeight(1).fontSize(galleryType(T.Caption,this.galleryScale)).lineHeight(galleryType(T.CaptionLineHeight,this.galleryScale)).maxLines(1)
                .textOverflow({overflow:TextOverflow.Ellipsis})
                .fontColor(i===0?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
            },(cell:string,j:number)=>String(j)+cell)
          }.width('100%')
        },(row:string[],i:number)=>String(i)+JSON.stringify(row))
      }.width('100%')
    }else{
      Text(this.kind==='file'?this.filePresent?$r('app.string.library39_file'):$r('app.string.library39_missing'):
        this.kind==='image'?$r('app.string.library39_missing'):$r('app.string.library39_original'))
        .fontSize(galleryType(T.Footnote,this.galleryScale)).fontColor($r('app.color.pang_text_secondary'))
    }
  }
  build(){
    Stack(){this.sample()}
      .width('100%').constraintSize({minHeight:64}).aspectRatio(this.compact()?undefined:1.25)
      .backgroundColor(this.dark?$r('app.color.pang_surface_raised'):$r('app.color.pang_surface_sunken'))
      .borderRadius(R.Md).border({width:1,color:$r('app.color.pang_outline')}).padding(this.galleryScale>1?9:11).clip(true)
  }
}
