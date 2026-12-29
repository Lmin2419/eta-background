// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AdaptiveTopAppBar.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {homeTextLength} from '../../../core/pang/shell/homeType50';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTopBarDefaults as T } from '../../../core/eta/adaptivePageLayout';
import { PangTypography as F } from '../../../core/eta/pangTokens';
import { titleCollapse, smallTitleOpacity, largeTitleOpacity } from '../../../core/eta/adaptivePageLayout';
import { EmptyEtaSlot } from './EtaCard';

@Component
export struct AdaptiveTopAppBar {
  @Prop title: ResourceStr = '';
  @Prop wide: boolean = false;
  @Prop compact: boolean = false;
  @Prop scrollOffset: number = S.Dp0;
  @Prop tightTitle:boolean=false;
  @Prop headlineAfterTitle:boolean=false;
  @Prop largeTitleHorizontalPadding: number = T.TitlePadding;
  @Prop hasCompactTitle: boolean = false;
  @BuilderParam compactTitle: () => void = EmptyEtaSlot;
  @BuilderParam navigationIcon: () => void = EmptyEtaSlot;
  @BuilderParam actions: () => void = EmptyEtaSlot;
  @BuilderParam bottomContent: () => void = EmptyEtaSlot;
  @State private typeScale:number=1;
  private readTypeScale():void{
    const ui=this.getUIContext();
    const scale=ui.px2vp(ui.fp2px(1));
    if(Number.isFinite(scale)&&scale>0&&scale!==this.typeScale)this.typeScale=scale;
  }
  aboutToAppear():void{this.readTypeScale();}
  private titleLength(value:number):string{
    return homeTextLength(value,F.LargeTitle,this.headlineAfterTitle?this.typeScale:1);
  }
  @State private expansion: number = F.LargeTitleLineHeight + T.LargeTitleTopPadding + T.LargeTitleBottomPadding;
  private fraction(): number { return titleCollapse(this.scrollOffset, this.expansion, this.wide || this.compact); }
  private scaleFactor(): number { return 1 - 0.14 * this.fraction(); }
  @Builder private line() {
    Divider().strokeWidth(0.5).color($r('app.color.pang_outline')).width('100%')
      .opacity(this.scrollOffset > 0 ? 1 : 0).animation({ duration:T.LineDuration })
      .hitTestBehavior(HitTestMode.None)
  }
  build() {
    Column() {
      Stack({ alignContent: Alignment.TopStart }) {
        Row() {
          Row() { this.navigationIcon() }.padding({ left: T.NavigationIconPadding })
          if (this.compact && this.hasCompactTitle) {
            Row() { this.compactTitle() }.height(T.CollapsedHeight).layoutWeight(1)
          } else {
            Text(this.title).fontSize(F.Headline).fontWeight(600).maxLines(1)
              .textOverflow({ overflow: TextOverflow.Ellipsis }).fontColor($r('app.color.pang_text_primary'))
              .textAlign(TextAlign.Center).layoutWeight(1).padding({ left: S.Dp8, right: S.Dp8 })
              .opacity(smallTitleOpacity(this.fraction()))
              .translate({ y: (1 - smallTitleOpacity(this.fraction())) * T.SmallTitleTranslation })
              .accessibilityLevel(this.fraction() >= 1 / 3 ? 'yes' : 'no')
              .hitTestBehavior(HitTestMode.None)
          }
          Row() { this.actions() }.padding({ right: T.ActionIconPadding })
            .constraintSize({ minWidth: T.CollapsedHeight, maxWidth: '45%' }).justifyContent(FlexAlign.End)
        }.width('100%').height(T.CollapsedHeight)
        if (!this.wide && !this.compact) {
          Text(this.title).fontSize(this.titleLength(F.LargeTitle)).lineHeight(this.titleLength(F.LargeTitleLineHeight)).fontWeight(600)
            .maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis })
            .fontColor($r('app.color.pang_text_primary')).width('100%')
            .padding({ left: this.largeTitleHorizontalPadding, right: this.largeTitleHorizontalPadding,
              top: this.tightTitle?0:T.LargeTitleTopPadding, bottom: this.headlineAfterTitle?2:this.tightTitle?11:T.LargeTitleBottomPadding })
            .opacity(largeTitleOpacity(this.fraction()))
            .scale({ x: this.scaleFactor(), y: this.scaleFactor(), centerX: '0%', centerY: '100%' })
            .translate({ y: T.CollapsedHeight - (this.headlineAfterTitle?6:0) - this.expansion * this.fraction() })
            .onAreaChange((_old, area) => {
              this.readTypeScale();
              const h = Number(area.height);
              if (h > 0 && this.scrollOffset <= 0 && h !== this.expansion) this.expansion = h;
            })
            .accessibilityLevel(this.fraction() < 1 / 3 ? 'yes' : 'no')
            .hitTestBehavior(HitTestMode.None)
        }
      }.width('100%').height(T.CollapsedHeight + (this.expansion-(this.headlineAfterTitle?6:0)) * (1 - this.fraction())).clip(true)
      this.bottomContent()
    }.width('100%').overlay(this.line(), {align: Alignment.Bottom})
  }
}
