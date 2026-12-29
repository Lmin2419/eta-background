// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/SafeModeScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LengthMetrics } from "@kit.ArkUI";
import { PangSpacing as G, PangTypography as T, PangShapes as R } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';

@Component
export struct SafeModeScreen {
  @Prop crashes:number=0;
  @Prop waiting:boolean=false;
  onContinue:()=>void=()=>{};
  onShowDiagnostics:()=>void=()=>{};
  onLeave:()=>void=()=>{};

  @State private fontRatio:number=1;
  private measure():void{
    const ui=this.getUIContext(),ratio=ui.px2vp(ui.fp2px(16))/16;
    if(Number.isFinite(ratio)&&ratio>0&&ratio!==this.fontRatio)this.fontRatio=ratio;
  }
  aboutToAppear():void{this.measure();}
  // Android's large accessibility fonts scale non-linearly by text style.
  private scaled(base:number,large:number):string{
    return Math.min(this.fontRatio*base,large)+'vp';
  }
  @Builder private action(primary:boolean) {
    Button({type:ButtonType.Capsule}){
      Text(primary?$r('app.string.safe_mode_continue'):$r('app.string.safe_mode_diagnostics'))
        .fontSize(this.scaled(16,28)).lineHeight(this.scaled(24,41.5)).fontWeight(FontWeight.Medium)
        .fontColor(primary?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary'))
        .textAlign(TextAlign.Center)
    }.padding({left:G.Lg,right:G.Lg,top:10,bottom:10}).constraintSize({minHeight:44,maxWidth:'100%'})
      .backgroundColor(primary?$r('app.color.pang_primary_button'):$r('app.color.safe_mode_tonal'))
      .id(primary?'safe-continue':'safe-diagnostics').enabled(!this.waiting)
      .onClick(()=>{if(primary)this.onContinue();else this.onShowDiagnostics();})
  }
  @Builder private body(){
    Column({space:G.Md}){
      Text($r('app.plural.safe_mode_summary',this.crashes,this.crashes))
        .fontSize(this.scaled(T.Body,29)).lineHeight(this.scaled(26,44.5)).fontColor($r('app.color.pang_text_primary')).width('100%').translate({y:-1.5}).id('safe-summary')
      Text($r('app.string.safe_mode_paused')).fontSize(this.scaled(T.Subhead,27)).lineHeight(this.scaled(20,36))
        .fontColor($r('app.color.pang_text_secondary')).width('100%').margin({top:this.fontRatio>=1.7?1:0}).id('safe-paused')
      Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(G.Sm),cross:LengthMetrics.vp(G.Sm)}}){
        this.action(true)
        this.action(false)
      }.width('100%').margin({top:this.fontRatio>=1.7?1.5:0})
    }.width('calc(100% - 32vp)').padding({left:G.Xl,right:G.Xl,top:G.Lg,bottom:G.Lg})
      .margin({top:-3.5}).onAreaChange(()=>this.measure()).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface')).id('safe-explanation')
    Text($r('app.string.safe_mode_privacy')).fontSize(this.scaled(T.Footnote,25)).lineHeight(this.scaled(18,34.5))
      .fontColor($r('app.color.pang_text_secondary')).width('100%')
      .padding({left:32,right:32,top:this.fontRatio>=1.7?25.5:24,bottom:G.Sm}).id('safe-privacy')
  }
  build(){
    MiuixScaffoldPage({settingsInsets:true,chevronBack:true,capLargeHeading:true,title:$r('app.string.safe_mode_title'),largeTitleHorizontalPadding:G.Lg,
      pageColor:$r('app.color.pang_grouped_canvas'),content:()=>{this.body()},onBack:()=>this.onLeave()})
  }
}
