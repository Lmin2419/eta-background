// SettingsHome.kt, SettingsCategory.kt, SettingsCategoryRows.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { sheetBodyLimit, usesMeasuredSheet } from '../../../core/pang/shell/sheetViewport';
import { homeTouchHeight } from '../../../core/pang/shell/compactWindow49';
import { i18n } from '@kit.LocalizationKit';
import { readSettingsPermissions } from '../../../platform/SettingsPermissions';
import { ReasoningEffort } from '../../../core/eta/protocol/providerTypes';
import { IMAGE_PRESETS } from '../../../core/pang/media/imageGen';
import { settingText } from './SettingText';
import { PangSettingsCategoryKey, PangSettingsCategory, PangSettingsSection, availableShellSettingRows, availableSettingsCategories, settingsHomeCards, searchSettings, localSettingEntryCategory, localSettingEntryIntent } from '../../../core/pang/shell/settingsCategories';
import { PangTypography as T, PangSpacing as G, PangShapes as SH } from '../../../core/eta/pangTokens';
import { preferredLanguageChoice, preferredLanguageIndex, languageChoiceAt } from '../../../core/pang/shell/languageSelection';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaComponentSizes as S, EtaPageDefaults as P } from '../../../core/eta/tokens';
import { HapticSetting49 } from './HapticSetting49';
import { EtaCard } from '../../eta/components/EtaCard';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference, EtaPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaDropdownPreference, EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { ItemDescriptionDialog } from '../../eta/components/EtaDialogs';
import { linePageForSettingRow } from '../../../core/pang/base/linePages';
import { AgentModelOptionUi,AgentModelProviderGroupUi,filterModelGroups,modelCount } from '../../../core/eta/modelPicker';
import { homeTextLength,homeSpacing,scaledTextLength } from '../../../core/pang/shell/homeType50';
import { SettingsActivity,settingsActivity,defaultModelPresentation } from '../../../core/pang/shell/settingsActivity';
import { common } from '@kit.AbilityKit';
import { AppUpdatePreference } from './AppUpdatePreference';
import { PANG_SOURCE_URL } from '../../../core/pang/shell/appUpdate';
import { openEtaLink } from '../../../platform/EtaTextActions';

import { TaskScreenPreference,SystemNotificationPreference } from '../tasks/TaskRuntimePreferences';
import { TaskLockScreenPreference } from '../tasks/TaskLockScreenPreference';
import { HubBarEditor,barSummary } from './HubBarEditor';

