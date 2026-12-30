// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/AppearanceSettingsScreen.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { glowIndex,glowPatch } from '../../../core/pang/shell/runIndicators';
import { DesktopNotificationPreferences } from '../../pang/desktop/DesktopLinkSettings';
import { AppearanceColorSection } from './AppearanceColorSection';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { AppearanceSettings, AppearanceThemeMode, AppearanceTopBarBlurStyle } from '../../../core/eta/appearanceSettings';
import { EtaAppearanceDefaults as A, EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { MiuixScaffoldPage } from '../components/MiuixScaffoldPage';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceDivider } from '../components/EtaPreferenceStyle';
import { EtaArrowPreference } from '../components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../components/EtaSelectionPreferences';
import { EtaOverlayDropdownPreference, EtaDropdownItem } from '../components/EtaDropdownPreference';
import { EtaDialogContent, MiuixDialogActions } from '../components/EtaDialogs';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';

@CustomDialog
struct InterfaceScaleDialog {
  controller?:CustomDialogController;
  @Prop initial:number=A.DEFAULT_INTERFACE_SCALE*A.Percent;
  @State private input:string='';
  onConfirm:(value:number)=>void=()=>{};
  aboutToAppear():void{this.input=String(Math.round(this.initial));}
  private valid():boolean{return /^\d+$/.test(this.input)&&Number(this.input)>=A.MIN_INTERFACE_SCALE*A.Percent&&Number(this.input)<=A.MAX_INTERFACE_SCALE*A.Percent;}
  @Builder private body(){Column({space:S.Dp16}){
    TextInput({text:this.input,placeholder:$r('app.string.appearance_interface_scale_input_label')})
      .id('pang-interface-scale-input').type(InputType.Number).fontColor($r('app.color.miuix_on_background')).backgroundColor($r('app.color.miuix_secondary'))
      .onChange((value:string)=>{this.input=value.replace(/\D/g,'').slice(0,3);})
    MiuixDialogActions({confirmId:'pang-interface-scale-confirm',cancelId:'pang-interface-scale-cancel',confirmEnabled:this.valid(),onCancel:():void=>{this.controller?.close();},onConfirm:()=>{if(this.valid()){this.onConfirm(Number(this.input));this.controller?.close();}}})
  }}
  build(){EtaDialogContent({title:$r('app.string.appearance_interface_scale_dialog_title'),summary:$r('app.string.appearance_interface_scale_dialog_summary'),content:() => { this.body(); }}).margin(S.Dp24)}
}
@Component
export struct AppearanceSettingsScreen {
  @Prop @Watch('refreshScale') state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  // Ephemeral drag preview only; the selected value belongs to the repository.
  @State private scaleDraft:number=A.DEFAULT_INTERFACE_SCALE*A.Percent;
  private dragging:boolean=false;
  private scaleDialog?:CustomDialogController;
  @State private syncEnabled:boolean=false;
  private releaseLink?:()=>void;
  aboutToAppear():void{
    this.refreshScale();
    this.releaseLink=this.controller?.ports.desktop?.observeRunIndicators((enabled:boolean)=>{this.syncEnabled=enabled;});
  }
  aboutToDisappear():void{this.releaseLink?.();this.scaleDialog?.close();}
  private refreshScale():void{if(!this.dragging)this.scaleDraft=this.state.appearance.interfaceScale*A.Percent;}
  private commitScale(percent:number):void{this.dragging=false;void this.controller?.updateAppearance({interfaceScale:Math.round(percent)/A.Percent});}
  private showScale():void{
    this.scaleDialog=new CustomDialogController({builder:InterfaceScaleDialog({initial:this.scaleDraft,onConfirm:(percent:number)=>this.commitScale(percent)}),customStyle:true});this.scaleDialog.open();
  }
  private themes():EtaDropdownItem[]{return [new EtaDropdownItem('system',$r('app.string.appearance_theme_system')),new EtaDropdownItem('light',$r('app.string.appearance_theme_light')),new EtaDropdownItem('dark',$r('app.string.appearance_theme_dark'))];}
  @Builder private themeModeRow(){
    EtaOverlayDropdownPreference({controlId:'pang-appearance-theme',title:$r('app.string.appearance_theme_mode'),items:this.themes(),selectedIndex:['system','light','dark'].indexOf(this.state.appearance.themeMode),onSelectedIndexChange:(index:number)=>{void this.controller?.updateAppearance({themeMode:['system','light','dark'][index] as AppearanceThemeMode});}})
  }
  @Builder private scaleLabel(){Text(Math.round(this.scaleDraft)+'%').id('pang-interface-scale-value').fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_actions'))}
  @Builder private slider(){
    Slider({value:this.scaleDraft,min:A.MIN_INTERFACE_SCALE*A.Percent,max:A.MAX_INTERFACE_SCALE*A.Percent,step:1,style:SliderStyle.OutSet})
      .width('100%').selectedColor($r('app.color.eta_settings_primary')).showTips(false)
      .id('pang-interface-scale-slider').accessibilityText($r('app.string.appearance_interface_scale'))
      .onChange((value:number,mode:SliderChangeMode)=>{
        if(mode===SliderChangeMode.Begin||mode===SliderChangeMode.Moving){this.dragging=true;this.scaleDraft=value;}
        if(mode===SliderChangeMode.End||mode===SliderChangeMode.Click){this.scaleDraft=value;EtaHaptics.perform(EtaHaptic.TextHandleMove);this.commitScale(value);}
      })
  }
  @Builder private glowRow(desktop:boolean){
    EtaOverlayDropdownPreference({
      controlId:desktop?'appearance-glow-desktop':'appearance-glow-local',
      title:$r('app.string.run_indicators_glow'),
      summary:desktop?(this.syncEnabled?$r('app.string.run_indicators_desktop_glow_summary'):$r('app.string.run_indicators_desktop_off')):$r('app.string.shell_local_run_glow_summary'),
      items:[new EtaDropdownItem('edge',$r('app.string.appearance_runtime_glow_shape_edge')),
        new EtaDropdownItem('top_bar',$r('app.string.appearance_runtime_glow_shape_top')),
        new EtaDropdownItem('off',$r('app.string.run_indicators_glow_off'))],
      selectedIndex:glowIndex(this.state.appearance,desktop),isEnabled:!this.state.busy&&(!desktop||this.syncEnabled),
      onSelectedIndexChange:(index:number)=>{
        if(!desktop||this.syncEnabled)void this.controller?.updateAppearance(glowPatch(index,desktop));
      }
    })
  }
  @Builder private interfaceGroup(){Column(){
    EtaSwitchPreference({title:$r('app.string.appearance_blur'),summary:$r('app.string.appearance_blur_summary'),checked:this.state.appearance.blurEnabled,onCheckedChange:(enabled:boolean)=>{void this.controller?.updateAppearance({blurEnabled:enabled});}})
    if(this.state.appearance.blurEnabled){
      EtaPreferenceDivider({hasLeading:false})
      EtaOverlayDropdownPreference({title:$r('app.string.appearance_blur_style'),summary:this.state.appearance.topBarBlurStyle==='progressive'?$r('app.string.appearance_blur_style_progressive_summary'):$r('app.string.appearance_blur_style_gaussian_summary'),items:[new EtaDropdownItem('gaussian',$r('app.string.appearance_blur_style_gaussian')),new EtaDropdownItem('progressive',$r('app.string.appearance_blur_style_progressive'))],selectedIndex:this.state.appearance.topBarBlurStyle==='progressive'?1:0,onSelectedIndexChange:(index:number)=>{void this.controller?.updateAppearance({topBarBlurStyle:['gaussian','progressive'][index] as AppearanceTopBarBlurStyle});}})
    }
    EtaPreferenceDivider({hasLeading:false})
    EtaArrowPreference({controlId:'pang-interface-scale-open',title:$r('app.string.appearance_interface_scale'),summary:$r('app.string.appearance_interface_scale_summary'),hasBottom:true,hasEndActions:true,endActions:() => { this.scaleLabel(); },bottomAction:() => { this.slider(); },onAction:()=>this.showScale()})
    EtaPreferenceDivider({hasLeading:false})
    EtaSwitchPreference({controlId:'appearance-swipe',title:$r('app.string.appearance_swipe_dismiss'),
      checked:this.state.appearance.swipeDismissEnabled,isEnabled:!this.state.busy,
      onCheckedChange:(enabled:boolean)=>{void this.controller?.updateAppearance({swipeDismissEnabled:enabled});}})
    // Fixed Android AppearanceSettingsScreen.kt @ bc970716 puts theme mode
    // in Interface & Effects. Keep Harmony's working scale/blur controls above it.
    EtaPreferenceDivider({hasLeading:false})
    this.themeModeRow()
  }}
  @Builder private content(){Column(){
    AppearanceColorSection({settings:this.state.appearance,busy:this.state.busy,update:(patch:Partial<AppearanceSettings>)=>{void this.controller?.updateAppearance(patch);}})
    EtaPreferenceGroupTitle({title:$r('app.string.run_indicators_phone_group')})
    EtaPreferenceGroup(){this.glowRow(false)}
    EtaPreferenceGroupTitle({title:$r('app.string.run_indicators_desktop_group')})
    EtaPreferenceGroup(){this.glowRow(true)}
    if(this.syncEnabled){
      DesktopNotificationPreferences({client:this.controller?.ports.desktop,passive:true})
    }
    EtaPreferenceGroupTitle({title:$r('app.string.appearance_group_interface')});EtaPreferenceGroup({content:() => { this.interfaceGroup(); }})
  }}
  build(){MiuixScaffoldPage({settingsInsets:true,tightTitle:true,tightTitleBottom:4,chevronBack:true,capLargeHeading:true,
    title:$r('app.string.appearance_title'),alignContentTop:true,pageColor:$r('app.color.pang_grouped_canvas'),blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',content:() => { this.content(); },onBack:()=>this.controller?.back()})}
}
