// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MiuixScaffoldPage.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaPageDefaults as P, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTopBarDefaults as T } from '../../../core/eta/adaptivePageLayout';
import { EtaBlurDefaults as B } from '../../../core/eta/tokens';
import { progressiveTopStops } from '../../../core/eta/progressiveBlur';
import { isShortPageWindow, ExpandedHeaderInset } from '../../../core/eta/adaptivePageLayout';
import { ScrollEndHapticGate, EtaHaptic } from '../../../core/eta/hapticFeedback';
import { PullRefreshGesture } from '../../../core/pang/chat/pullRefresh';
import { StatusRing } from './StatusRing';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EmptyEtaSlot } from './EtaCard';
import { TopBarBackdrop } from './TopBarBackdrop';
import { AdaptiveTopAppBar } from './AdaptiveTopAppBar';
import { expandedBackMargin } from '../../../core/pang/shell/compactWindow49';
import { MiuixBackButton } from './MiuixBackButton';

// Stack measures the header first. Scroll measures its own gap next, so an
// actionable row is never laid out at the origin underneath the toolbar.
@Component
struct ScaffoldHeaderMeasure {
  inset:ExpandedHeaderInset=new ExpandedHeaderInset();
  @Prop scrollOffset:number=0;
  @Prop previous:number=0;
  reserve:boolean=false;
  @BuilderParam body:()=>void=EmptyEtaSlot;

