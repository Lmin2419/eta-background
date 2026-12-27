// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownMathContent.kt @ bc970716 (bounded native layout fallback).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// No WebView or expression execution: measured native text and geometric rules only.
import { NativeMathItem,NativeMathLayout,NativeMathMeasure,layoutBoundedDisplayMath } from '../../../core/pang/chat/boundedDisplayMath';
import { EtaMarkdownFonts as F } from '../../../core/eta/tokens';
import { plainText } from '../../../core/eta/markdown/markdownModel';
import { MarkdownTextView } from './MarkdownText';
@Component
export struct BoundedMathBlock {
  @Prop @Watch('refresh') source:string='';
  @Prop rawSource:string='';
  @Prop @Watch('refresh') fontSizeValue:number=F.Fp16;
  @Prop muted:boolean=false;
  @Prop blockKey:number=0;
  @State private formula:NativeMathLayout|null=null;
  private lastScale:number=0;
  aboutToAppear():void{this.refresh();}
  private measureFontScale():number{const ui=this.getUIContext();return ui.px2vp(ui.fp2px(1));}
  private refresh():void{
    try{
      this.lastScale=this.measureFontScale();
      const ui=this.getUIContext();
      this.formula=layoutBoundedDisplayMath(this.source,this.fontSizeValue,this.lastScale,(text:string,font:number):NativeMathMeasure=>{
        const size=ui.getMeasureUtils().measureTextSize({textContent:text,fontSize:font+'fp'});
        return {width:ui.px2vp(Number(size.width)),height:ui.px2vp(Number(size.height))};
      });
    }catch(_){this.lastScale=0;this.formula=null;}
  }
  private checkScale():void{
    try{const scale=this.measureFontScale();if(!Number.isFinite(scale)||scale<=0||Math.abs(scale-this.lastScale)>0.001)this.refresh();}
    catch(_){this.lastScale=0;if(this.formula!==null)this.formula=null;}
  }
  build(){
    if(this.formula!==null){
      Stack({alignContent:Alignment.TopStart}){
        ForEach(this.formula.items,(item:NativeMathItem,index:number)=>{
          if(item.kind==='glyph'){
            Text(item.text).fontSize(item.fontSize).fontColor(this.muted?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_primary'))
              .maxLines(1).width(item.width).height(item.height).position({x:item.x,y:item.y}).id('pang-math-glyph-'+this.blockKey+'-'+index).accessibilityLevel('no')
          }else{
            Divider().width(item.width).height(item.height).strokeWidth(item.height).color(this.muted?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_primary'))
              .position({x:item.x,y:item.y}).id('pang-math-rule-'+this.blockKey+'-'+index).accessibilityLevel('no')
          }
        },(item:NativeMathItem,index:number)=>JSON.stringify([index,item]))
      }.width(this.formula.width).height(this.formula.height).id('pang-math-rendered-'+this.blockKey).accessibilityText(this.rawSource||this.source)
        .onAreaChange(()=>this.checkScale())
    }else{
      // Any unsupported expression or unavailable measurement keeps all source characters.
      MarkdownTextView({value:plainText(this.rawSource||this.source),fontSizeValue:F.Fp13,lineHeightValue:F.Fp20,code:true,muted:this.muted})
    }
  }
}
