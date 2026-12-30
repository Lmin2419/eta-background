// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaDropdownPreference.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { UIContext } from '@kit.ArkUI';
import {homeTextLength,scaledTextLength} from '../../../core/pang/shell/homeType50';
import { choiceLetterSpacing, choiceUnitSpacing, measurePreferenceRow, measuredChoiceMenu, settingsMenuWidth } from '../../../core/eta/etaPreferenceRowLayout';
import { EtaPreferenceDefaults as P, EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EmptyEtaSlot } from './EtaCard';
import { EtaPreferenceRow } from './EtaPreferenceRow';

export function dropdownTextScale(ui:UIContext):number {
  try{
    const scale=ui.px2vp(ui.fp2px(16))/16;
    return Number.isFinite(scale)&&scale>0?scale:1;
  }catch(_){return 1;}
}

export class EtaDropdownItem {
  id: string;
  label: ResourceStr;
  menuLabel?: ResourceStr;
  valuePrefix: ResourceStr = '';
  valueSuffix: ResourceStr = '';
  isEnabled: boolean = true;
  onAction: () => void;
  constructor(id: string, label: ResourceStr, onAction: () => void = () => {}) {
    this.id = id; this.label = label; this.onAction = onAction;
  }
}
@Component
export struct EtaDropdownPreference {
  @Prop controlId: string = '';
  @Prop title: ResourceStr = '';
  @Prop summary: ResourceStr = '';
  @Prop @Watch('availabilityChanged') isEnabled: boolean = true;
  @Prop @Watch('availabilityChanged') items: EtaDropdownItem[] = [];
  @Prop selectedIndex: number = -1;
  @Prop hasLeading: boolean = false;
  @Prop hasBottom: boolean = false;
  @Prop separateValue: boolean = false;
  // The bar editor places the selection under the title at large font sizes.
  @Prop stackedTextScale:number=1;
  @Prop singleLineValue: boolean = false;
  // Custom title content includes the current value and the trailing glyph.
  // Keep the original menu owner, selected item, haptics and dismissal logic.
  @Prop hasCustomTitle: boolean = false;
  @BuilderParam titleAction: () => void = EmptyEtaSlot;
// ArkUI bindMenu is window-managed in both cases; Eta selection/dismissal semantics are preserved.
  @Prop useWindow: boolean = true;
  @BuilderParam bottomAction: () => void = EmptyEtaSlot;
  @BuilderParam startAction: () => void = EmptyEtaSlot;
  onSelectedIndexChange: (index: number) => void = () => {};
  @State private expanded: boolean = false;
  @Prop settingsScale:number=0;
  @Prop reserveChoiceSpace: boolean = false;
  @State private rowWidth: number = 0;

