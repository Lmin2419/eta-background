// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/TopBarBackdrop.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaBlurDefaults as B, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { EmptyEtaSlot } from './EtaCard';
import { renderSources } from '../../../core/diagnostic/renderMetrics';
@Component
export struct TopBarBackdrop {
  @Prop @Watch('sourceChanged') isEnabled: boolean = true;
  @Prop pageKind:'chat'|'grouped'|'legacy'='legacy';
  // Progressive blur is applied to the underlying content by the scaffold, never to toolbar text.
  @Prop @Watch('sourceChanged') progressive: boolean = false;
  @Prop progressiveContentReady: boolean = false;
  @BuilderParam content: () => void = EmptyEtaSlot;
  private detach:(()=>void)|undefined=undefined;
  aboutToAppear():void{this.sourceChanged();}
  aboutToDisappear():void{this.detach?.();this.detach=undefined;}
  private sourceChanged():void{
    this.detach?.();
    this.detach=this.isEnabled&&!this.progressive?renderSources.attach('ArkUI TopBarBackdrop'):undefined;
  }
  private backdropColor():ResourceColor {
    if(this.pageKind==='legacy')return this.isEnabled ? (this.progressive ? (this.progressiveContentReady ? $r('app.color.eta_top_bar_progressive_surface') : $r('app.color.miuix_surface')) : $r('app.color.eta_top_bar_surface')) : $r('app.color.miuix_surface');
    const grouped=this.pageKind==='grouped';
    if(!this.isEnabled||(this.progressive&&!this.progressiveContentReady))return grouped?$r('app.color.pang_grouped_canvas'):$r('app.color.pang_canvas');
    // The hue and original blur alpha are declared as native Android-reference-derived resources.
    // Do not resolve and reconstruct color strings in ArkUI; the previewer returned a black tint.
    if(this.progressive)return grouped?$r('app.color.pang_grouped_bar_progressive'):$r('app.color.pang_chat_bar_progressive');
    return grouped?$r('app.color.pang_grouped_bar_gaussian'):$r('app.color.pang_chat_bar_gaussian');
  }
  build() {
    Column() { this.content() }.width('100%')
      .backgroundColor(this.backdropColor())
      .backdropBlur(this.isEnabled && !this.progressive ? B.TopBarBlurRadius : S.Dp0)
  }
}
