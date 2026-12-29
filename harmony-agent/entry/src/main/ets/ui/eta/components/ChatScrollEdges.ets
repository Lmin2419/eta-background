// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/TopBarBackdrop.kt @ bc970716 (fogBrush).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaComponentSizes as S } from '../../../core/eta/tokens';

// Keep the full RGB values even at alpha zero: transparent black would
// tint the text and the canvas dark at the midpoint in ArkUI.
function edgeStops(top:boolean):Array<[ResourceColor,number]> {
  const colors:ResourceColor[]=[
    $r('app.color.pang_chat_fog_0'),$r('app.color.pang_chat_fog_1'),$r('app.color.pang_chat_fog_2'),
    $r('app.color.pang_chat_fog_3'),$r('app.color.pang_chat_fog_4'),$r('app.color.pang_chat_fog_5'),
    $r('app.color.pang_chat_fog_6'),$r('app.color.pang_chat_fog_7'),$r('app.color.pang_chat_fog_8'),
    $r('app.color.pang_chat_fog_9'),$r('app.color.pang_chat_fog_10'),$r('app.color.pang_chat_fog_11'),
    $r('app.color.pang_chat_fog_12'),$r('app.color.pang_chat_fog_13'),$r('app.color.pang_chat_fog_14'),
    $r('app.color.pang_chat_fog_15'),$r('app.color.pang_chat_fog_16')
  ];
  const result:Array<[ResourceColor,number]>=[];
  for(let i=0;i<colors.length;i++){
    result.push([colors[top?i:colors.length-1-i],i/(colors.length-1)]);
  }
  return result;
}

@Component
export struct ChatScrollEdges {
  build(){
    Column(){
      Row(){}.width('100%').height(S.Dp24).linearGradient({direction:GradientDirection.Bottom,colors:edgeStops(true)}).hitTestBehavior(HitTestMode.None)
      Blank().hitTestBehavior(HitTestMode.None)
      Row(){}.width('100%').height(S.Dp24).linearGradient({direction:GradientDirection.Bottom,colors:edgeStops(false)}).hitTestBehavior(HitTestMode.None)
    }.width('100%').height('100%').hitTestBehavior(HitTestMode.None).accessibilityLevel('no-hide-descendants')
  }
}
