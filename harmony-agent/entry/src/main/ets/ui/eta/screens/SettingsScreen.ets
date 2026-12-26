// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/SettingsScreen.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { MiuixScaffoldPage } from '../components/MiuixScaffoldPage';
import { EtaArrowPreference } from '../components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../components/EtaSelectionPreferences';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon, EtaPreferenceDivider } from '../components/EtaPreferenceStyle';
import { EtaDropdownPreference, EtaDropdownItem } from '../components/EtaDropdownPreference';
import { ItemDescriptionDialog } from '../components/EtaDialogs';
import { openEtaLink } from '../../../platform/EtaTextActions';
@Component
export struct SettingsScreen {
  @Prop state:ShellState=emptyShellState();
  @State private query:string='';
  controller:FoundationController|undefined=undefined;
  private about:CustomDialogController=new CustomDialogController({builder:ItemDescriptionDialog({title:$r('app.string.eta_port_about_title'),description:$r('app.string.eta_about_details')}),customStyle:true});
  private link(url:string):void{const context=this.getUIContext().getHostContext() as common.UIAbilityContext;void openEtaLink(context,url).catch(()=>{});}
  @Builder private icon(source:Resource,color:ResourceColor,enabled:boolean=true){EtaPreferenceIcon({icon:source,color,isEnabled:enabled})}
  @Builder private row(title:Resource,source:Resource,color:ResourceColor,enabled:boolean,action:()=>void,summary:ResourceStr='',controlId:string=''){
    EtaArrowPreference({controlId,title,summary:enabled?summary:$r('app.string.eta_port_unavailable'),isEnabled:enabled,hasLeading:true,startAction:()=>{this.icon(source,color,enabled);},onAction:action})
  }
  @Builder private modelProviderRow(){
    EtaArrowPreference({title:$r('app.string.ui_model_provider_e8c7f5'),summary:this.state.chat.provider?this.state.chat.provider+' / '+(this.state.chat.model||''):$r('app.string.settings_not_configured'),isEnabled:true,hasLeading:true,startAction:()=>{this.icon($r('app.media.ic_rounded_cloud'),$r('app.color.eta_preference_blue'),true);},onAction:()=>this.controller?.navigate('providers')})
  }
  private matches(titles:Resource[]):boolean {
    const query=this.query.trim().toLocaleLowerCase();
    if(!query)return true;
    const resources=this.getUIContext().getHostContext()?.resourceManager;
    return titles.some((title:Resource)=>(resources?.getStringSync(title.id)||'').toLocaleLowerCase().includes(query));
  }
  private agentTitles():Resource[]{const titles:Resource[]=[$r('app.string.settings_llm_providers'),$r('app.string.ui_model_provider_e8c7f5')];if(this.controller?.ports.runtimePreferences)titles.push($r('app.string.ui_deep_thinking_enabled_by_default_c032d6'));return titles;}
  private extensionTitles():Resource[]{const titles:Resource[]=[];if(this.controller?.ports.runtimePreferences)titles.push($r('app.string.settings_auto_compaction'));if(this.controller?.memory)titles.push($r('app.string.ui_memory_b55ff5'));if(this.controller?.mcp)titles.push($r('app.string.route_mcp_servers'));if(titles.length)titles.push($r('app.string.settings_context_extensions'));return titles;}
  private toolTitles():Resource[]{return [$r('app.string.ui_tool_a72ef1'),$r('app.string.phone_ops_title')];}
  private generalTitles():Resource[]{const titles:Resource[]=[$r('app.string.settings_general'),$r('app.string.appearance_title'),$r('app.string.settings_language'),$r('app.string.pang_import_title'),$r('app.string.pang_usage_title'),$r('app.string.pang_backup_inventory_title')];if(this.controller?.ports.localRoles)titles.push($r('app.string.pang_role_title'));return titles;}
  private aboutTitles():Resource[]{return [$r('app.string.ui_about_bed172'),$r('app.string.background_diagnostics_title'),$r('app.string.pang_probe_title'),$r('app.string.pang_local_diag_title'),$r('app.string.ui_about_version_title'),$r('app.string.ui_about_feedback_title'),$r('app.string.ui_about_github_star_title')];}
  private hasResults():boolean{return this.matches(this.agentTitles())||this.matches(this.extensionTitles())||this.matches(this.toolTitles())||this.matches(this.generalTitles())||this.matches(this.aboutTitles());}
  @Builder private agent(){Column(){
    this.modelProviderRow()
    if(this.controller?.ports.runtimePreferences){
      EtaPreferenceDivider()
      EtaSwitchPreference({title:$r('app.string.ui_deep_thinking_enabled_by_default_c032d6'),checked:this.state.runtimePreferences.thinkingEnabled,isEnabled:true,hasLeading:true,startAction:()=>{this.icon($r('app.media.ic_rounded_psychology'),$r('app.color.eta_preference_blue'));},onCheckedChange:(value:boolean)=>{void this.controller?.updateRuntimePreferences({thinkingEnabled:value});}})
    }
  }}
  @Builder private extensions(){Column(){
    if(this.controller?.ports.runtimePreferences){
      EtaSwitchPreference({title:$r('app.string.settings_auto_compaction'),checked:this.state.runtimePreferences.autoCompactionEnabled,isEnabled:true,hasLeading:true,startAction:()=>{this.icon($r('app.media.ic_rounded_layers'),$r('app.color.eta_preference_blue'));},onCheckedChange:(value:boolean)=>{void this.controller?.updateRuntimePreferences({autoCompactionEnabled:value});}})
    }
    if(this.controller?.memory){
      if(this.controller?.ports.runtimePreferences){EtaPreferenceDivider()}
      this.row($r('app.string.ui_memory_b55ff5'),$r('app.media.ic_rounded_menu_book'),$r('app.color.eta_preference_orange'),true,()=>this.controller?.openMemory())
    }
    if(this.controller?.mcp){
      if(this.controller?.ports.runtimePreferences||this.controller?.memory){EtaPreferenceDivider()}
      this.row($r('app.string.route_mcp_servers'),$r('app.media.ic_rounded_account_tree'),$r('app.color.eta_preference_blue'),true,()=>this.controller?.openMcp())
    }
  }}
  @Builder private tools(){Column(){
    this.row($r('app.string.phone_ops_title'),$r('app.media.ic_rounded_smartphone'),$r('app.color.eta_preference_green'),true,()=>this.controller?.openPhoneOps(),$r('app.string.phone_ops_summary'))
  }}
  @Builder private general(){Column(){
    if(this.controller?.ports.localRoles){this.row($r('app.string.pang_role_title'),$r('app.media.ic_rounded_menu_book'),$r('app.color.eta_preference_orange'),true,()=>this.controller?.navigate('localRoles'));EtaPreferenceDivider()}
    this.row($r('app.string.pang_usage_title'),$r('app.media.ic_rounded_description'),$r('app.color.eta_preference_blue'),true,()=>this.controller?.navigate('localUsage'));EtaPreferenceDivider()
    this.row($r('app.string.pang_import_title'),$r('app.media.ic_rounded_description'),$r('app.color.eta_preference_blue'),true,()=>this.controller?.navigate('localImport'));EtaPreferenceDivider()
    this.row($r('app.string.pang_backup_inventory_title'),$r('app.media.ic_rounded_description'),$r('app.color.eta_preference_green'),true,()=>this.controller?.navigate('backupInventory'));EtaPreferenceDivider()
    this.row($r('app.string.appearance_title'),$r('app.media.ic_rounded_palette'),$r('app.color.eta_preference_orange'),true,()=>this.controller?.openAppearance(),'','eta-appearance-open');EtaPreferenceDivider()
    EtaDropdownPreference({title:$r('app.string.settings_language'),summary:$r('app.string.eta_language_restart'),hasLeading:true,startAction:()=>{this.icon($r('app.media.ic_rounded_language'),$r('app.color.eta_preference_blue'));},
      items:[new EtaDropdownItem('default',$r('app.string.settings_language_system')),new EtaDropdownItem('en',$r('app.string.eta_language_english')),new EtaDropdownItem('zh-Hans',$r('app.string.eta_language_hans')),new EtaDropdownItem('zh-Hant',$r('app.string.eta_language_hant'))],selectedIndex:['default','en','zh-Hans','zh-Hant'].indexOf(this.state.language),onSelectedIndexChange:(index:number)=>{void this.controller?.setLanguage(['default','en','zh-Hans','zh-Hant'][index]);}})
  }}
  @Builder private aboutGroup(){Column(){
    this.row($r('app.string.background_diagnostics_title'),$r('app.media.ic_rounded_bug_report'),$r('app.color.eta_preference_orange'),true,()=>this.controller?.openDiagnostics(),$r('app.string.background_diagnostics_summary'));EtaPreferenceDivider()
    this.row($r('app.string.pang_local_diag_title'),$r('app.media.ic_rounded_bug_report'),$r('app.color.eta_preference_green'),true,()=>this.controller?.navigate('localDiagnostics'));EtaPreferenceDivider()
    this.row($r('app.string.pang_probe_title'),$r('app.media.ic_rounded_bug_report'),$r('app.color.eta_preference_green'),true,()=>this.controller?.navigate('probe'));EtaPreferenceDivider()
    this.row($r('app.string.ui_about_version_title'),$r('app.media.ic_rounded_info'),$r('app.color.eta_preference_blue'),true,():void=>{this.about.open();},this.state.appVersion);EtaPreferenceDivider()
    this.row($r('app.string.ui_about_feedback_title'),$r('app.media.ic_rounded_bug_report'),$r('app.color.eta_preference_orange'),true,()=>this.link('https://github.com/Lmin2419/eta-background/issues'));EtaPreferenceDivider()
    this.row($r('app.string.ui_about_github_star_title'),$r('app.media.ic_rounded_code'),$r('app.color.eta_preference_blue'),true,()=>this.link('https://github.com/Lmin2419/eta-background'),$r('app.string.ui_about_github_star_hint'))
  }}
  @Builder private content(){Column(){
    Search({value:this.query,placeholder:$r('app.string.hub_settings_search')}).searchButton('').fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_surface_container_highest')).onChange((value:string)=>{this.query=value;}).margin({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp8}).id('pang-settings-search')
    if(this.matches(this.agentTitles())){EtaPreferenceGroupTitle({title:$r('app.string.settings_llm_providers')});EtaPreferenceGroup({content:() => { this.agent(); }})}
    if(this.extensionTitles().length>0&&this.matches(this.extensionTitles())){EtaPreferenceGroupTitle({title:$r('app.string.settings_context_extensions')});EtaPreferenceGroup({content:() => { this.extensions(); }})}
    if(this.matches(this.toolTitles())){EtaPreferenceGroupTitle({title:$r('app.string.ui_tool_a72ef1')});EtaPreferenceGroup({content:() => { this.tools(); }})}
    if(this.matches(this.generalTitles())){EtaPreferenceGroupTitle({title:$r('app.string.settings_general')});EtaPreferenceGroup({content:() => { this.general(); }})}
    if(this.matches(this.aboutTitles())){EtaPreferenceGroupTitle({title:$r('app.string.ui_about_bed172')});EtaPreferenceGroup({content:() => { this.aboutGroup(); }})}
    if(!this.hasResults()){Text($r('app.string.hub_settings_search_empty')).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%').textAlign(TextAlign.Center).padding(S.Dp20)}
  }}
  build(){MiuixScaffoldPage({title:$r('app.string.ui_set_up_7debf9'),alignContentTop:true,pageColor:$r('app.color.pang_grouped_canvas'),blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',content:() => { this.content(); },onBack:()=>this.controller?.back()})}
}
