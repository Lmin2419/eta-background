// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaButtonPair.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LengthMetrics } from '@kit.ArkUI';
import { pairIntrinsic53 } from '../../../core/eta/commonLayout53';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaControlDefaults as C, MiuixButtonDefaults as B } from '../../../core/eta/tokens';
import { EmptyEtaSlot } from './EtaCard';

@Component
export struct EtaButtonPair {
  @Prop firstLabel:ResourceStr='';
  @Prop secondLabel:ResourceStr='';
  @Prop fontFp:number=T.Callout;
  @Prop single:boolean=false;
  @BuilderParam first:()=>void=EmptyEtaSlot;
  @BuilderParam second:()=>void=EmptyEtaSlot;

  private intrinsic(label:ResourceStr):number{
    const ui=this.getUIContext();
    const text=ui.getMeasureUtils().measureTextSize({textContent:label,fontSize:this.fontFp+'fp'});
    return Math.max(B.MinWidth,ui.px2vp(Number(text.width))+2*C.ButtonPadding.horizontal);
  }
  // Give both buttons the wider intrinsic width before flex layout. They thus share the
  // leftover space equally or wrap together at the same breakpoint, with no second frame.
  private slot():Length{
    return this.single?'100%':pairIntrinsic53(this.intrinsic(this.firstLabel),this.intrinsic(this.secondLabel));
  }
  build(){
    Flex({wrap:FlexWrap.Wrap,alignItems:ItemAlign.Center,
      space:{main:LengthMetrics.vp(8),cross:LengthMetrics.vp(8)}}){
      Column(){this.first()}.width(this.slot()).constraintSize({maxWidth:'100%'}).flexGrow(1)
      if(!this.single){
        Column(){this.second()}.width(this.slot()).constraintSize({maxWidth:'100%'}).flexGrow(1)
      }
    }.width('100%')
  }
}
