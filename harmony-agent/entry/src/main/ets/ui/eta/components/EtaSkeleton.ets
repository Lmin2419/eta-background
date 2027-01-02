// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaSkeleton.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { VisibleMotion } from '../../../platform/WindowMotion';
import { breath } from '../../../core/eta/windowMotion';
import { EtaPreferenceDefaults as P } from '../../../core/eta/tokens';
import { PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct EtaSkeleton {
  @Prop lines:number=3;
  @State private opacityValue:number=0.09;
  private motion:VisibleMotion=new VisibleMotion();
  aboutToDisappear():void{this.motion.stop();}
  private fractions:string[]=['92%','72%','50%'];

  build(){
    Column(){
      ForEach(this.fractions.slice(0,Math.max(1,Math.min(this.lines,3))),(fraction:string)=>{
        Column(){}.width(fraction).height(12).borderRadius(6).backgroundColor($r('app.color.pang_text_secondary'))
          .margin({bottom:12})
      },(fraction:string)=>fraction)
    }.width('100%').alignItems(HorizontalAlign.Start)
      .opacity(this.opacityValue)
      .accessibilityLevel('no-hide-descendants')
      .onVisibleAreaChange([0],(visible:boolean,ratio:number)=>{this.motion.setVisible(this.getUIContext(),visible&&ratio>0,
        (time:number|null)=>{this.opacityValue=.09+.09*breath(time,600);});})
  }
}

@Component
export struct EtaListSkeleton {
  @Prop rows:number=4;
  @Prop document:boolean=false;
  @Prop files:boolean=false;
  @Prop skills:boolean=false;
  @State private shown:boolean=false;
  private timer:number=-1;
  aboutToAppear():void{
    this.shown=false;
    this.timer=setTimeout(()=>{
      this.timer=-1;
      this.getUIContext().animateTo({duration:180,curve:Curve.EaseOut},()=>{this.shown=true;});
    },300);
  }
  aboutToDisappear():void{
    if(this.timer!==-1)clearTimeout(this.timer);
    this.timer=-1;
  }
  @Builder private line(width:string,height:number){
    Row(){
      Column(){}.width(width).height(String(height/2)+'fp').borderRadius(6)
        .backgroundColor($r('app.color.pang_text_secondary')).opacity(0.16)
    }.width('100%').height(String(height)+'fp')
  }
  build(){
    Column(){
      ForEach([0,1,2,3,4,5,6,7].slice(0,Math.min(8,Math.max(1,this.rows))),(index:number)=>{
        if(this.document){
          this.line(index===Math.min(8,Math.max(1,this.rows))-1?'55%':'90%',T.BodyLineHeight)
        }else{
          Row({space:P.IconTextGap}){
            if(this.files){
              Column(){}.width(P.IconSize).height(P.IconSize).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(8)
            }
            Column({space:2}){
              this.line('46%',T.RowTitleLineHeight)
              this.line('72%',this.skills?T.SubheadLineHeight:T.FootnoteLineHeight)
            }.layoutWeight(1)
          }.width('100%').constraintSize({minHeight:66}).padding({left:P.SidePadding,right:P.SidePadding,top:12,bottom:12})
        }
      },(index:number)=>String(index))
    }.width('100%').alignItems(HorizontalAlign.Start).opacity(this.shown?1:0)
      .padding(this.document?{left:16,right:16,top:14,bottom:14}:0)
      .backgroundColor(this.document?Color.Transparent:$r('app.color.pang_surface_raised')).borderRadius(this.document?0:16)
      .id('eta-list-loading').accessibilityGroup(true).accessibilityText($r('app.string.list_loading'))
  }
}