  private reservedMenu():number{
    if(!this.reserveChoiceSpace||this.settingsScale<=0||this.settingsScale>1.3||!this.rowWidth)return 0;
    try{
      const ui=this.getUIContext();
      const size=ui.getMeasureUtils().measureTextSize({textContent:this.title,fontSize:homeTextLength(17,17,this.settingsScale)});
      const titleWidth=ui.px2vp(Number(size.width));
      return measuredChoiceMenu(this.rowWidth,this.hasLeading,titleWidth);
    }catch(_){return 0;}
  }
  private menuWidth():number{
    return this.reservedMenu()||settingsMenuWidth(this.rowWidth);
  }
  private valueSpacing():number{
    const menu=this.reservedMenu();
    if(!menu||!this.items[this.selectedIndex])return 0;
    const ui=this.getUIContext();
    const size=ui.getMeasureUtils().measureTextSize({textContent:this.items[this.selectedIndex].label,fontSize:'15fp'});
    return choiceLetterSpacing(menu-S.Dp22-S.Dp6,ui.px2vp(Number(size.width)),ui.px2vp(ui.fp2px(15)));
  }
  private inlineSpacing():number{
    return choiceUnitSpacing(this.rowWidth>0?this.menuWidth():0,this.settingsScale,this.reserveChoiceSpace);
  }
  // Short, fixed choice lists can reserve space for all of their localized values.
  // Measure the text directly so other options never enter the reader tree.
  private choiceSize(): ConstraintSizeOptions {
    if (!this.reserveChoiceSpace || !this.rowWidth) return {};
    const layout = measurePreferenceRow(this.rowWidth - 2 * P.SidePadding, this.hasLeading ? P.IconSize : null, true);
    const width = this.settingsScale>0 ? this.menuWidth()-S.Dp22-S.Dp6 :
      layout.actionMaxWidth - S.Dp8 - S.Dp10;
    if (width <= 0) return {};
    // An unavailable window or an incomplete font result must not collapse
    // the visible value and the arrow. Let the text lay itself out this frame.
    try {
      const ui = this.getUIContext();
      let height = 0;
      let widest = 0;
      for (const item of this.items) {
        const size = ui.getMeasureUtils().measureTextSize({ textContent: item.label,
          fontSize: (this.settingsScale>0?15:F.Body2) + 'fp', constraintWidth: width + 'vp' });
        // Hold the title column steady too. Reflowing the title can move
        // the following rows even when the value itself keeps its height.
        const span = ui.px2vp(Number(size.width));
        if (Number.isFinite(span)) widest = Math.max(widest, span);
        const value = ui.px2vp(Number(size.height));
        if (Number.isFinite(value)) height = Math.max(height, value);
      }
      if(this.settingsScale>0)return {minWidth:Math.min(width,Math.ceil(widest)),maxWidth:width};
      return { minWidth: Math.min(width, Math.ceil(widest)), minHeight: Math.ceil(height) };
    } catch (_) { return {maxWidth:width}; }
  }