  onMeasureSize(_self:GeometryInfo,children:Array<Measurable>,constraint:ConstraintSizeOptions):SizeResult{
    if(this.reserve){
      const h=this.inset.height(this.previous);
      return children[0].measure({minHeight:h,maxHeight:h,minWidth:constraint.minWidth,maxWidth:constraint.maxWidth});
    }
    const size=children[0].measure(constraint);
    this.inset.measure(size.height,this.scrollOffset);
    return size;
  }
  onPlaceChildren(_self:GeometryInfo,children:Array<Layoutable>,_constraint:ConstraintSizeOptions):void{
    children[0].layout({x:0,y:0});
  }
  build(){
    // 高度以测量时给的为准；写上 previous 只为标题栏变高变矮后重新量一次，否则从窄栏进到宽屏会多留一块空白。
    Column(){this.body()}.width('100%').height(this.reserve&&this.previous>0?this.previous:undefined)
  }
}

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
  @Prop settingsTitleBottom:number=11;
  @StorageProp('pangWindowUnitRatio51') private unitRatio:number=1;
  @Prop chevronBack:boolean=true;
  @Prop capLargeHeading:boolean=false;
  titleLength?: (base:number,scale:number)=>string;
  @Prop toolbarTitleSize:number=0;
  @Prop compactTitle: boolean = false;
  @Prop fixedTitle: boolean = false;
  @Prop largeTitleLineHeight:Resource|undefined=undefined;
  @Prop tightTitle:boolean=false;
  @Prop headlineAfterTitle:boolean=false;
  @Prop tightTitleTop:number=0;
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
  onRefresh?:()=>Promise<void>;
  @Prop refreshEnabled:boolean=false;
  private pull:PullRefreshGesture=new PullRefreshGesture();
  private generation:number=0;
  private pullTimer:number=-1;
  @State private progress:number=0;
  @State private refreshing:boolean=false;
  private trackPull(event:TouchEvent):void{
    if(!this.onRefresh)return;
    if(event.type===TouchType.Cancel||!this.refreshEnabled||event.touches.length>1){
      this.pull.release(true);this.progress=0;return;
    }
    if(event.type===TouchType.Up){
      const run=this.pull.release(false);
      this.getUIContext().animateTo({duration:180,curve:Curve.EaseOut},()=>{this.progress=0;});
      if(run)void this.refreshList(this.onRefresh);
      return;
    }
    if(!event.touches.length)return;
    const y=event.touches[0].windowY;
    if(event.type===TouchType.Down)this.pull.start(y);
    else if(event.type===TouchType.Move){
      if(this.pull.move(y,this.scroller.currentOffset().yOffset<=0))EtaHaptics.perform(EtaHaptic.TextHandleMove);
      this.progress=Math.min(1.4,this.pull.progress);
    }
  }
  private async refreshList(refresh:()=>Promise<void>):Promise<void>{
    const generation=++this.generation;
    this.pullTimer=setTimeout(()=>{if(this.generation===generation)this.refreshing=true;},300);
    try{await refresh();}finally{
      if(this.generation===generation){
        clearTimeout(this.pullTimer);
        this.pull.finished();
        this.refreshing=false;
      }
    }
  }
  private shown():number{return this.refreshing?1:Math.min(1,this.progress*1.6);}
  @Builder private pullIndicator(){
    if(this.refreshing||this.progress>0){
      Stack(){StatusRing({diameter:24,announce:false})}.width(40).height(40)
        .opacity(this.shown()).scale({x:0.7+0.3*this.shown(),y:0.7+0.3*this.shown()})
        .translate({y:this.barHeight+(this.refreshing?1:Math.min(1,this.progress))*20-8})
        .id('eta-pull-refresh').hitTestBehavior(HitTestMode.None)
        .accessibilityText($r('app.string.pull_to_refresh'))
    }
  }
  aboutToDisappear(): void {
    this.edgeHaptic.reset();this.generation++;clearTimeout(this.pullTimer);this.pull.finished();this.pull.release(true);
  }
  private inset:ExpandedHeaderInset=new ExpandedHeaderInset();
  @Consume('pangDetailWidthVp') private detailWidthVp:number=0;
  @Consume('pangViewportVp') private windowWidth:number=0;
  aboutToAppear():void{
    // The page root API requires 24. The workspace pane is available on
    // API 20 too, and may be narrower than a split window.
    this.widthVp=this.windowWidth;
    this.viewportHeight=AppStorage.get<number>('pangWindowHeight49')||0;
    try{
      const ui=this.getUIContext();
      const pane=ui.getFrameNodeById('pang-workspace-detail')?.getMeasuredSize();
      if(pane&&pane.width>0&&pane.height>0){
        this.widthVp=ui.px2vp(pane.width);
        this.viewportHeight=ui.px2vp(pane.height);
      }
    }catch(_){/* A detached pane will supply its dimensions on layout. */}
    if(this.detailWidthVp>0)this.widthVp=this.detailWidthVp;
  }
  @State private widthVp: number = S.Dp0;
  @State private barHeight: number = S.Dp0;
  @State private scrollOffset: number = S.Dp0;
  @Builder private back() { MiuixBackButton({ chevron:this.chevronBack||this.headlineAfterTitle,onAction: this.onBack })
      .margin({left:expandedBackMargin(this.unitRatio)}).translate({y:-2})
  }
  @Builder private topBar() {
    Column() {
      Blank().height(this.topInset)
      AdaptiveTopAppBar({ headingSize:this.titleLength,fixedTitle:this.fixedTitle,title: this.title,largeTitleLineHeight:this.largeTitleLineHeight,toolbarTitleSize:this.toolbarTitleSize,capLargeHeading:this.capLargeHeading, settingsInsets: this.settingsInsets,settingsTitleBottom:this.settingsTitleBottom, tightTitle:this.tightTitle,tightTitleTop:this.tightTitleTop,tightTitleBottom:this.tightTitleBottom, headlineAfterTitle:this.headlineAfterTitle, wide: this.widthVp >= P.WideScreenMinWidth || this.windowWidth >= P.WideScreenMinWidth,
        compact: this.compactTitle || isShortPageWindow(this.viewportHeight), scrollOffset: this.fixedTitle?0:this.scrollOffset, largeTitleHorizontalPadding: this.largeTitleHorizontalPadding,
        navigationIcon: () => { this.back(); }, actions: () => { this.actions(); } })
      this.fixedHeader()
    }.width('100%').onAreaChange((_old, area) => {
      const height = Number(area.height);
      // Keep the expanded inset while moving. Feeding a collapsing bar's
      // height back into Scroll shrinks its range and cancels short swipes.
      if (this.scrollOffset === S.Dp0 && Number.isFinite(height) && height !== this.barHeight) this.barHeight = height;
    })
  }
  @Builder private backdrop(){
    TopBarBackdrop({ pageKind:'grouped', isEnabled: this.blurEnabled, progressive: this.progressiveBlur, progressiveContentReady: this.barHeight > S.Dp0 && this.viewportHeight > S.Dp0, content: () => { this.topBar(); } })
  }
  build() {
    Stack({ alignContent: Alignment.Top }) {
      ScaffoldHeaderMeasure({inset:this.inset,scrollOffset:this.scrollOffset,body:()=>{this.backdrop();}})
      Scroll(this.scroller) {
        Column() {
          ScaffoldHeaderMeasure({inset:this.inset,reserve:true,previous:this.barHeight})
          this.content()
          MiuixPageBottomSpacer({ bottomInset: this.bottomInset })
        }.width('100%').padding({
          left: Math.max(S.Dp0, (this.widthVp - P.MaxPageContentWidth) / 2) + this.leftInset,
          right: Math.max(S.Dp0, (this.widthVp - P.MaxPageContentWidth) / 2) + this.rightInset })
      }.zIndex(-1).width('100%').height('100%').align(this.alignContentTop?Alignment.Top:Alignment.Center).scrollBar(BarState.Auto).edgeEffect(EdgeEffect.Spring, { alwaysEnabled: true })
        .linearGradientBlur(this.blurEnabled && this.progressiveBlur ? B.ProgressiveTopBarBlurRadius : S.Dp0, this.gradient())
        .onTouch((event:TouchEvent)=>{if(this.onRefresh)this.trackPull(event);})
        .onDidScroll((_x, y, state) => {
          this.scrollOffset = Math.max(S.Dp0, this.scroller.currentOffset().yOffset);
          if (this.edgeHaptic.update(y, this.scrollOffset, this.scroller.isAtEnd(), state === ScrollState.Fling)) EtaHaptics.perform(EtaHaptic.TextHandleMove);
        })
      if(this.onRefresh){this.pullIndicator()}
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
