// Ported from WorkspaceList and WorkspaceLink in
// app/src/main/kotlin/io/github/mangi/eta/ui/layout/AdaptiveWorkspace.kt and the Settings list
// in ui/app/AgentAppRoot.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSettingsCategory, PangSettingsCategoryKey } from '../../../core/pang/shell/settingsCategories';
import { PangSpacing as G, PangTypography as T, PangShapes as SH } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';
interface SettingsWorkspaceRow {
  key:PangSettingsCategoryKey;
  title:Resource;
  accessibilityLabel:Resource;
  icon:Resource;
  selected:boolean;
}
@Component
export struct PangWorkspaceSettingsList {
  @Consume('pangAccentInk') private accentInk:string='';
  @Prop categories:PangSettingsCategory[]=[];
  @Prop selected:PangSettingsCategoryKey|''='';
  @Prop interactive:boolean=true;
  onSelect:(category:PangSettingsCategoryKey)=>void=()=>{};
  private title(key:PangSettingsCategoryKey):Resource{
    if(key==='Tools')return $r('app.string.settings_cat_tools');
    if(key==='PhoneTasks')return $r('app.string.settings_cat_phone');
    if(key==='Computer')return $r('app.string.desktop_title');
    if(key==='Assistant')return $r('app.string.settings_cat_assistant');
    if(key==='Permissions')return $r('app.string.settings_cat_permissions');
    if(key==='Models')return $r('app.string.settings_cat_models');
    if(key==='Conversation')return $r('app.string.settings_conversation_memory');
    if(key==='General')return $r('app.string.settings_cat_general');
    return $r('app.string.settings_cat_about');
  }
  private icon(key:PangSettingsCategoryKey):Resource{
    if(key==='Tools')return $r('app.media.pang_symbol_extension_filled');
    if(key==='PhoneTasks')return $r('app.media.pang_symbol_smartphone_filled');
    if(key==='Computer')return $r('app.media.pang_symbol_computer_filled');
    if(key==='Assistant')return $r('app.media.pang_symbol_mic_filled');
    if(key==='Permissions')return $r('app.media.pang_symbol_verified_user_filled');
    if(key==='Models')return $r('app.media.pang_symbol_neurology_filled');
    if(key==='Conversation')return $r('app.media.pang_symbol_chat_filled');
    if(key==='General')return $r('app.media.pang_symbol_palette_filled');
    return $r('app.media.pang_symbol_info_filled');
  }
  private accessibilityLabel(key:PangSettingsCategoryKey):Resource{
    if(key==='Tools')return $r('app.string.pang_workspace_a11y_settings_tools');
    if(key==='PhoneTasks')return $r('app.string.pang_workspace_a11y_settings_phonetasks');
    if(key==='Computer')return $r('app.string.pang_workspace_a11y_settings_computer');
    if(key==='Assistant')return $r('app.string.pang_workspace_a11y_settings_assistant');
    if(key==='Permissions')return $r('app.string.pang_workspace_a11y_settings_permissions');
    if(key==='Models')return $r('app.string.pang_workspace_a11y_settings_models');
    if(key==='Conversation')return $r('app.string.pang_workspace_a11y_settings_conversation');
    if(key==='General')return $r('app.string.pang_workspace_a11y_settings_general');
    return $r('app.string.pang_workspace_a11y_settings_about');
  }
  @Builder private row(row:SettingsWorkspaceRow){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Image(row.icon).width(G.Xl).height(G.Xl).fillColor(row.selected?(this.accentInk||$r('app.color.pang_brand')):$r('app.color.pang_text_primary')).accessibilityLevel('no')
        Text(row.title).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight+'fp').fontWeight(FontWeight.Regular).fontColor(row.selected?(this.accentInk||$r('app.color.pang_brand')):$r('app.color.pang_text_primary'))
          .layoutWeight(1).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
      }.width('100%').constraintSize({minHeight:50}).padding({left:G.Md,right:G.Md,top:10,bottom:10})
    }.width('100%').padding(0).stateEffect(true).backgroundColor(row.selected?$r('app.color.pang_surface_sunken'):$r('app.color.eta_transparent')).borderRadius(SH.Md)
      .id('pang-workspace-category-'+row.key).accessibilityText(row.accessibilityLabel).accessibilitySelected(row.selected).enabled(this.interactive).onClick(()=>this.onSelect(row.key))
  }
  build(){
    Column(){
      Text($r('app.string.route_settings')).fontSize(T.Headline).lineHeight((T.HeadlineLineHeight+3)+'fp').fontWeight(FontWeight.Bold).accessibilityLevel('yes').fontColor($r('app.color.pang_text_primary'))
        .width('100%').padding({left:10,right:10,top:18,bottom:18})
      List({space:G.Xs}){
        ForEach(this.categories,(c:PangSettingsCategory)=>{
          ListItem(){this.row({key:c.key,title:this.title(c.key),accessibilityLabel:this.accessibilityLabel(c.key),icon:this.icon(c.key),selected:this.selected===c.key})}
        },(c:PangSettingsCategory)=>renderKey(c.key,[c,this.selected===c.key]))
      }.width('100%').layoutWeight(1).padding({bottom:G.Xxxl}).scrollBar(BarState.Auto)
    }.width('100%').height('100%').padding({left:G.Md,right:G.Md})
  }
}
