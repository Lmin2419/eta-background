// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MiuixBackButton.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { MiuixIconButtonDefaults as B, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { coverChevronOffset, homeTouchHeight } from '../../../core/pang/shell/compactWindow49';
@Component
export struct MiuixBackButton {
  @StorageProp('pangWindowUnitRatio51') private unitRatio:number=1;
  @Prop chevron:boolean=false;
  onAction: () => void = () => {};
  build() {
    Button({ type: ButtonType.Normal }) {
      Image(this.chevron?$r('app.media.pang_symbol_chevron_left'):$r('app.media.ic_rounded_arrow_back')).width(this.chevron?28:S.Dp24).height(this.chevron?28:S.Dp24)
        .fillColor($r('app.color.miuix_on_background')).matchTextDirection(true)
        .translate({x:this.chevron?coverChevronOffset(this.unitRatio):0})
    }.width(homeTouchHeight(this.unitRatio)).height(homeTouchHeight(this.unitRatio)).padding(S.Dp0).borderRadius(B.CornerRadius)
      .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.action_back'))
      .accessibilityRole(AccessibilityRoleType.BACK_BUTTON).onClick(this.onAction)
  }
}
