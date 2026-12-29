// Ported from ui/SettingsScreen.kt:821 and ui/components/EtaSymbols.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';

@Component
export struct HapticSetting49 {
  controller?:FoundationController;
  @Prop hapticOn:boolean=true;
  @Prop available:boolean=false;
  @Builder private icon(){
    EtaPreferenceIcon({optical:true,icon:$r('app.media.pang_symbol_vibration'),color:$r('app.color.pang49_tile_pink')})
  }
  @Prop fontRatio:number=1;
  private font(base:number,atDouble:number):number{
    const ratio=this.fontRatio;
    return base+(atDouble-base)*Math.max(0,Math.min(1,ratio-1));
  }
  private toggle(value:boolean):void{
    if(!this.controller||!this.available||value===this.hapticOn)return;
    void this.controller.updateAppearance({hapticsEnabled:value}).then(()=>{
      if(value&&this.controller?.ports.appearance?.snapshot().hapticsEnabled===true)EtaHaptics.perform(EtaHaptic.ToggleOn);
    });
  }
  build(){
    Row({space:16}){
      Column(){this.icon()}.margin({top:this.fontRatio>1.37?4:0,bottom:0,left:0,right:0})
      Column({space:this.fontRatio>1.37?4:6}){
        Text($r('app.string.settings_haptics_title')).fontSize(this.font(17,14.5)).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).width('100%')
        Text($r('app.string.layout_settings_haptics_summary')).fontSize(13)
          .fontColor($r('app.color.pang_text_secondary')).width('100%')
      }.layoutWeight(1)
      Toggle({type:ToggleType.Switch,isOn:this.hapticOn}).width(48).height(28).margin({top:this.fontRatio>1.37?4:0,bottom:0,left:0,right:0})
        .selectedColor($r('app.color.pang_success')).switchPointColor(Color.White)
        .accessibilityText($r('app.string.settings_haptics_title')).onChange((value:boolean)=>this.toggle(value))
    }.width('100%').padding({left:16,right:16,top:this.fontRatio>1.37?20:13,bottom:14}).constraintSize({minHeight:66})
      .id('pang-haptic-enabled').enabled(this.available).onClick(()=>this.toggle(!this.hapticOn))
      .accessibilityRole(AccessibilityRoleType.SWITCH).accessibilityChecked(this.hapticOn)
  }
}
