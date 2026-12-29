// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaControls.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSpacing as G } from '../../../core/eta/pangTokens';
import { EtaControlDefaults as C, MiuixButtonDefaults as B, MiuixFontSizes as F } from '../../../core/eta/tokens';

import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';

@Component
export struct EtaTextButton {
  @Prop controlId: string = '';
  @Consume('etaPreferenceTheme') preferenceTheme: boolean = false;
  @Prop text: ResourceStr = '';
  @Prop isEnabled: boolean = true;
  @Prop primary: boolean = false;
  @Prop destructive: boolean = false;
  /** 撑满一整行；默认按文字宽度。 */
  @Prop fill: boolean = false;
  onAction: () => void = () => {};
  private containerColor(): ResourceColor {
    if (!this.isEnabled) return this.primary ? $r('app.color.miuix_disabled_primary_button') : $r('app.color.miuix_disabled_secondary_variant');
    return this.destructive ? $r('app.color.miuix_error') : this.primary ? (this.preferenceTheme ? $r('app.color.eta_settings_primary') : $r('app.color.miuix_primary')) : $r('app.color.miuix_secondary_variant');
  }
  private foreground(): ResourceColor {
    if (!this.isEnabled) return this.primary ? $r('app.color.miuix_disabled_on_primary_button') : $r('app.color.miuix_disabled_on_secondary_variant');
    return this.destructive ? $r('app.color.miuix_on_error') : this.primary ? $r('app.color.miuix_on_primary') : $r('app.color.miuix_on_secondary_variant');
  }
  build() {
    Button({ type: ButtonType.Normal }) {
      Text(this.text).fontSize(F.Button).fontColor(this.foreground()).textAlign(TextAlign.Center)
    }.constraintSize({ minWidth: Math.max(B.MinWidth, G.MinTouchTarget), minHeight: Math.max(C.ButtonMinHeight, G.MinTouchTarget) }).borderRadius(C.ButtonCornerRadius)
      .padding({ left: C.ButtonPadding.horizontal, right: C.ButtonPadding.horizontal,
        top: C.ButtonPadding.vertical, bottom: C.ButtonPadding.vertical })
      .backgroundColor(this.containerColor()).enabled(this.isEnabled)
      .width(this.fill ? '100%' : undefined).id(this.controlId)
      .onClick(() => { if (this.isEnabled) { this.onAction(); } })
  }
}
@Component
export struct EtaSwitch {
  @Consume('etaPreferenceTheme') preferenceTheme: boolean = false;
  @Prop checked: boolean = false;
  @Prop isEnabled: boolean = true;
  onCheckedChange: (checked: boolean) => void = () => {};
  @Consume('pangSettingsRows49') private settings:boolean=false;
  build() {
    if(this.settings){
      // ArkUI adds seven vp above and below the native switch unless an explicit margin is set.
      Toggle({type:ToggleType.Switch,isOn:this.checked}).width(48).height(28).margin({top:0,bottom:0,left:0,right:1.5})
        .responseRegion({x:0,y:-10,width:48,height:48}).enabled(this.isEnabled)
        .selectedColor($r('app.color.pang_success')).switchPointColor(Color.White)
        .backgroundColor($r('app.color.miuix_secondary_variant')).borderRadius(14)
        .onChange((next:boolean)=>{
          if(this.isEnabled&&next!==this.checked){
            this.onCheckedChange(next);EtaHaptics.perform(next?EtaHaptic.ToggleOn:EtaHaptic.ToggleOff);
          }
        })
    }else{
      Toggle({ type: ToggleType.Switch, isOn: this.checked })
        .width(C.SwitchWidth).height(C.SwitchHeight).enabled(this.isEnabled)
        // Keep the Android track at 44 x 24 inside its 52 vp preference row.
        .responseRegion({ x:(C.SwitchWidth-G.MinTouchTarget)/2, y:(C.SwitchHeight-G.MinTouchTarget)/2,
          width:G.MinTouchTarget, height:G.MinTouchTarget })
        .selectedColor((this.preferenceTheme ? $r('app.color.eta_settings_primary') : $r('app.color.miuix_primary'))).switchPointColor($r('app.color.miuix_on_primary'))
        .backgroundColor($r('app.color.miuix_secondary_variant')).borderRadius(C.SwitchHeight / 2)
        .onChange((checked: boolean) => { if (this.isEnabled && checked !== this.checked) { this.onCheckedChange(checked); EtaHaptics.perform(checked ? EtaHaptic.ToggleOn : EtaHaptic.ToggleOff); } })
    }
  }
}
