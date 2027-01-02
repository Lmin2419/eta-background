// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/StatusRing.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { VisibleMotion } from '../../../platform/WindowMotion';
import { breath } from '../../../core/eta/windowMotion';
export type TaskVisualStatus='Running'|'Attention'|'Paused'|'Queued'|'Failed'|'Success';

@Component
export struct StatusRing {
  @Prop @Watch('updateMotion') status:TaskVisualStatus='Running';
  @Prop diameter:number=16;
  @Prop @Watch('updateMotion') visible:boolean=true;
  @Prop announce:boolean=true;
  @Consume('pangRunColors') private colors:string[]=[];
  @StorageProp('darkTheme') private dark:boolean=false;
  @State private withinWindow:boolean=false;
  @State private turn:number=0;
  @State private arcLength:number=250;
  private motion:VisibleMotion=new VisibleMotion();
  aboutToDisappear():void{this.motion.stop();}
  private updateMotion():void{
    this.motion.setVisible(this.getUIContext(),this.running(),(time:number|null)=>{
      this.turn=time===null?0:time%1700/1700*360;
      this.arcLength=70+180*breath(time,1300);
    },true);
  }
  private running():boolean{return this.visible&&this.withinWindow&&this.status==='Running';}
  private stroke():number{return Math.min(2,this.diameter/6);}
  private label():Resource{
    if(this.status==='Running')return $r('app.string.task_visual_running');
    if(this.status==='Paused')return $r('app.string.task_visual_paused');
    if(this.status==='Queued')return $r('app.string.task_visual_queued');
    if(this.status==='Attention')return $r('app.string.task_visual_attention');
    return this.status==='Success'?$r('app.string.task_visual_success'):$r('app.string.task_visual_failed');
  }
  private fillColor():Resource{
    if(this.status==='Attention')return $r('app.color.pang_attention');
    if(this.status==='Success')return $r('app.color.pang_success');
    if(this.status==='Failed')return $r('app.color.pang_danger');
    return $r('app.color.pang_text_tertiary');
  }
  private sweep():LinearGradient{
    const honey:ResourceColor=this.colors[0]||$r('app.color.pang_glow_honey');
    const rose:ResourceColor=this.colors[2]||$r('app.color.pang_glow_rose');
    return new LinearGradient([{color:Color.Transparent,offset:0},
      {color:this.dark?rose:honey,offset:0.52},{color:this.dark?honey:rose,offset:1}]);
  }
  @Builder private glyph(x1:number,y1:number,x2:number,y2:number,color:ResourceColor){
    Line().width(this.diameter).height(this.diameter)
      .startPoint([this.diameter*x1,this.diameter*y1]).endPoint([this.diameter*x2,this.diameter*y2])
      .stroke(color).strokeWidth(this.stroke()).strokeLineCap(LineCapStyle.Round)
  }
  @Builder private symbol(){
    if(this.status==='Running'){
      Circle().width(this.diameter).height(this.diameter).fill(Color.Transparent)
        .stroke($r('app.color.pang_text_primary')).strokeWidth(this.stroke()).opacity(0.10)
      Stack(){
        Progress({value:this.arcLength,total:360,type:ProgressType.Ring})
          .width(this.diameter).height(this.diameter).style({strokeWidth:this.stroke(),enableSmoothEffect:false})
          .color(this.sweep()).backgroundColor(Color.Transparent)
          .rotate({angle:this.turn-this.arcLength/2})
      }.width(this.diameter).height(this.diameter)
    }else if(this.status==='Paused'){
      Circle().width(this.diameter).height(this.diameter).fill(Color.Transparent)
        .stroke(this.fillColor()).strokeWidth(this.stroke())
      this.glyph(0.40,0.35,0.40,0.65,this.fillColor())
      this.glyph(0.60,0.35,0.60,0.65,this.fillColor())
    }else if(this.status==='Queued'){
      ForEach([0,45,90,135,180,225,270,315],(angle:number)=>{
        Progress({value:24,total:360,type:ProgressType.Ring}).width(this.diameter).height(this.diameter)
          .style({strokeWidth:this.stroke()}).color(this.fillColor()).backgroundColor(Color.Transparent).rotate({angle})
      },(angle:number)=>String(angle))
    }else{
      Circle().width(this.diameter).height(this.diameter).fill(this.fillColor())
      if(this.status==='Attention'){
        this.glyph(0.5,0.27,0.5,0.53,Color.White)
        Circle().width(this.stroke()).height(this.stroke()).fill(Color.White).translate({y:this.diameter*0.22})
      }else if(this.status==='Success'){
        this.glyph(0.27,0.50,0.44,0.67,Color.White)
        this.glyph(0.44,0.67,0.74,0.34,Color.White)
      }else{
        this.glyph(0.34,0.34,0.66,0.66,Color.White)
        this.glyph(0.66,0.34,0.34,0.66,Color.White)
      }
    }
  }
  build(){
    Stack(){this.symbol()}.width(this.diameter).height(this.diameter)
      .accessibilityLevel(this.announce?'yes':'no-hide-descendants').accessibilityGroup(true)
      .accessibilityText(this.label())
      .onVisibleAreaChange([0],(visible:boolean,ratio:number)=>{this.withinWindow=visible&&ratio>0;this.updateMotion();})
  }
}
