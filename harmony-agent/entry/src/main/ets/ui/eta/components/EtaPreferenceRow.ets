// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaPreferenceRow.kt @ 3b1794d.
// PANG changes from ui/components/EtaPreferenceStyle.kt and EtaPreferenceRow.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaPreferenceDefaults as P, EtaComponentSizes as S, EtaComponentBehavior as B, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { homeTextLength, scaledTextLength, summaryLineGap, summaryTitleOffset } from '../../../core/pang/shell/homeType50';
import { toolRowSpacing,toolMenuHeadingOffset, ToolRowSpacing } from '../../../core/pang/tools/toolSettingsType';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { preferenceActionBounds, PreferenceActionBounds } from '../../../core/eta/etaPreferenceRowLayout';
import { EmptyEtaSlot } from './EtaCard';

// A recognizer with an empty action can still win against the row's tap,
// e.g. while the host is rendering another window. Register long press
// only for rows with an action, such as removing a model provider.
class PreferenceLongPress implements GestureModifier {
  private action: (() => void) | undefined;
  constructor(action: (() => void) | undefined) { this.action = action; }

  applyGesture(event: UIGestureEvent): void {
    event.removeGestureByTag('pang-preference-long-press');
    if (this.action) {
      event.addGesture(new LongPressGestureHandler().tag('pang-preference-long-press').onAction(() => { this.action?.(); }));
    }
  }
}

@Component
export struct EtaPreferenceRow {
  @Consume('pangSettingsRows49') private settings:boolean=false;
  @Consume('etaSummaryTitleLine200') private summaryTitleLine:number=43;
  private titleLine():number{return this.hasLeading&&this.summary!==''?this.summaryTitleLine:43;}
  @Consume('pangToolRows') private toolRows:boolean=false;
  @Prop hasSwitch:boolean=false;
  @Prop settingsMenu:boolean=false;
  @Prop measuredMenu:number=0;
  private settingsScale():number{
    const ui=this.getUIContext();
    return ui.px2vp(ui.fp2px(16))/16;
  }
  // SettingsScreen.kt @ bc970716. These are minimums so wrapping and large type remain unconstrained.
  // The service card and server list in McpServersScreen use the full two-line row.
  private fullSummary():boolean{
    return this.settings&&this.summary!==''&&(this.hasBottom||!this.hasLeading);
  }
  private spacing():ToolRowSpacing{
    const full=this.fullSummary();
    const stacked=this.settingsMenu&&this.hasBottom;
    if(this.settings&&this.toolRows)return toolRowSpacing(this.settingsScale(),full,this.summary!=='',stacked);
    return {top:this.settings&&!full?10:S.Dp12,bottom:stacked?0:this.settings?10:S.Dp12,summaryGap:full?4:2};
  }
  private minimumHeight():number{
    if(!this.settings)return P.RowMinHeight;
    if(this.summary!=='')return this.hasSwitch||this.fullSummary()?66:64;
    return this.hasSwitch?51:48;
  }
  @Prop controlId: string = '';
  @Prop title: ResourceStr = '';
  @Prop summary: ResourceStr = '';
  @Prop isEnabled: boolean = true;
  @Prop holding: boolean = false;
  @Prop hasLeading: boolean = false;
  @Prop hasActions: boolean = false;
  @Prop hasBottom: boolean = false;
  @Prop hasCustomTitle: boolean = false;
  @BuilderParam startAction: () => void = EmptyEtaSlot;
  @BuilderParam endActions: () => void = EmptyEtaSlot;
  @BuilderParam bottomAction: () => void = EmptyEtaSlot;
  @BuilderParam titleAction: () => void = EmptyEtaSlot;
  onAction: () => void = () => {};
  onLongClick: (() => void) | undefined = undefined;
  @State private leadingWidth: number = S.Dp0;
  @State private availableWidth: number = -1;
  private actionBounds():PreferenceActionBounds{
    return preferenceActionBounds(this.availableWidth<0?null:this.availableWidth,this.hasLeading?this.leadingWidth:null,this.settingsMenu,this.measuredMenu);
  }
  @State private pressed: boolean = false;

