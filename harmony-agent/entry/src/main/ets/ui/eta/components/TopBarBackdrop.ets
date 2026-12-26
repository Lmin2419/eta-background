// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/TopBarBackdrop.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaBlurDefaults as B, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { pangTopBarTint } from '../../../core/eta/pangTopBarTint';
import { EmptyEtaSlot } from './EtaCard';
@Component
export struct TopBarBackdrop {
  @Prop isEnabled: boolean = true;
  @Prop pageColor:Resource|undefined=undefined;
  // Progressive blur is applied to the underlying content by the scaffold, never to toolbar text.
  @Prop progressive: boolean = false;
  @Prop progressiveContentReady: boolean = false;
  @BuilderParam content: () => void = EmptyEtaSlot;
  private backdropColor():ResourceColor {
    const canvas=this.pageColor;
    if(!canvas)return this.isEnabled ? (this.progressive ? (this.progressiveContentReady ? $r('app.color.eta_top_bar_progressive_surface') : $r('app.color.miuix_surface')) : $r('app.color.eta_top_bar_surface')) : $r('app.color.miuix_surface');
    if(!this.isEnabled||(this.progressive&&!this.progressiveContentReady))return canvas;
    // Preserve the original backdrop opacity; only replace its old black/grey hue with the real page canvas.
    try {
      const resources=this.getUIContext().getHostContext()?.resourceManager;
      if(resources)return pangTopBarTint(resources.getColorSync(canvas.id),this.progressive);
    }catch(_){}
    return canvas;
  }
  build() {
    Column() { this.content() }.width('100%')
      .backgroundColor(this.backdropColor())
      .backdropBlur(this.isEnabled && !this.progressive ? B.TopBarBlurRadius : S.Dp0)
  }
}
