// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AdaptiveTopAppBar.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {homeTextLength} from '../../../core/pang/shell/homeType50';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTopBarDefaults as T } from '../../../core/eta/adaptivePageLayout';
import { PangTypography as F } from '../../../core/eta/pangTokens';
import { titleCollapse, smallTitleOpacity, largeTitleOpacity } from '../../../core/eta/adaptivePageLayout';
import { homeSpacing } from '../../../core/pang/shell/homeType50';
import { EmptyEtaSlot } from './EtaCard';

@Component
export struct AdaptiveTopAppBar {
  @Consume('pangToolRows') private toolRows:boolean=false;
  @Prop homeActionSize:number=0;
  @Prop title: ResourceStr = '';
  @Prop settingsInsets: boolean = false;
  @Prop settingsTitleBottom:number=11;
  @Prop capLargeHeading:boolean=false;
  headingSize?: (base:number,scale:number)=>string;
  @Prop toolbarTitleSize:number=0;
  @Prop wide: boolean = false;
  @Prop compact: boolean = false;
  @Prop scrollOffset: number = S.Dp0;
  @Prop largeTitleLineHeight:Resource|undefined=undefined;
  @Prop fixedTitle:boolean=false;
  @Prop tightTitle:boolean=false;
  @Prop headlineAfterTitle:boolean=false;
  @Prop tightTitleTop:number=0;
  @Prop tightTitleBottom:number=11;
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
    if(this.headingSize)return this.headingSize(value,this.typeScale);
    if(this.capLargeHeading&&!this.headlineAfterTitle)return this.headingLength(value);
    return homeTextLength(value,F.LargeTitle,this.headlineAfterTitle?this.typeScale:1);
  }
  @State private expansion: number = F.LargeTitleLineHeight + T.LargeTitleTopPadding + T.LargeTitleBottomPadding;
  private headingLength(base:number):string{
    const ui=this.getUIContext();
    // The Android compact heading is 36sp at 200%, on a 48dp line.
    const large=this.tightTitle&&!this.fixedTitle?(base===F.LargeTitle?36:48):base*1.28;
    return Math.min(ui.px2vp(ui.fp2px(base)),large)+'vp';
  }
  private headingBaseline():number{
    if(!this.capLargeHeading||!this.tightTitle)return 0;
    const ui=this.getUIContext();
    if(this.fixedTitle)return 1;
    return 1.5+2*homeSpacing(ui.px2vp(ui.fp2px(16))/16);
  }
  private toolbarHeight():number{
    return this.homeActionSize>0?this.homeActionSize+8:this.settingsInsets?52:T.CollapsedHeight;
  }
  // Let both title lines take part in the very first measure. During a
  // collapse the text moves inside a clipped box of the measured height.
  private atRest():boolean{return !this.wide&&!this.compact&&this.scrollOffset<=0;}
  private titleStart():number{return this.toolbarHeight()-(this.headlineAfterTitle?6:0);}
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
            Row() { this.compactTitle() }.height(this.toolbarHeight()).layoutWeight(1)
          } else {
            Text(this.title).fontSize(this.toolbarTitleSize||F.Headline).fontWeight(600).maxLines(1)
              .textOverflow({ overflow: TextOverflow.Ellipsis }).fontColor($r('app.color.pang_text_primary'))
              .textAlign(TextAlign.Center).layoutWeight(1).padding({ left: S.Dp8, right: S.Dp8 })
              .opacity(smallTitleOpacity(this.fraction()))
              .translate({ y: (1 - smallTitleOpacity(this.fraction())) * T.SmallTitleTranslation })
              .accessibilityLevel(this.fraction() >= 1 / 3 ? 'yes' : 'no')
              .hitTestBehavior(HitTestMode.None)
          }
          Row() { this.actions() }.padding({ right: T.ActionIconPadding })
            .constraintSize({ minWidth: T.CollapsedHeight, maxWidth: '45%' }).justifyContent(FlexAlign.End)
        }.width('100%').height(this.toolbarHeight())
        if (!this.wide && !this.compact) {
          Text(this.title).fontSize(this.titleLength(F.LargeTitle)).lineHeight(this.largeTitleLineHeight??this.titleLength(F.LargeTitleLineHeight)).fontWeight(600)
            .maxLines(2).textOverflow({ overflow: TextOverflow.Ellipsis })
            .fontColor($r('app.color.pang_text_primary')).width('100%')
            .padding({ left: this.largeTitleHorizontalPadding, right: this.largeTitleHorizontalPadding,
              top: this.tightTitle?this.tightTitleTop:this.settingsInsets?4:T.LargeTitleTopPadding, bottom: this.headlineAfterTitle?2:this.tightTitle?this.tightTitleBottom:this.settingsInsets?this.settingsTitleBottom:T.LargeTitleBottomPadding })
            .opacity(largeTitleOpacity(this.fraction()))
            .scale({ x: this.scaleFactor(), y: this.scaleFactor(), centerX: '0%', centerY: '100%' })
            .margin({top:this.atRest()?this.titleStart():0})
            .translate({ y: (this.atRest()?0:this.titleStart()) - this.headingBaseline() - this.expansion * this.fraction() })
            .onAreaChange((_old, area) => {
              this.readTypeScale();
              const h = Number(area.height);
              if (h > 0 && this.scrollOffset <= 0 && h !== this.expansion) this.expansion = h;
            })
            .accessibilityLevel(this.fraction() < 1 / 3 ? 'yes' : 'no')
            .hitTestBehavior(HitTestMode.None)
        }
      }.width('100%').height(this.atRest()?undefined:this.toolbarHeight() + (this.expansion-(this.headlineAfterTitle?6:0)) * (1 - this.fraction())).clip(true)
      this.bottomContent()
    }.width('100%').padding({bottom:this.wide&&this.toolRows?S.Dp8:0})
      .overlay(this.line(), {align: Alignment.Bottom})
  }
}