  private availabilityChanged(): void {
    if (!this.isEnabled || this.items.length === 0) this.expanded = false;
  }
  private actionColor(): ResourceColor {
    return this.isEnabled && this.items.length > 0 ? $r('app.color.miuix_on_surface_variant_actions') : $r('app.color.miuix_disabled_on_surface');
  }
  // An ArkUI Builder parameter would retain the first item when selectedIndex changes.
  @Builder private measuredValue() {
    Row() {
      if (this.items[this.selectedIndex].valuePrefix) {
        Text(this.items[this.selectedIndex].valuePrefix).fontSize(this.settingsScale>0?homeTextLength(15,15,this.settingsScale):F.Body2).fontColor(this.actionColor()).flexShrink(1)
      }
      Text(this.items[this.selectedIndex].label).id(this.controlId?this.controlId+'-value':'').fontSize(this.settingsScale>0?homeTextLength(15,15,this.settingsScale):F.Body2).fontColor(this.actionColor())
        .margin({left:this.inlineSpacing(),right:this.inlineSpacing()})
      if (this.items[this.selectedIndex].valueSuffix) {
        Text(this.items[this.selectedIndex].valueSuffix).fontSize(this.settingsScale>0?homeTextLength(15,15,this.settingsScale):F.Body2).fontColor(this.actionColor()).flexShrink(1)
      }
    }.flexShrink(1).accessibilityGroup(true)
  }
  // EtaDropdownPreference.kt keeps the current value in the trailing column
  // at regular sizes and gives it the full detail width above 1.3x.
  @Builder private settingsValue() {
    if(this.selectedIndex>=0&&this.selectedIndex<this.items.length){
      if(this.items[this.selectedIndex].valuePrefix||this.items[this.selectedIndex].valueSuffix){
        this.measuredValue()
      }else if(this.settingsScale>1.3){
        Text(this.items[this.selectedIndex].label).id(this.controlId+'-value').width('100%')
          .fontSize(homeTextLength(15,15,this.settingsScale)).lineHeight(homeTextLength(20,15,this.settingsScale))
          .fontColor(this.actionColor())
      }else{
        Text(this.items[this.selectedIndex].label).id(this.controlId+'-value')
          .fontSize(15).letterSpacing(this.valueSpacing()).fontColor(this.actionColor()).textAlign(TextAlign.End).flexShrink(1)
          .constraintSize(this.choiceSize()).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      }
    }
  }
  @Builder private settingsActions(){
    // Keep the arrow inside the trailing column when a translated label is
    // wider than the remaining space. The large-font value is already below.
    Row({space:S.Dp22}){
      if(this.settingsScale<=1.3){
        Row(){this.settingsValue()}.layoutWeight(1).justifyContent(FlexAlign.End)
      }
      Image($r('app.media.ic_miuix_basic_arrow_up_down')).width(S.Dp6).height(S.Dp14)
        .id(this.controlId?this.controlId+'-indicator':'')
        .fillColor(this.actionColor()).accessibilityLevel('no').flexShrink(0)
    }.width(this.settingsScale>1.3?S.Dp6:this.rowWidth>0?this.menuWidth():'38%')
  }
  @Builder private selectedLabel() {
    Row({ space: S.Dp8 }) {
      if (this.selectedIndex >= 0 && this.selectedIndex < this.items.length) {
        if (this.items[this.selectedIndex].valuePrefix || this.items[this.selectedIndex].valueSuffix) {
          this.measuredValue()
        } else if (this.singleLineValue) {
          Text(this.items[this.selectedIndex].label).id(this.controlId?this.controlId+'-value':'')
            .fontSize(F.Body2).fontColor(this.actionColor()).textAlign(TextAlign.End).flexShrink(1)
            .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        }else{
          Text(this.items[this.selectedIndex].label).id(this.controlId?this.controlId+'-value':'').fontSize(F.Body2).fontColor(this.actionColor()).textAlign(TextAlign.End).flexShrink(1)
            .constraintSize(this.choiceSize())
        }
      }
      Image($r('app.media.ic_miuix_basic_arrow_up_down')).width(S.Dp10).height(S.Dp16)
        .fillColor(this.actionColor()).accessibilityLevel('no').flexShrink(0)
    }
  }
  @Builder private choices() {
    Menu() {
      ForEach(this.items, (item: EtaDropdownItem, index: number) => {
        MenuItem({ content: item.menuLabel??item.label }).id(this.controlId?this.controlId+'-'+item.id:'').selected(index === this.selectedIndex).enabled(item.isEnabled)
          .onClick(() => {
            if (!this.isEnabled || !item.isEnabled) return;
            this.expanded = false;
            this.onSelectedIndexChange(index);
            item.onAction();
          })
      }, (item: EtaDropdownItem) => item.id)
    }
  }
  @Builder private valueBelow(){
    if(this.separateValue){this.selectedLabel()}
    if(this.settingsScale>1.3){
      Column(){this.settingsValue()}.width('100%').alignItems(HorizontalAlign.Start).padding({left:this.hasLeading?P.IconSize+P.IconTextGap:0,top:2})
    }
    if(this.hasBottom){this.bottomAction()}
  }
  @Builder private valueTrailing(){
    if(this.settingsScale>0){this.settingsActions()}else{this.selectedLabel()}
  }
  @Builder private accessibleSlot(){
    Column(){
      Row({space:S.Dp8}){
        Text(this.title).fontSize(homeTextLength(17,17,this.stackedTextScale))
          .fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        Image($r('app.media.ic_miuix_basic_arrow_up_down')).width(S.Dp10).height(S.Dp16)
          .fillColor(this.actionColor()).accessibilityLevel('no')
      }.width('100%')
      if(this.selectedIndex>=0&&this.selectedIndex<this.items.length){
        Text(this.items[this.selectedIndex].label).id(this.controlId+'-value')
          .fontSize(scaledTextLength(15,15,this.stackedTextScale,26.75)).fontColor(this.actionColor()).width('100%')
      }
    }.width('100%').padding({left:16,right:16,top:13,bottom:13})
      .constraintSize({minHeight:48}).enabled(this.isEnabled&&this.items.length>0).id(this.controlId)
      .accessibilityGroup(true)
      .onClick(()=>{this.expanded=!this.expanded;if(this.expanded)EtaHaptics.perform(EtaHaptic.ContextClick);})
      .bindMenu(this.expanded,this.choices,{onDisappear:()=>{this.expanded=false;}})
  }
  build() {
    if(this.stackedTextScale>=1.5){
      this.accessibleSlot()
    }else{
      EtaPreferenceRow({ controlId: this.controlId, title: this.title, summary: this.summary,
        isEnabled: this.isEnabled && this.items.length > 0, holding: this.expanded,
        hasLeading: this.hasLeading, startAction: () => { this.startAction(); },
        hasCustomTitle: this.hasCustomTitle, titleAction: () => { this.titleAction(); },
        hasActions: !this.separateValue && !this.hasCustomTitle, settingsMenu:this.settingsScale>0,measuredMenu:this.reservedMenu(),
        hasBottom: this.hasBottom || this.separateValue || (!this.hasCustomTitle && this.settingsScale>1.3),
        bottomAction: () => { this.valueBelow(); }, endActions: () => { this.valueTrailing(); },
        onAction: () => { this.expanded = !this.expanded; if (this.expanded) EtaHaptics.perform(EtaHaptic.ContextClick); } })
        .onAreaChange((_old, area) => {
          if (!this.reserveChoiceSpace && !(this.settingsScale>0 && this.settingsScale<=1.3)) return;
          const width = Number(area.width);
          if (Number.isFinite(width) && width !== this.rowWidth) this.rowWidth = width;
        })
        .bindMenu(this.expanded, this.choices, { onDisappear: () => { this.expanded = false; } })
    }
  }
}

