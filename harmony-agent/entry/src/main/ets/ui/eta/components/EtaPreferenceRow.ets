// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaPreferenceRow.kt @ 3b1794d.
// PANG changes from ui/components/EtaPreferenceStyle.kt and EtaPreferenceRow.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaPreferenceDefaults as P, EtaComponentSizes as S, EtaComponentBehavior as B } from '../../../core/eta/tokens';
import { PangTypography as T, PangSpacing as G } from '../../../core/eta/pangTokens';
import { measurePreferenceRow } from '../../../core/eta/etaPreferenceRowLayout';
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
  @State private availableWidth: number = S.Dp0;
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
          else {
            Text(this.title).width('100%').fontSize(T.RowTitle)
              .fontWeight(FontWeight.Normal)
              .lineHeight(T.RowTitleLineHeight + 'fp')
              .fontColor(this.isEnabled ? $r('app.color.miuix_on_background') : $r('app.color.miuix_disabled_on_secondary_variant'))
          }
          if (!this.hasCustomTitle && this.summary !== '') {
            Text(this.summary).width('100%').fontSize(T.Footnote)
              .lineHeight(T.FootnoteLineHeight + 'fp')
              .margin({ top: G.Xxs })
              .fontColor(this.isEnabled ? $r('app.color.miuix_on_surface_variant_summary') : $r('app.color.miuix_disabled_on_secondary_variant'))
          }
        }.layoutWeight(1).alignItems(HorizontalAlign.Start)
        if (this.hasActions) {
          Row() { this.endActions() }.margin({ left: measurePreferenceRow(this.availableWidth, this.hasLeading ? this.leadingWidth : null, true).actionGap })
            .constraintSize({ maxWidth: measurePreferenceRow(this.availableWidth, this.hasLeading ? this.leadingWidth : null, true).actionMaxWidth })
        }
      }.width('100%').constraintSize({ minHeight: G.MinTouchTarget })
        .padding({ left: P.SidePadding, right: P.SidePadding, top: S.Dp10,
          bottom: S.Dp10 })
        .onAreaChange((_old, area) => {
          const width = Number(area.width) - P.SidePadding - P.SidePadding;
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
      Image($r('app.media.ic_miuix_basic_arrow_right')).width(S.Dp8).height(S.Dp14)
        .fillColor(this.isEnabled ? $r('app.color.eta_preference_arrow') : $r('app.color.miuix_disabled_on_surface')).matchTextDirection(true).accessibilityLevel('no')
    }
  }
  build() {
    EtaPreferenceRow({ controlId: this.controlId, title: this.title, summary: this.summary, isEnabled: this.isEnabled, holding: this.holding,
      hasLeading: this.hasLeading, hasBottom: this.hasBottom, hasActions: true,
      startAction: () => { this.startAction(); }, bottomAction: () => { this.bottomAction(); }, endActions: () => { this.trailing(); }, onAction: this.onAction })
  }
}