  build() {
    Column() {
      Row() {
        if (this.hasLeading) {
          Row() { this.startAction() }.margin({ right: P.IconTextGap })
            .onAreaChange((_old, area) => {
              const width = Number(area.width);
              if (Number.isFinite(width) && width !== this.leadingWidth) this.leadingWidth = width;
            })
        }
        Column() {
          if (this.hasCustomTitle) { this.titleAction() }
          else if(this.settings){
            Text(this.title).width('100%').fontSize(homeTextLength(T.RowTitle,T.RowTitle,this.settingsScale()))
              .lineHeight(scaledTextLength(T.RowTitleLineHeight,T.RowTitleLineHeight,this.settingsScale(),this.titleLine()))
              .offset({y:summaryTitleOffset(this.titleLine(),this.settingsScale())})
              .fontColor(this.isEnabled ? $r('app.color.miuix_on_background') : $r('app.color.miuix_disabled_on_secondary_variant'))
            if(this.summary!==''){
              Text(this.summary).width('100%').fontSize(homeTextLength(T.Footnote,T.Footnote,this.settingsScale()))
                .lineHeight(scaledTextLength(T.FootnoteLineHeight,T.FootnoteLineHeight,this.settingsScale(),35))
                .margin({top:this.spacing().summaryGap+summaryLineGap(this.titleLine(),this.settingsScale())})
                .fontColor(this.isEnabled ? $r('app.color.miuix_on_surface_variant_summary') : $r('app.color.miuix_disabled_on_secondary_variant'))
            }
          }else{
            Text(this.title).width('100%').fontSize(F.Body1).fontWeight(FontWeight.Medium)
              .fontColor(this.isEnabled ? $r('app.color.miuix_on_background') : $r('app.color.miuix_disabled_on_secondary_variant'))
            if(this.summary!==''){
              Text(this.summary).width('100%').fontSize(F.Body2)
                .fontColor(this.isEnabled ? $r('app.color.miuix_on_surface_variant_summary') : $r('app.color.miuix_disabled_on_secondary_variant'))
            }
          }
        }.layoutWeight(1).alignItems(HorizontalAlign.Start)
        if (this.hasActions) {
          Row() { this.endActions() }.margin({ left: this.actionBounds().gap })
            .constraintSize({ maxWidth: this.actionBounds().maxWidth })
        }
      }.width('100%').constraintSize({ minHeight: this.minimumHeight() })
        .padding({ left: P.SidePadding, right: P.SidePadding, top:this.spacing().top, bottom:this.spacing().bottom })
        .translate({y:this.settings&&this.toolRows&&this.settingsMenu&&this.hasBottom?toolMenuHeadingOffset(this.settingsScale()):0})
        .onAreaChange((_old, area) => {
          const width = Math.max(0,Number(area.width) - P.SidePadding - P.SidePadding);
          if (Number.isFinite(width) && width !== this.availableWidth) this.availableWidth = width;
        })
      if (this.hasBottom) {
        Column() { this.bottomAction() }.width('100%')
          .padding({ left: P.SidePadding, right: P.SidePadding, bottom: S.Dp12 })
      }
    }.width('100%')
      .backgroundColor(this.holding || this.pressed ? $r('app.color.eta_preference_held') : $r('app.color.eta_transparent'))
      .enabled(this.isEnabled).id(this.controlId)
      .onTouch((event: TouchEvent) => {
        if (event.type === TouchType.Down) this.pressed = true;
        else if (event.type === TouchType.Up || event.type === TouchType.Cancel) this.pressed = false;
      })
      .onClick(() => { if (this.isEnabled) this.onAction(); })
      .gestureModifier(new PreferenceLongPress(this.isEnabled ? this.onLongClick : undefined))
  }
}
@Component
export struct EtaPreference {
  @Prop title: ResourceStr = '';
  @Prop summary: ResourceStr = '';
  @Prop isEnabled: boolean = true;
  @Prop hasLeading: boolean = false;
  @Prop hasBottom: boolean = false;
  @BuilderParam startAction: () => void = EmptyEtaSlot;
  @BuilderParam bottomAction: () => void = EmptyEtaSlot;
  onAction: () => void = () => {};
  onLongClick: (() => void) | undefined = undefined;
  build() {
    EtaPreferenceRow({ title: this.title, summary: this.summary, isEnabled: this.isEnabled,
      hasLeading: this.hasLeading, hasBottom: this.hasBottom,
      startAction: () => { this.startAction(); }, bottomAction: () => { this.bottomAction(); },
      onAction: this.onAction, onLongClick: this.onLongClick })
  }
}
@Component
export struct EtaArrowPreference {
  @Consume('pangSettingsRows49') private settings:boolean=false;
  @Prop controlId: string = '';
  @Prop title: ResourceStr = '';
  @Prop summary: ResourceStr = '';
  @Prop isEnabled: boolean = true;
  @Prop holding: boolean = false;
  @Prop hasLeading: boolean = false;
  @Prop hasEndActions: boolean = false;
  @Prop hasBottom: boolean = false;
  @BuilderParam startAction: () => void = EmptyEtaSlot;
  @BuilderParam endActions: () => void = EmptyEtaSlot;
  @BuilderParam bottomAction: () => void = EmptyEtaSlot;
  onAction: () => void = () => {};
  @Builder
  private trailing() {
    Row({ space: S.Dp8 }) {
      if (this.hasEndActions) { this.endActions() }
      if (this.settings) {
        // EtaPreferenceRow.kt reserves the spacer even without an end action.
        // The 7dp adjustment affects the glyph only, never the text or touch area.
        Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20)
          .margin({left:this.hasEndActions?0:S.Dp8}).offset({x:7})
          .fillColor(this.isEnabled?$r('app.color.pang_text_tertiary'):$r('app.color.miuix_disabled_on_surface'))
          .matchTextDirection(true).accessibilityLevel('no')
      } else {
        Image($r('app.media.ic_miuix_basic_arrow_right')).width(S.Dp8).height(S.Dp14)
          .fillColor(this.isEnabled ? $r('app.color.eta_preference_arrow') : $r('app.color.miuix_disabled_on_surface')).matchTextDirection(true).accessibilityLevel('no')
      }
    }
  }
  build() {
    EtaPreferenceRow({ controlId: this.controlId, title: this.title, summary: this.summary, isEnabled: this.isEnabled, holding: this.holding,
      hasLeading: this.hasLeading, hasBottom: this.hasBottom, hasActions: true,
      startAction: () => { this.startAction(); }, bottomAction: () => { this.bottomAction(); }, endActions: () => { this.trailing(); }, onAction: this.onAction })
  }
}