@Component
export struct PangSettingsHome {
  @StorageProp('pangWindowUnitRatio51') private unitRatio:number=1;
  private touch(normal:number=48):number{return homeTouchHeight(this.unitRatio,normal);}
  @Provide('pangSettingsRows49') private useSettingsStyle:boolean=true;
  @Prop state:ShellState=emptyShellState();
  @Prop category:PangSettingsCategoryKey|''='';
  @Prop localDataAvailable:boolean=false;
  @Prop localDiagnosticsAvailable:boolean=false;
  @Prop localRolesAvailable:boolean=false;
  onOpenCategory:((key:PangSettingsCategoryKey)=>void)|undefined=undefined;
  onOpenLocalImport:(()=>void)|undefined=undefined;
  onOpenBackupInventory:(()=>void)|undefined=undefined;
  onOpenLocalDiagnostics:(()=>void)|undefined=undefined;
  onOpenLocalRoles:(()=>void)|undefined=undefined;
  onOpenHarmonyEntry:((row:string)=>void)|undefined=undefined;
  onBack:(()=>void)|undefined=undefined;
  controller:FoundationController|undefined=undefined;
  @State private localCategory:PangSettingsCategoryKey|''='';
  @State private query:string='';
  @State private choosing:boolean=false;
  @State private pickerHeight:number=0;
  @State private menuOpen:boolean=false;
  @State private modelQuery:string='';
  @State private saveFailed:boolean=false;
  @State private browserSaving:boolean=false;
  @State private browserFailed:boolean=false;
  @State private browserNext:boolean=false;
  @State private contentWidth:number=360;
  @State private contentHeight:number=0;
  @Consume('pangDetailWidthVp') private detailWidthVp:number=0;
  @Consume('pangViewportVp') private windowWidth:number=0;
  @Consume('pangSettingsGallery') private gallery:boolean=false;
  @Consume('pangSettingsPreview') private simulated:boolean=false;
  @State private missing:number=-1;
  @StorageLink('pangShotEnabled49') private shotEnabled:boolean=true;
  @Builder private browserGlyph(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_language'),color:$r('app.color.pang_web_tools_teal')})
  }
  private browserActive():boolean{
    return this.browserSaving?this.browserNext:!!this.state.browserToolsEnabled;
  }
  private async setBrowserActive(enabled:boolean):Promise<void>{
    const repo=this.controller?.ports.toolSettings;
    if(!repo||this.browserSaving)return;
    this.browserNext=enabled;this.browserSaving=true;this.browserFailed=false;
    try{await repo.setBrowserEnabled(enabled);}
    catch(_){this.browserFailed=true;this.controller?.log('app','tools.group.save','');}
    finally{this.browserSaving=false;this.controller?.changed();}
  }
  @Builder private runIndicatorsIcon(){
    EtaPreferenceIcon({icon:$r('app.media.task49_timelapse'),color:$r('app.color.task49_indigo')})
  }
  @Builder private taskNotificationsActiveIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_notifications_active'),color:$r('app.color.eta_preference_blue')})
  }
  private releaseImages?:()=>void;
  @State private imageSummary:ResourceStr='';
  aboutToAppear():void{
    const width=this.detailWidthVp||this.windowWidth;
    if(width>0)this.contentWidth=Math.min(width,P.MaxPageContentWidth);
    this.readTypeScale();
    this.refreshPermissions();
    const studio=this.controller?.ports.images;
    if(studio)this.releaseImages=studio.observe(()=>{
      const value=studio.snapshot().settings;
      const short=value.backend==='openai_compatible'?'openai':value.backend;
      const name=settingText(this.getUIContext(),'imagegen_backend_short_'+short)||
        IMAGE_PRESETS.find(item=>item.backend===value.backend)?.label||value.backend;
      this.imageSummary=value.enabled?$r('app.string.image_gen_enabled_with_backend',name):$r('app.string.ui_misc_not_enabled');
    });
  }
  aboutToDisappear():void{this.releaseImages?.();this.releaseImages=undefined;}
  @State private typeScale:number=1;
  private readTypeScale():void{
    const ui=this.getUIContext();
    const scale=ui.px2vp(ui.fp2px(1));
    if(Number.isFinite(scale)&&scale>0&&scale!==this.typeScale)this.typeScale=scale;
  }
  private labelSize(size:number):string{return homeTextLength(size,size,this.typeScale);}
  private largeSpacing():number{return homeSpacing(this.typeScale);}
  private searchHeight():number{
    return (44+16*this.largeSpacing())*Math.max(1,this.typeScale/2);
  }
  // The system typeface uses different line metrics for Latin and CJK.
  // A provider name may be written in either script.
  private latinLabel(value:ResourceStr):boolean{
    return typeof value==='string'&&/^[ -~]+$/.test(value);
  }
  private summaryLine(key:PangSettingsCategoryKey):string{
    return scaledTextLength(18,18,this.typeScale,this.latinLabel(this.categoryValue(key))?31:38);
  }
  private refreshPermissions():void{
    if(this.gallery){this.missing=11;return;}
    const access=this.controller?.ports.settingsAccess;
    if(this.simulated&&!access){this.missing=2;return;}
    const permissions=readSettingsPermissions(access);
    this.missing=permissions.missing;
    if(this.missing<0)this.controller?.log('app','settings.permissions','Status unavailable');
  }
  private languageDisplay():ResourceStr{
    const selected=preferredLanguageChoice(this.state.language);
    if(this.gallery||(this.simulated&&selected==='default'))return $r('app.string.pang49_display_language');
    // Passing only "zh" to the device drops the user's selected script.
    // The root summary must match the chosen row after a locale change too.
    if(selected!=='default')return this.languageName();
    try{
      const value=this.state.language;
      const lang=!value||value==='default'?i18n.System.getSystemLanguage():value;
      const short=lang.split('-')[0];
      if(short==='en')return $r('app.string.eta_language_english');
      return i18n.System.getDisplayLanguage(short,lang,true)||this.languageName();
    }catch(_){return this.languageName();}
  }
  private about:CustomDialogController=new CustomDialogController({builder:ItemDescriptionDialog({title:$r('app.string.eta_port_about_title'),description:$r('app.string.eta_about_details')}),customStyle:true});
  private current():PangSettingsCategoryKey|''{return this.onOpenCategory?this.category:this.localCategory;}
  private available():string[]{
    return availableShellSettingRows({memory:!!this.controller?.memory,appearance:!!this.controller?.ports.appearance,haptics:!!this.controller?.ports.appearance,language:!!this.controller?.ports.setLanguage,runtimePreferences:!!this.controller?.ports.runtimePreferences,
      runIndicators:!!this.controller?.ports.appearance,
      completionReview:!!this.controller?.ports.appearance,
      defaultEffort:!!this.controller?.ports.runtimePreferences,
      workspace:!!this.controller?.ports.workspace,
      startupConversation:!!this.controller?.ports.runtimePreferences,
      foldFinished:!!this.controller?.ports.appearance,
      browserTools:!!this.controller?.ports.toolSettings,
      taskScreen:!!this.controller?.ports.taskScreen,
      taskVisibility:this.controller?.ports.chatNotifications?.canChooseVisibility,
      storageCleanup:!!this.controller?.ports.storageCleanup,phone:!!this.controller?.ports.phone,
      localImport:this.state.ready&&!!this.onOpenLocalImport&&!!this.controller?.ports.chats,
      localBackup:this.state.ready&&!!this.onOpenBackupInventory&&!!this.controller,
      localDiagnostics:this.state.ready&&!!this.onOpenLocalDiagnostics&&!!this.controller,
      localRoles:this.state.ready&&!!this.onOpenLocalRoles&&!!this.controller?.ports.localRoles,
      harmonyEntries:this.state.ready&&!!this.onOpenHarmonyEntry&&!!this.controller,sourceLink:true,appUpdates:!!this.controller?.ports.appUpdates,linePages:this.state.ready&&!!this.controller});
  }
  private rowTitle(key:string):ResourceStr{
    switch(key){
      case 'desktop_title':return $r('app.string.desktop_title');
      case 'ui_model_provider_e8c7f5':return $r('app.string.ui_model_provider_e8c7f5');
      case 'ui_memory_b55ff5':return $r('app.string.ui_memory_b55ff5');
      case 'run_indicators_title':return $r('app.string.run_indicators_title');
      case 'appearance_title':return $r('app.string.appearance_title');
      case 'appearance_turn_stats':return $r('app.string.appearance_turn_stats');
      case 'settings_default_reasoning_effort':return $r('app.string.settings_default_reasoning_effort');
      case 'completion_review_setting':return $r('app.string.completion_review_setting');
      case 'settings_haptics_title':return $r('app.string.settings_haptics_title');
      case 'settings_language':return $r('app.string.settings_language');
      case 'pang_backup_inventory_title':return $r('app.string.pang_backup_inventory_title');
      case 'pang_import_title':return $r('app.string.pang_import_title');
      case 'pang_local_diag_title':return $r('app.string.pang_local_diag_title');
      case 'pang_role_title':return $r('app.string.pang_role_title');
      case 'phone_ops_title':return $r('app.string.phone_ops_title');
      case 'pang_probe_title':return $r('app.string.pang_probe_title');
      case 'appearance_render_diagnostics':return $r('app.string.appearance_render_diagnostics');
      case 'background_diagnostics_title':return $r('app.string.background_diagnostics_title');
      case 'ui_about_github_star_title':return $r('app.string.ui_about_github_star_title');
      case 'settings_extensions':return $r('app.string.settings_extensions');
      case 'ui_about_update_title':return $r('app.string.ui_about_update_title');
      case 'ui_about_version_title':return $r('app.string.ui_about_version_title');
      case 'settings_sec_data':return $r('app.string.settings_sec_data');
      case 'settings_sec_diagnostics':return $r('app.string.settings_sec_diagnostics');
      case 'ui_about_bed172':return $r('app.string.ui_about_bed172');
      case 'model_presets_title':return $r('app.string.model_presets_title');
      case 'conversation_title_settings_title':return $r('app.string.conversation_title_settings_title');
      case 'compaction_settings_title':return $r('app.string.compaction_settings_title');
      case 'capability_workspace':return $r('app.string.capability_workspace');
      case 'settings_tools_list':return $r('app.string.settings_tools_list');
      case 'web_tools_settings_title':return $r('app.string.web_tools_settings_title');
      case 'image_gen_settings_title':return $r('app.string.image_gen_settings_title');
      case 'route_skills':return $r('app.string.route_skills');
      case 'route_mcp_servers':return $r('app.string.route_mcp_servers');
      case 'mcp_host_title':return $r('app.string.mcp_host_title');
      case 'ui_misc_route_subagents':return $r('app.string.ui_misc_route_subagents');
      case 'eta_characters':return $r('app.string.eta_characters');
      case 'route_scheduled_tasks':return $r('app.string.route_scheduled_tasks');
      case 'speech_settings_title':return $r('app.string.speech_settings_title');
      case 'task_evidence_storage':return $r('app.string.task_evidence_storage');
      case 'safety_title':return $r('app.string.safety_title');
      case 'data_backup_title':return $r('app.string.data_backup_title');
      case 'assistant_overlay_settings_title':return $r('app.string.assistant_overlay_settings_title');
      case 'assistant_test_open':return $r('app.string.assistant_test_open');
      case 'onboarding_title':return $r('app.string.onboarding_title');
      case 'ui_permission_health_3048bb':return $r('app.string.ui_permission_health_3048bb');
      case 'settings_sec_thinking':return $r('app.string.settings_sec_thinking');
      case 'settings_sec_replies':return $r('app.string.settings_sec_replies');
      case 'settings_sec_web':return $r('app.string.settings_sec_web');
      case 'settings_sec_files':return $r('app.string.settings_sec_files');
      case 'settings_sec_speed':return $r('app.string.settings_sec_speed');
      case 'settings_keep_screen_on':return $r('app.string.settings_keep_screen_on');
      case 'background_notifications_title':return $r('app.string.background_notifications_title');
      case 'appearance_task_completion_alerts':return $r('app.string.appearance_task_completion_alerts');
      case 'task37_show_locked':return $r('app.string.task37_show_locked');
      case 'settings_sec_running':return $r('app.string.settings_sec_running');
      case 'settings_sec_notify':return $r('app.string.settings_sec_notify');
      case 'settings_sec_overlay':return $r('app.string.settings_sec_overlay');
      case 'settings_sec_sensitive':return $r('app.string.settings_sec_sensitive');
      case 'settings_sec_system':return $r('app.string.settings_sec_system');
      default:return '';
    }
  }
  private lineIcon(key:string):Resource{
    switch(key){
      case 'model_presets_title':return $r('app.media.task49_bookmark');
      case 'conversation_title_settings_title':return $r('app.media.task49_auto_awesome');
      case 'compaction_settings_title':return $r('app.media.task49_layers');
      case 'capability_workspace':return $r('app.media.ic_rounded_description');
      case 'settings_tools_list':return $r('app.media.task49_dashboard');
      case 'web_tools_settings_title':return $r('app.media.task49_travel_explore');
      case 'image_gen_settings_title':return $r('app.media.pang_symbol_image');
      case 'route_skills':return $r('app.media.task49_school');
      case 'route_mcp_servers':return $r('app.media.task49_account_tree');
      case 'mcp_host_title':return $r('app.media.ic_rounded_language');
      case 'ui_misc_route_subagents':return $r('app.media.task49_hub');
      case 'eta_characters':return $r('app.media.task49_sports_bar');
      case 'route_scheduled_tasks':return $r('app.media.pang_symbol_schedule');
      case 'speech_settings_title':return $r('app.media.ic_rounded_mic');
      case 'task_evidence_storage':return $r('app.media.ic_rounded_delete');
      case 'safety_title':return $r('app.media.ic_rounded_shield');
      case 'data_backup_title':return $r('app.media.ic_rounded_inventory_2');
      case 'assistant_overlay_settings_title':return $r('app.media.ic_rounded_mic');
      case 'onboarding_title':return $r('app.media.ic_rounded_verified_user');
      case 'ui_permission_health_3048bb':return $r('app.media.ic_rounded_verified_user');
      default:return $r('app.media.ic_rounded_extension');
    }
  }
  private rowSummary(key:string):ResourceStr{
    if(key==='data_backup_title')return $r('app.string.pang_import_title');
    if(key==='model_presets_title')return $r('app.string.layout_model_presets_summary');
    if(key==='desktop_title')return $r('app.string.layout_desktop_settings_entry_summary');
    if(key==='image_gen_settings_title')return this.imageSummary;
    return '';
  }
  private providerSummary():ResourceStr{
    const selected=this.state.selectedProviderId;
    const profile=this.state.providers.find(item=>item.id===selected)??
      this.controller?.ports.profiles.document.profiles.find(item=>item.id===selected);
    if(!profile)return $r('app.string.settings_not_configured');
    return profile.name+' / '+(this.modelName()||settingText(this.getUIContext(),'settings_model_not_selected'));
  }
  private openLinePage(row:string):void{
    const intent=localSettingEntryIntent(row,this.current(),this.available(),this.state.ready,this.state.busy);
    const category=localSettingEntryCategory(row),page=linePageForSettingRow(row);
    if(intent==='openCategory'&&category!==null)this.open(category);
    else if(intent==='openEntry'&&page!==null)this.controller?.openLinePage(page);
  }
  private categoryLabel(key:PangSettingsCategoryKey|string):Resource{
    switch(key){
      case 'Computer':case 'desktop_title':return $r('app.string.desktop_title');
      case 'Models':case 'settings_cat_models':return $r('app.string.settings_cat_models');
      case 'Conversation':case 'settings_conversation_memory':return $r('app.string.settings_conversation_memory');
      case 'Tools':case 'settings_cat_tools':return $r('app.string.settings_cat_tools');
      case 'PhoneTasks':case 'settings_cat_phone':return $r('app.string.settings_cat_phone');
      case 'Assistant':case 'settings_cat_assistant':return $r('app.string.settings_cat_assistant');
      case 'Permissions':case 'settings_cat_permissions':return $r('app.string.settings_cat_permissions');
      case 'General':case 'settings_cat_general':return $r('app.string.settings_cat_general');
      case 'About':case 'settings_cat_about':return $r('app.string.settings_cat_about');
      default:return $r('app.string.action_settings');
    }
  }
  private categories():PangSettingsCategory[]{return availableSettingsCategories(this.available());}
  private filtered():PangSettingsCategory[]{return searchSettings(this.available(),this.query,(key:string)=>settingText(this.getUIContext(),key));}
  private categoryRows(key:PangSettingsCategoryKey|''):PangSettingsCategory[]{return this.categories().filter(category=>category.key===key);}
  private modelName():string{
    // The repository itself isn't observable to ArkUI. Read the published
    // selection and profile list, including changes within the same provider.
    const selected=this.state.selectedProviderId;
    const profile=this.state.providers.find(item=>item.id===selected)??
      this.controller?.ports.profiles.document.profiles.find(item=>item.id===selected);
    if(!profile||profile.isEnabled===false)return '';
    const meta=profile.metadata?.find(item=>item.id===profile.model);
    return meta?.enabled===false?'':(meta?.name?.trim()||profile.model);
  }
  private providerName():ResourceStr{
    const selected=this.state.selectedProviderId;
    return this.state.providers.find(item=>item.id===selected)?.name||
      this.controller?.ports.profiles.document.profiles.find(item=>item.id===selected)?.name||$r('app.string.hub_me_no_model');
  }
  private languageName():Resource{
    switch(preferredLanguageChoice(this.state.language)){
      case 'en':return $r('app.string.eta_language_english');
      case 'zh-Hans':return $r('app.string.eta_language_hans');
      case 'zh-Hant':return $r('app.string.eta_language_hant');
      default:return $r('app.string.settings_language_system');
    }
  }
  private categoryValue(key:PangSettingsCategoryKey):ResourceStr{
    if(key==='Models')return this.providerName();
    if(key==='Conversation')return this.state.runtimePreferences.startupConversationMode==='new_conversation'?
      $r('app.string.settings_startup_conversation_new'):$r('app.string.settings_startup_conversation_resume');
    if(key==='Tools'&&this.controller?.ports.toolSettings){
      return this.state.browserToolsEnabled?$r('app.string.layout_web_on'):$r('app.string.layout_web_off');
    }
    if(key==='Computer')return this.controller?.ports.desktop?.online?$r('app.string.desktop_link_connected'):$r('app.string.layout_pc_disconnected');
    if(key==='PhoneTasks')return this.gallery?$r('app.string.layout_phone_on'):$r('app.string.layout_phone_off');
    if(key==='Assistant')return $r('app.string.assistant_role_status_unset');
    if(key==='Permissions')return this.missing<0?$r('app.string.pang49_unknown_permission'):
      this.missing>0?$r('app.string.layout_missing',this.missing):$r('app.string.eta_permissions_ready');
    if(key==='General')return this.languageDisplay();
    if(key==='About')return this.gallery?'2026122606':this.state.appVersion.match(/\((\d+)\)$/)?.[1]||this.state.appVersion;
    return '';
  }
  private categoryIcon(key:PangSettingsCategoryKey):Resource{
    if(key==='Assistant')return $r('app.media.pang_symbol_mic_filled');
    if(key==='Permissions')return $r('app.media.pang_symbol_verified_user_filled');
    if(key==='Computer')return $r('app.media.pang_symbol_computer_filled');
    if(key==='Models')return $r('app.media.pang_symbol_neurology_filled');
    if(key==='Conversation')return $r('app.media.pang_symbol_chat_filled');
    if(key==='Tools')return $r('app.media.pang_symbol_extension_filled');
    if(key==='PhoneTasks')return $r('app.media.pang_symbol_smartphone_filled');
    if(key==='General')return $r('app.media.pang_symbol_palette_filled');
    return $r('app.media.pang_symbol_info_filled');
  }
  private tileSoft(key:PangSettingsCategoryKey):ResourceColor{
    if(key==='Models')return $r('app.color.pang_shell_coral_soft');
    if(key==='Conversation')return $r('app.color.pang_shell_blue_soft');
    if(key==='Tools')return $r('app.color.pang_shell_amber_soft');
    if(key==='PhoneTasks')return $r('app.color.pang_shell_teal_soft');
    if(key==='General')return $r('app.color.pang_shell_rose_soft');
    if(key==='Assistant')return $r('app.color.pang_shell_violet_soft');
    if(key==='Permissions')return $r('app.color.pang_shell_green_soft');
    return $r('app.color.pang_shell_slate_soft');
  }
  private tileInk(key:PangSettingsCategoryKey):ResourceColor{
    if(key==='Models')return $r('app.color.pang_shell_coral_ink');
    if(key==='Conversation')return $r('app.color.pang_shell_blue_ink');
    if(key==='Tools')return $r('app.color.pang_shell_amber_ink');
    if(key==='PhoneTasks')return $r('app.color.pang_shell_teal_ink');
    if(key==='General')return $r('app.color.pang_shell_rose_ink');
    if(key==='Assistant')return $r('app.color.pang_shell_violet_ink');
    if(key==='Permissions')return $r('app.color.pang_shell_green_ink');
    return $r('app.color.pang_shell_slate_ink');
  }
  private stacked(minimum:number=288):boolean{
    return this.contentWidth-2*G.Lg<minimum||this.typeScale>1.3;
  }
  private open(key:PangSettingsCategoryKey):void{
    if(this.categories().some(category=>category.key===key)){
      if(this.query.length>0)this.clearSearch();
      if(key==='Computer'){this.controller?.openLinePage('DesktopBridgeSettings');return;}
      if(this.onOpenCategory)this.onOpenCategory(key);else this.localCategory=key;
    }
  }
  private openLocalEntry(row:string):void{
    const intent=localSettingEntryIntent(row,this.current(),this.available(),this.state.ready,this.state.busy);
    if(intent==='openCategory'){
      const category=localSettingEntryCategory(row);
      if(category!==null)this.open(category);
    }else if(intent==='openEntry'){
      switch(row){
        case 'pang_backup_inventory_title':this.onOpenBackupInventory?.();break;
        case 'pang_import_title':this.onOpenLocalImport?.();break;
        case 'pang_local_diag_title':this.onOpenLocalDiagnostics?.();break;
        case 'pang_role_title':this.onOpenLocalRoles?.();break;
        case 'ui_about_github_star_title':void openEtaLink(this.getUIContext().getHostContext() as common.UIAbilityContext,PANG_SOURCE_URL).catch(()=>{});break;
        default:this.onOpenHarmonyEntry?.(row);
      }
    }
  }
  private back():void{
    if(this.onBack)this.onBack();
    else if(this.localCategory!==''){this.localCategory='';this.query='';}
    else this.controller?.back();
  }
  @Builder private categoryTile(key:PangSettingsCategoryKey){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Stack(){Image(this.categoryIcon(key)).width(G.Xl).height(G.Xl).fillColor(this.tileInk(key)).accessibilityLevel('no')}
          .width(G.Xxxl).height(G.Xxxl).borderRadius(SH.Sm).backgroundColor(this.tileSoft(key))
        // SettingsCategoryRows measures after both the card and the row insets.
        if(this.stacked(288+2*G.Lg)){
          Column({space:G.Xxs*(1-this.largeSpacing())}){
            Text(this.categoryLabel(key)).fontSize(this.labelSize(T.RowTitle))
              .lineHeight(scaledTextLength(22,22,this.typeScale,42)).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.pang_text_primary')).width('100%')
            if(this.categoryValue(key)!==''){Text(this.categoryValue(key)).fontSize(this.labelSize(T.Footnote))
              .lineHeight(this.summaryLine(key))
              .letterSpacing(this.latinLabel(this.categoryValue(key))?(-0.45-0.3*this.largeSpacing())+'vp':'0vp').maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).margin({top:2*(1-this.largeSpacing())}).fontColor(key==='Permissions'&&this.missing>0?$r('app.color.eta_preference_blue'):$r('app.color.pang_text_secondary')).width('100%')}
          }.layoutWeight(1).alignItems(HorizontalAlign.Start)
        }else{
          Row({space:G.Sm}){
            Text(this.categoryLabel(key)).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
            if(this.categoryValue(key)!==''){Text(this.categoryValue(key)).fontSize(T.Footnote).letterSpacing(key==='Models'?'-0.45fp':'0fp').lineHeight('18fp').margin({top:2}).fontColor(key==='Permissions'&&this.missing>0?$r('app.color.eta_preference_blue'):$r('app.color.pang_text_secondary')).constraintSize({maxWidth:this.contentWidth*.42}).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})}
          }.layoutWeight(1)
        }
      }.width('100%').constraintSize({minHeight:this.touch(G.RowMinHeight)}).padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Sm})
    }.width('100%').padding(0).backgroundColor($r('app.color.eta_transparent')).id('pang-settings-category-'+key)
      .accessibilityText(this.categoryLabel(key)).onClick(()=>this.open(key))
  }
  @Builder private glyph(source:Resource){
    EtaPreferenceIcon({icon:source,color:$r('app.color.pang_text_secondary')})
  }
  @Builder private historyGlyph(){
    EtaPreferenceIcon({icon:$r('app.media.pang_symbol_history'),color:$r('app.color.eta_preference_blue')})
  }
  @Builder private foldGlyph(){
    EtaPreferenceIcon({icon:$r('app.media.task49_compress'),color:$r('app.color.eta_preference_blue')})
  }
  @Builder private turnStatsGlyph(){
    EtaPreferenceIcon({icon:$r('app.media.task49_query_stats'),color:$r('app.color.eta_preference_blue')})
  }
  private effortLabel(value:ReasoningEffort):Resource{
    switch(value){
      case 'off':return $r('app.string.eta_effort_off');
      case 'minimal':return $r('app.string.eta_effort_minimal');
      case 'low':return $r('app.string.eta_effort_low');
      case 'medium':return $r('app.string.eta_effort_medium');
      case 'high':return $r('app.string.eta_effort_high');
      case 'xhigh':return $r('app.string.eta_effort_xhigh');
      case 'max':return $r('app.string.eta_effort_max');
      default:return $r('app.string.conversation_title_settings_reasoning_provider_default');
    }
  }
  @Builder private effortRow(choices:ReasoningEffort[]){
    EtaDropdownPreference({controlId:'pang-settings-default-effort',separateValue:this.getUIContext().fp2px(1)>this.getUIContext().vp2px(1)*1.3,
      title:$r('app.string.settings_default_reasoning_effort'),
      isEnabled:this.state.ready&&!this.state.busy,hasLeading:true,startAction:()=>{this.glyph($r('app.media.task49_tune'))},
      items:choices.map((e:ReasoningEffort)=>new EtaDropdownItem(e,this.effortLabel(e))),
      selectedIndex:this.state.ready?(this.controller?.defaultEffortChoices().index??-1):-1,
      onSelectedIndexChange:(index:number)=>{if(choices[index])void this.controller?.setDefaultEffort(choices[index]);}})
  }
  @Builder private settingsRow(key:string){
    if(key==='ui_model_provider_e8c7f5'){
      EtaArrowPreference({controlId:'pang-settings-row-provider',title:$r('app.string.ui_model_provider_e8c7f5'),summary:this.providerSummary(),hasLeading:true,startAction:()=>{this.glyph($r('app.media.task49_cloud'))},onAction:()=>this.controller?.navigate('providers')})
    }else if(key==='ui_memory_b55ff5'){
      EtaArrowPreference({title:$r('app.string.ui_memory_b55ff5'),controlId:'pang-settings-row-memory',hasLeading:true,startAction:()=>{this.glyph($r('app.media.pang_symbol_menu_book'))},onAction:()=>this.controller?.openMemory()})
    }else if(key==='settings_startup_conversation'){
      EtaDropdownPreference({controlId:'settings-startup',title:$r('app.string.settings_startup_conversation'),
        isEnabled:this.state.ready&&!this.state.busy,hasLeading:true,startAction:()=>{this.historyGlyph();},
        items:[new EtaDropdownItem('new_conversation',$r('app.string.settings_startup_conversation_new')),
          new EtaDropdownItem('resume_last',$r('app.string.settings_startup_conversation_resume'))],
        selectedIndex:this.state.runtimePreferences.startupConversationMode==='new_conversation'?0:1,
        onSelectedIndexChange:(index:number)=>{
          if(index===0||index===1)void this.controller?.updateRuntimePreferences({startupConversationMode:index===0?'new_conversation':'resume_last'});
        }})
    }else if(key==='appearance_turn_stats'){
      EtaSwitchPreference({title:$r('app.string.appearance_turn_stats'),summary:$r('app.string.layout_appearance_turn_stats_summary'),checked:this.state.appearance.showTurnStats,isEnabled:this.state.ready&&!this.state.busy,hasLeading:true,startAction:()=>{this.turnStatsGlyph();},onCheckedChange:(visible:boolean)=>{void this.controller?.updateAppearance({showTurnStats:visible});}})
    }else if(key==='appearance_fold_process'){
      EtaSwitchPreference({controlId:this.state.appearance.foldFinishedProcess!==false?'settings-fold-on':'settings-fold-off',
        title:$r('app.string.appearance_fold_process'),summary:$r('app.string.layout_appearance_fold_process_summary'),
        checked:this.state.appearance.foldFinishedProcess!==false,isEnabled:this.state.ready&&!this.state.busy,
        hasLeading:true,startAction:()=>{this.foldGlyph();},
        onCheckedChange:(value:boolean)=>{void this.controller?.updateAppearance({foldFinishedProcess:value});}})
    }else if(key==='appearance_title'){
      EtaArrowPreference({controlId:'eta-appearance-open',title:$r('app.string.appearance_title'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_palette'))},onAction:()=>this.controller?.openAppearance()})
    }else if(key==='settings_default_reasoning_effort'){
      if((this.controller?.defaultEffortChoices().efforts.length??0)>1){
        this.effortRow(this.controller?.defaultEffortChoices().efforts??[])
      }else{
        EtaPreference({title:$r('app.string.settings_default_reasoning_effort'),
          summary:$r('app.string.conversation_title_settings_reasoning_unsupported'),
          isEnabled:false,hasLeading:true,startAction:()=>{this.glyph($r('app.media.task49_tune'))}})
      }
    }else if(key==='completion_review_setting'){
      EtaSwitchPreference({controlId:this.state.appearance.completionReviewEnabled?'pang-review-on':'pang-review-off',
        title:$r('app.string.completion_review_setting'),summary:$r('app.string.completion_review_setting_summary'),
        checked:this.state.appearance.completionReviewEnabled,isEnabled:this.state.ready&&!this.state.busy,
        hasLeading:true,startAction:()=>{this.glyph($r('app.media.task49_checklist'))},
        onCheckedChange:(enabled:boolean)=>{void this.controller?.updateAppearance({completionReviewEnabled:enabled});}})
    }else if(key==='ui_enable_web_browsing_tools_8b6b03'){
      EtaSwitchPreference({controlId:this.browserActive()?'web-master-on':'web-master-off',
        title:$r('app.string.ui_enable_web_browsing_tools_8b6b03'),
        summary:this.browserFailed?$r('app.string.settings_write_failed'):
          (this.controller?.ports.toolSettings?.loadFailed||this.controller?.ports.toolSettings?.credentialsLost?$r('app.string.web_tools_load_failed'):''),
        checked:this.browserActive(),isEnabled:this.state.ready&&!this.state.busy&&!this.browserSaving&&
          !this.controller?.ports.toolSettings?.loadFailed&&!this.controller?.ports.toolSettings?.credentialsLost,
        hasLeading:true,startAction:()=>{this.browserGlyph();},onCheckedChange:(enabled:boolean)=>{void this.setBrowserActive(enabled);}})
    }else if(key==='run_indicators_title'){
      EtaArrowPreference({controlId:'task-settings-run-indicators',title:$r('app.string.run_indicators_title'),
        summary:$r('app.string.task49_run_indicators_summary'),hasLeading:true,startAction:()=>{this.runIndicatorsIcon();},
        onAction:()=>{this.controller?.openAppearance();}})
    }else if(key==='settings_keep_screen_on'){
      TaskScreenPreference({screen:this.controller?.ports.taskScreen})
    }else if(key==='background_notifications_title'){
      SystemNotificationPreference({report:(stage:string)=>{this.controller?.log('app',stage,'');}})
    }else if(key==='appearance_task_completion_alerts'){
      EtaSwitchPreference({controlId:this.state.appearance.taskCompletionAlertsEnabled?'task-alert-on':'task-alert-off',
        title:$r('app.string.appearance_task_completion_alerts'),summary:$r('app.string.appearance_task_completion_alerts_summary'),
        checked:this.state.appearance.taskCompletionAlertsEnabled,isEnabled:this.state.ready&&!this.state.busy,hasLeading:true,
        startAction:()=>{this.taskNotificationsActiveIcon();},
        onCheckedChange:(enabled:boolean)=>{void this.controller?.updateAppearance({taskCompletionAlertsEnabled:enabled});}})
    }else if(key==='task37_show_locked'){
      TaskLockScreenPreference({notices:this.controller?.ports.chatNotifications})
    }else if(key==='settings_haptics_title'){
      HapticSetting49({controller:this.controller,hapticOn:this.state.appearance.hapticsEnabled!==false,
        available:this.state.ready&&!this.state.busy})
    }else if(key==='settings_language'){
      EtaDropdownPreference({controlId:'pang-settings-language',title:$r('app.string.settings_language'),summary:$r('app.string.eta_language_restart'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_language'))},
        items:[new EtaDropdownItem('default',$r('app.string.settings_language_system')),new EtaDropdownItem('en',$r('app.string.eta_language_english')),new EtaDropdownItem('zh-Hans',$r('app.string.eta_language_hans')),new EtaDropdownItem('zh-Hant',$r('app.string.eta_language_hant'))],selectedIndex:preferredLanguageIndex(this.state.language),onSelectedIndexChange:(index:number)=>{const choice=languageChoiceAt(index);if(choice!==null)void this.controller?.setLanguage(choice);}})
    }else if(key==='pang_backup_inventory_title'){
      EtaArrowPreference({title:$r('app.string.pang_backup_inventory_title'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_description'))},onAction:()=>this.openLocalEntry('pang_backup_inventory_title')})
    }else if(key==='pang_import_title'){
      EtaArrowPreference({title:$r('app.string.pang_import_title'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_description'))},onAction:()=>this.openLocalEntry('pang_import_title')})
    }else if(key==='pang_local_diag_title'){
      EtaArrowPreference({title:$r('app.string.pang_local_diag_title'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_bug_report'))},onAction:()=>this.openLocalEntry('pang_local_diag_title')})
    }else if(key==='pang_role_title'){
      EtaArrowPreference({title:$r('app.string.pang_role_title'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.pang_symbol_menu_book'))},onAction:()=>this.openLocalEntry('pang_role_title')})
    }else if(key==='phone_ops_title'){
      EtaArrowPreference({title:$r('app.string.phone_ops_title'),summary:$r('app.string.phone_ops_summary'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.pang_symbol_smartphone'))},onAction:()=>this.openLocalEntry('phone_ops_title')})
    }else if(key==='pang_probe_title'){
      EtaArrowPreference({title:$r('app.string.pang_probe_title'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_bug_report'))},onAction:()=>this.openLocalEntry('pang_probe_title')})
    }else if(key==='appearance_render_diagnostics'){
      EtaSwitchPreference({controlId:this.state.appearance.renderDiagnosticsEnabled?'render-enabled':'render-disabled',
        title:$r('app.string.appearance_render_diagnostics'),summary:$r('app.string.layout_appearance_render_diagnostics_summary'),
        checked:this.state.appearance.renderDiagnosticsEnabled===true,isEnabled:this.state.ready&&!this.state.busy,hasLeading:true,
        startAction:()=>{this.glyph($r('app.media.ic_rounded_bug_report'))},
        onCheckedChange:(enabled:boolean)=>{void this.controller?.updateAppearance({renderDiagnosticsEnabled:enabled});}})
    }else if(key==='background_diagnostics_title'){
      EtaArrowPreference({title:$r('app.string.background_diagnostics_title'),summary:$r('app.string.background_diagnostics_summary'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_bug_report'))},onAction:()=>this.openLocalEntry('background_diagnostics_title')})
    }else if(key==='ui_about_update_title'){
      AppUpdatePreference({source:this.controller?.ports.appUpdates,report:(stage:string)=>{this.controller?.log('app',stage,'');}})
    }else if(key==='ui_about_github_star_title'){
      EtaArrowPreference({title:$r('app.string.ui_about_github_star_title'),summary:$r('app.string.task49_github_source_hint'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_code'))},onAction:()=>this.openLocalEntry('ui_about_github_star_title')})
    }else if(key==='assistant_test_open'){
      EtaArrowPreference({controlId:'assistant-test',title:this.rowTitle(key),hasLeading:true,isEnabled:this.state.ready&&!this.state.busy,
        startAction:()=>{this.glyph($r('app.media.ic_rounded_mic'))},onAction:()=>{this.controller?.openAssistant49();}})
    }else if(linePageForSettingRow(key)!==null){
      EtaArrowPreference({controlId:'pang-settings-row-'+key,title:this.rowTitle(key),summary:key==='mcp_host_title'?$r('app.string.mcp_host_entry_summary'):this.rowSummary(key),hasLeading:true,startAction:()=>{this.glyph(this.lineIcon(key))},onAction:()=>this.openLinePage(key)})
    }else if(key==='ui_about_version_title'){
      EtaArrowPreference({title:$r('app.string.ui_about_version_title'),summary:this.state.appVersion,hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_info'))},onAction:():void=>{this.about.open();}})
    }
  }
  @Builder private sectionRows(rows:string[]){
    Column(){
      ForEach(rows,(key:string,index:number)=>{
        if(index>0){EtaPreferenceDivider()}
        this.settingsRow(key)
      },(key:string)=>key)
    }
  }
  @Builder private categoryCardRows(card:PangSettingsCategoryKey[]){
    Column(){ForEach(card,(key:PangSettingsCategoryKey)=>{this.categoryTile(key)},(key:PangSettingsCategoryKey)=>key)}
  }
  @State private editingBar:boolean=false;
  @Builder private editBar(){
    HubBarEditor({controller:this.controller,configured:this.state.appearance.barSlots,onClose:()=>{this.editingBar=false;}})
  }
  @Builder private usageRow(){
    EtaArrowPreference({controlId:'settings-home-usage',title:$r('app.string.pang_usage_title'),summary:$r('app.string.refine37_usage_summary'),hasLeading:true,startAction:()=>{this.glyph($r('app.media.ic_rounded_description'))},onAction:()=>{this.controller?.openLinePage('Usage');}})
    EtaPreferenceDivider()
    if(this.controller?.ports.appearance){
      Column(){
        EtaArrowPreference({controlId:'settings-home-bar',title:$r('app.string.hub_bar_title'),
          summary:barSummary(this.getUIContext(),this.state.appearance.barSlots),hasLeading:true,
          startAction:()=>{this.glyph($r('app.media.ic_rounded_dashboard'))},onAction:()=>{this.editingBar=true;}})
      }.width('100%').bindSheet($$this.editingBar,this.editBar,{height:SheetSize.FIT_CONTENT,showClose:false,
        backgroundColor:$r('app.color.eta_transparent')})
      EtaPreferenceDivider()
    }
    EtaSwitchPreference({controlId:'settings-shot',title:$r('app.string.ask_capture_setting'),
      summary:$r('app.string.ask_capture_detail'),checked:this.shotEnabled,
      onCheckedChange:(on:boolean)=>{this.shotEnabled=on;}})
    EtaPreferenceDivider()
    EtaArrowPreference({controlId:'settings-home-onboarding',title:$r('app.string.onboarding_title'),
      summary:$r('app.string.hub_me_onboarding_summary'),hasLeading:true,
      startAction:()=>{this.glyph($r('app.media.ic_rounded_verified_user'))},onAction:()=>this.controller?.openLinePage('Onboarding')})
  }
  @Builder private categorySections(category:PangSettingsCategory){
    ForEach(category.sections,(section:PangSettingsSection,index:number)=>{
      if(section.titleKey!==''){EtaPreferenceGroupTitle({title:this.rowTitle(section.titleKey)})}
      EtaPreferenceGroup({content:()=>{this.sectionRows(section.rows)}})
    },(section:PangSettingsSection,index:number)=>category.key+'-'+index)
  }
  private activity():SettingsActivity{
    const host=this.controller;
    const rows=host&&this.state.search?host.ports.chats.list():this.state.conversations;
    return settingsActivity(rows,(id:string)=>host?.runtime.active(id)??false,host?.ports.desktop?.snapshot().rows??[]);
  }
  private selectedDefault(option:AgentModelOptionUi):boolean{
    const doc=this.controller?.ports.profiles.document;
    return doc?.selectedId===option.providerId&&doc?.profiles.find(p=>p.id===option.providerId)?.model===option.modelId;
  }
  private async pick(option:AgentModelOptionUi):Promise<void>{
    if(!this.controller||(!this.choosing&&!this.menuOpen)||this.state.busy)return;
    this.saveFailed=false;
    if(await this.controller.chooseSettingsModel(option)){this.choosing=false;this.menuOpen=false;}
    else this.saveFailed=true;
  }
  @Builder private chooserHeading(){
      Row({space:G.Sm}){
        Text($r('app.string.hub_me_pick_default_model')).fontSize(T.Headline).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        Button($r('app.string.action_cancel')).id('settings-model-close').type(ButtonType.Normal)
          .fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.eta_transparent'))
          .constraintSize({minWidth:this.touch(),minHeight:this.touch()}).onClick(()=>{this.choosing=false;this.menuOpen=false;})
      }.width('100%')
      if(this.saveFailed){
        Text($r('app.string.settings_model_save_failed')).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).width('100%')
      }
  }
  @Builder private modelOption(item:AgentModelOptionUi,label:string){
              Button({type:ButtonType.Normal}){
                Row({space:G.Sm}){
                  Text(label).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
                  if(this.selectedDefault(item)){Image($r('app.media.ic_rounded_check')).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')}
                }.width('100%').constraintSize({minHeight:this.touch()}).padding({top:G.Sm,bottom:G.Sm})
              }.enabled(!this.state.busy).width('100%').backgroundColor($r('app.color.eta_transparent')).padding(0)
                .accessibilityText(label).accessibilitySelected(this.selectedDefault(item))
                .onClick(()=>{void this.pick(item);})
  }
  @Builder private modelMenu(){
    Column(){
      this.chooserHeading()
      Scroll(){
        Column(){
          ForEach(this.state.picker.providerGroups,(group:AgentModelProviderGroupUi,index:number)=>{
            if(index>0){EtaPreferenceDivider()}
            ForEach(group.models,(item:AgentModelOptionUi)=>{
              this.modelOption(item,this.state.picker.providerGroups.length>1?group.providerName+' · '+item.displayName:item.displayName)
            },(item:AgentModelOptionUi)=>JSON.stringify([item.providerId,item.modelId,item.displayName,this.selectedDefault(item)]))
          },(group:AgentModelProviderGroupUi)=>JSON.stringify([group.providerId,group.providerName,group.models.map((m:AgentModelOptionUi)=>m.id),this.modelName()]))
        }.width('100%')
      }.constraintSize({maxHeight:320}).width('100%')
    }.width(Math.min(360,this.contentWidth-2*G.Lg)).padding({left:G.Lg,right:G.Lg,bottom:G.Sm})
  }
  @Builder private defaultModels(){
    Column({space:G.Sm}){
      this.chooserHeading()
        Search({value:this.modelQuery,placeholder:$r('app.string.ui_search_model_df5586')}).id('settings-model-search')
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
          .onChange((value:string)=>{this.modelQuery=value;})
      if(filterModelGroups(this.state.picker,this.modelQuery).length===0){
        Text($r('app.string.page_no_matching_model_found_ae7e96')).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_secondary'))
      }
      List(){
        ForEach(filterModelGroups(this.state.picker,this.modelQuery),(group:AgentModelProviderGroupUi)=>{
          if(filterModelGroups(this.state.picker,this.modelQuery).length>1){ListItem(){Text(group.providerName).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).padding({top:G.Md}).width('100%')}}
          ForEach(group.models,(item:AgentModelOptionUi)=>{
            ListItem(){
              this.modelOption(item,item.displayName)
            }
          },(item:AgentModelOptionUi)=>JSON.stringify([item.providerId,item.modelId,item.displayName,this.selectedDefault(item)]))
        },(group:AgentModelProviderGroupUi)=>JSON.stringify([group.providerId,group.providerName,group.models.map((m:AgentModelOptionUi)=>m.id),this.modelName()]))
      }.width('100%').constraintSize({maxHeight:Math.max(96,
        sheetBodyLimit(this.contentHeight,usesMeasuredSheet(this.windowWidth)?this.pickerHeight:0,0.60)??0)})
    }.width('100%').padding({left:G.Lg,right:G.Lg,bottom:G.Lg})
  }
  @Builder private activityItem(value:number,label:Resource){
    if(this.stacked(284)){
      Row({space:G.Md}){
        Text(label).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
        Text(String(value)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
      }.width('100%').padding({left:G.Md,right:G.Md,top:6,bottom:6})
    }else{
      Column(){
        Text(String(value)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        Text(label).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
          .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
      }.layoutWeight(1).padding({left:G.Xs,right:G.Xs})
    }
  }
  @Builder private modelCard(stats:SettingsActivity){
    Button({type:ButtonType.Normal}){
      Column({space:G.Md}){
        Row({space:G.Sm}){
          Column({space:G.Xxs*(1-this.largeSpacing())}){
            Text($r('app.string.hub_me_default_model')).fontSize(T.Caption).lineHeight(scaledTextLength(14,14,this.typeScale,32)).translate({y:2*this.largeSpacing()}).fontColor($r('app.color.pang_text_secondary')).width('100%')
            Text(this.modelName()||$r('app.string.hub_me_no_model')).id('settings-default-name')
              .fontSize(this.labelSize(T.RowTitle)).lineHeight(scaledTextLength(20,20,this.typeScale,38))
              .letterSpacing(this.latinLabel(this.modelName())?'-0.5vp':'0vp').fontColor($r('app.color.pang_text_primary')).width('100%')
              .maxLines(this.stacked()?2:1).textOverflow({overflow:TextOverflow.Ellipsis})
          }.layoutWeight(1).alignItems(HorizontalAlign.Start)
          if(modelCount(this.state.picker)>0){
            Image($r('app.media.ic_chevron_down')).width(18).height(18).fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
          }
        }.width('100%')
        if(stats.today+stats.running+stats.desktop>0){
          Flex({direction:this.stacked(284)?FlexDirection.Column:FlexDirection.Row,alignItems:ItemAlign.Center}){
            this.activityItem(stats.today,$r('app.string.hub_me_today_conversations'))
            if(!this.stacked(284)){Column().width(G.Sm)}
            this.activityItem(stats.running,$r('app.string.hub_me_tasks_running'))
            if(!this.stacked(284)){Column().width(G.Sm)}
            this.activityItem(stats.desktop,$r('app.string.hub_me_today_desktop'))
          }.width('100%').padding({top:this.stacked(284)?G.Xs:10,bottom:this.stacked(284)?G.Xs:10}).id('settings-activity')
        }
      }.width('100%').constraintSize({minHeight:this.touch()}).padding({top:G.Sm,bottom:G.Sm})
    }.width('100%').padding(0).borderRadius(SH.Lg).backgroundColor($r('app.color.eta_transparent'))
      .id('settings-default-model').enabled(this.state.ready&&!this.state.busy&&!!this.controller)
      .onClick(()=>{
        const presentation=defaultModelPresentation(modelCount(this.state.picker));
        if(presentation==='providers'){this.controller?.navigate('providers');return;}
        this.modelQuery='';this.saveFailed=false;
        this.menuOpen=presentation==='menu';this.choosing=presentation==='sheet';
      })
      .bindPopup(this.menuOpen,{builder:this.modelMenu,placement:Placement.Bottom,enableArrow:false,
        popupColor:$r('app.color.pang_surface'),onStateChange:(event)=>{this.menuOpen=event.isVisible;}})
      .bindSheet($$this.choosing,this.defaultModels,{
        height:usesMeasuredSheet(this.windowWidth)?SheetSize.LARGE:SheetSize.FIT_CONTENT,
        onHeightDidChange:(h:number)=>{this.pickerHeight=h;},showClose:false,backgroundColor:$r('app.color.pang_surface')})
  }
  private clearSearch():void{
    this.getUIContext().getFocusController().clearFocus();
    this.query='';
  }
  @Builder private home(){
    Row({space:G.Sm}){
      Search({value:this.query,placeholder:$r('app.string.hig_settings_search')})
        .searchIcon({size:20}).placeholderFont({size:this.labelSize(T.Subhead)}).margin({left:2})
        .searchButton('').height(this.searchHeight()).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
        .onChange((value:string)=>{this.query=value;}).layoutWeight(1).id('pang-settings-search')
      if(this.query.length>0){
        Button($r('app.string.action_cancel')).id('pang-settings-cancel-search').type(ButtonType.Normal)
          .fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.eta_transparent'))
          .constraintSize({minWidth:this.touch(),minHeight:this.touch()}).padding(0).onClick(()=>this.clearSearch())
      }
    }.width('100%').height(Math.max(this.searchHeight(),this.touch())).constraintSize({minHeight:this.touch()})
      .padding({left:G.Lg,right:G.Lg}).margin({bottom:this.windowWidth>=600?14:16})
    if(this.query.trim().length===0){
      Column(){
        if(this.missing>0){
          Button({type:ButtonType.Normal}){
            Row({space:8}){
              Text($r('app.string.hub_me_permissions_pending',this.missing)).fontSize(this.labelSize(T.Subhead))
                .lineHeight(scaledTextLength(19.5,19.5,this.typeScale,40))
                .letterSpacing((-0.2*this.largeSpacing())+'vp').layoutWeight(1)
                .fontColor($r('app.color.eta_preference_blue'))
              Image($r('app.media.ic_chevron_down')).rotate({angle:-90}).width(16).height(16)
                .fillColor($r('app.color.eta_preference_blue')).accessibilityLevel('no')
            }.padding({top:8,bottom:8}).width('100%').constraintSize({minHeight:this.touch(44)})
          }.width('100%').padding(0).backgroundColor(Color.Transparent).id('settings-home-permissions')
            .onClick(()=>this.controller?.openLinePage('Permissions'))
        }
        this.modelCard(this.activity())
      }.width('100%').padding({left:G.Lg,right:G.Lg,bottom:G.Md})
      ForEach(settingsHomeCards(this.available()),(card:PangSettingsCategoryKey[],index:number)=>{
        Column(){EtaCard({color:$r('app.color.pang_surface'),content:()=>{this.categoryCardRows(card)}})}
          .width('100%').padding({left:G.Lg,right:G.Lg,bottom:G.Lg})
      },(card:PangSettingsCategoryKey[])=>card.join('|'))
      EtaPreferenceGroup({content:()=>{this.usageRow()}})
    }else{
      ForEach(this.filtered(),(category:PangSettingsCategory)=>{
        EtaPreferenceGroupTitle({title:this.categoryLabel(category.key)})
        EtaPreferenceGroup({content:()=>{this.sectionRows(category.sections.flatMap(group=>group.rows))}})
      },(category:PangSettingsCategory)=>category.key+':'+category.sections.map(group=>group.rows.join('/')).join('|'))
      if(this.filtered().length===0){
        // SettingsScreen.kt and ListEmptyState.kt @ bc970716, quiet pose.
        Column(){
          Image($r('app.media.pang_paw')).width(S.Dp56).height(S.Dp56).objectFit(ImageFit.Contain).accessibilityLevel('no')
          Text($r('app.string.hub_settings_search_empty')).fontSize(T.Headline).fontWeight(FontWeight.Medium)
            .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).margin({top:S.Dp16})
          Button($r('app.string.eta_clear_search')).id('pang-settings-clear-empty')
            .accessibilityText($r('app.string.eta_clear_search')).constraintSize({minHeight:S.Dp48})
            .backgroundColor($r('app.color.pang_control_fill')).fontColor($r('app.color.pang_text_primary'))
            .margin({top:S.Dp20}).onClick(()=>this.clearSearch())
        }.width('100%').padding({top:S.Dp32,bottom:S.Dp32,left:S.Dp24,right:S.Dp24})
      }
    }
  }
  @Builder private body(){
    Column(){
      if(this.current()===''){this.home()}
      else {ForEach(this.categoryRows(this.current()),(category:PangSettingsCategory)=>{this.categorySections(category)},(category:PangSettingsCategory)=>category.key)}
    }.width('100%').padding({top:this.current()!==''&&this.windowWidth<600?3.5:0}).onAreaChange((_old,area)=>{const next=Number(area.width);if(Number.isFinite(next)&&next>0&&next!==this.contentWidth)this.contentWidth=next;})
  }
  build(){MiuixScaffoldPage({compactTitle:this.windowWidth>=600,settingsInsets:this.windowWidth<600,
    settingsTitleBottom:4.5+3*this.largeSpacing(),chevronBack:true,capLargeHeading:true,title:this.current()===''?$r('app.string.action_settings'):this.categoryLabel(this.current()),largeTitleHorizontalPadding:G.Lg,alignContentTop:true,pageColor:$r('app.color.pang_grouped_canvas'),blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',content:()=>{this.body()},onBack:()=>this.back()})
    .onVisibleAreaChange([0,1],(visible:boolean)=>{if(visible){this.readTypeScale();this.refreshPermissions();}})
    .onAreaChange((_old,area)=>{this.contentHeight=Number(area.height);})}
}