@Component
export struct EtaWindowSpinnerPreference {
  @Prop title: ResourceStr = '';
  @Prop summary: ResourceStr = '';
  @Prop isEnabled: boolean = true;
  @Prop items: EtaDropdownItem[] = [];
  @Prop selectedIndex: number = -1;
  @Prop hasLeading: boolean = false;
  @BuilderParam startAction: () => void = EmptyEtaSlot;
  onSelectedIndexChange: (index: number) => void = () => {};
  build() {
    EtaDropdownPreference({ title: this.title, summary: this.summary, isEnabled: this.isEnabled, items: this.items,
      selectedIndex: this.selectedIndex, hasLeading: this.hasLeading, startAction: () => { this.startAction(); },
      useWindow: true, onSelectedIndexChange: this.onSelectedIndexChange })
  }
}

@Component
export struct EtaOverlayDropdownPreference {
  @Prop settingsScale:number=0;
  @Prop reserveChoiceSpace: boolean = false;
  @Prop singleLineValue: boolean = false;
  @Prop controlId: string = '';
  @Prop title: ResourceStr = '';
  @Prop summary: ResourceStr = '';
  @Prop isEnabled: boolean = true;
  @Prop items: EtaDropdownItem[] = [];
  @Prop selectedIndex: number = -1;
  @Prop hasLeading: boolean = false;
  @BuilderParam startAction: () => void = EmptyEtaSlot;
  onSelectedIndexChange: (index: number) => void = () => {};
  build() {
    EtaDropdownPreference({ controlId: this.controlId, title: this.title, summary: this.summary, isEnabled: this.isEnabled, items: this.items,
      selectedIndex: this.selectedIndex, hasLeading: this.hasLeading, startAction: () => { this.startAction(); },
      useWindow: false,settingsScale:this.settingsScale, singleLineValue:this.singleLineValue, reserveChoiceSpace: this.reserveChoiceSpace, onSelectedIndexChange: this.onSelectedIndexChange })
  }
}
