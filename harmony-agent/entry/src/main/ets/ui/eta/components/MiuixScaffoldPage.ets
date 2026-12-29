// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MiuixScaffoldPage.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaPageDefaults as P, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTopBarDefaults as T } from '../../../core/eta/adaptivePageLayout';
import { EtaBlurDefaults as B } from '../../../core/eta/tokens';
import { progressiveTopStops } from '../../../core/eta/progressiveBlur';
import { isShortPageWindow } from '../../../core/eta/adaptivePageLayout';
import { ScrollEndHapticGate, EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EmptyEtaSlot } from './EtaCard';
import { TopBarBackdrop } from './TopBarBackdrop';
import { AdaptiveTopAppBar } from './AdaptiveTopAppBar';
import { MiuixBackButton } from './MiuixBackButton';

@Component
export struct MiuixPageBottomSpacer {
  @Prop bottomInset: number = S.Dp0;
  build() { Blank().height(S.Dp24 + this.bottomInset).width('100%') }
}
@Component
export struct MiuixScaffoldPage {
  @Provide('etaPreferenceTheme') preferenceTheme: boolean = true;
  @Prop title: ResourceStr = '';
  @Prop settingsInsets: boolean = false;
  @Prop chevronBack:boolean=false;
  @Prop capLargeHeading:boolean=false;
  @Prop toolbarTitleSize:number=0;
  @Prop compactTitle: boolean = false;
  @Prop tightTitle:boolean=false;
  @Prop headlineAfterTitle:boolean=false;
  @Prop tightTitleBottom:number=11;
  @Prop largeTitleHorizontalPadding: number = T.TitlePadding;
  @Prop alignContentTop:boolean=true;
  @Prop pageColor:Resource|undefined=undefined;
  @Prop blurEnabled: boolean = true;
  @Prop progressiveBlur: boolean = false;
  // Insets are supplied once by the window host. Do not add a second safe-area margin.
  @Prop topInset: number = S.Dp0;
  @Prop bottomInset: number = S.Dp0;
  @Prop leftInset: number = S.Dp0;
  @Prop rightInset: number = S.Dp0;
  @BuilderParam actions: () => void = EmptyEtaSlot;
  @BuilderParam content: () => void = EmptyEtaSlot;
  @BuilderParam fixedHeader: () => void = EmptyEtaSlot;
  @BuilderParam overlayContent: () => void = EmptyEtaSlot;
  onBack: () => void = () => {};
  scroller: Scroller = new Scroller();
  @State private viewportHeight: number = S.Dp0;
  private edgeHaptic: ScrollEndHapticGate = new ScrollEndHapticGate();
  private gradient(): LinearGradientBlurOptions {
    const stops: FractionStop[] = [];
    progressiveTopStops(this.barHeight, this.viewportHeight).forEach(stop => { stops.push([stop.strength, stop.position]); });
    return { fractionStops: stops, direction: GradientDirection.Bottom };
  }
  aboutToDisappear(): void { this.edgeHaptic.reset(); }
  @State private widthVp: number = S.Dp0;
  @State private barHeight: number = S.Dp0;
  @State private scrollOffset: number = S.Dp0;
  @Builder private back() { MiuixBackButton({ chevron:this.chevronBack,onAction: this.onBack }) }
  @Builder private topBar() {
    Column() {
      Blank().height(this.topInset)
      AdaptiveTopAppBar({ title: this.title,toolbarTitleSize:this.toolbarTitleSize,capLargeHeading:this.capLargeHeading, settingsInsets: this.settingsInsets, tightTitle:this.tightTitle,tightTitleBottom:this.tightTitleBottom, headlineAfterTitle:this.headlineAfterTitle, wide: this.widthVp >= P.WideScreenMinWidth,
        compact: this.compactTitle || isShortPageWindow(this.viewportHeight), scrollOffset: this.scrollOffset, largeTitleHorizontalPadding: this.largeTitleHorizontalPadding,
        navigationIcon: () => { this.back(); }, actions: () => { this.actions(); } })
      this.fixedHeader()
    }.width('100%').onAreaChange((_old, area) => {
      const height = Number(area.height);
      // Keep the expanded inset while moving. Feeding a collapsing bar's
      // height back into Scroll shrinks its range and cancels short swipes.
      if (this.scrollOffset === S.Dp0 && Number.isFinite(height) && height !== this.barHeight) this.barHeight = height;
    })
  }
  build() {
    Stack({ alignContent: Alignment.Top }) {
      Scroll(this.scroller) {
        Column() {
          this.content()
          MiuixPageBottomSpacer({ bottomInset: this.bottomInset })
        }.width('100%').padding({ top: this.barHeight,
          left: Math.max(S.Dp0, (this.widthVp - P.MaxPageContentWidth) / 2) + this.leftInset,
          right: Math.max(S.Dp0, (this.widthVp - P.MaxPageContentWidth) / 2) + this.rightInset })
      }.width('100%').height('100%').align(this.alignContentTop?Alignment.Top:Alignment.Center).scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring, { alwaysEnabled: true })
        .linearGradientBlur(this.blurEnabled && this.progressiveBlur ? B.ProgressiveTopBarBlurRadius : S.Dp0, this.gradient())
        .onDidScroll((_x, y, state) => {
          this.scrollOffset = Math.max(S.Dp0, this.scroller.currentOffset().yOffset);
          if (this.edgeHaptic.update(y, this.scrollOffset, this.scroller.isAtEnd(), state === ScrollState.Fling)) EtaHaptics.perform(EtaHaptic.TextHandleMove);
        })
      TopBarBackdrop({ pageKind:'grouped', isEnabled: this.blurEnabled, progressive: this.progressiveBlur, progressiveContentReady: this.barHeight > S.Dp0 && this.viewportHeight > S.Dp0, content: () => { this.topBar(); } })
      this.overlayContent()
    }.width('100%').height('100%').backgroundColor(this.pageColor??$r('app.color.eta_settings_background'))
      .onAreaChange((_old, area) => {
        const width = Number(area.width);
        const height = Number(area.height);
        if (Number.isFinite(width) && width !== this.widthVp) this.widthVp = width;
        if (Number.isFinite(height) && height !== this.viewportHeight) this.viewportHeight = height;
      })
  }
}
