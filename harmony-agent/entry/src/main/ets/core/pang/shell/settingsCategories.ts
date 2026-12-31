// SettingsCategory.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSettingsCategoryKey } from '../base/routeContract';
import { linePageForSettingRow, linePageSettingRows } from '../base/linePages';
export type { PangSettingsCategoryKey } from '../base/routeContract';
export interface PangSettingsSection {
  readonly titleKey: string;
  readonly rows: string[];
}
export interface PangSettingsCategory {
  readonly key: PangSettingsCategoryKey;
  readonly titleKey: string;
  readonly summaryKey: string;
  readonly hue: string;
  readonly symbol: string;
  readonly sections: PangSettingsSection[];
  readonly direct: boolean;
}
function section(titleKey: string, ...rows: string[]): PangSettingsSection { return { titleKey, rows }; }
export const PANG_SETTINGS_CATEGORIES: readonly PangSettingsCategory[] = [
  {key:'Models',titleKey:'settings_cat_models',summaryKey:'settings_cat_models_summary',hue:'Coral',symbol:'NeurologyFilled',direct:false,sections:[
    section('','ui_model_provider_e8c7f5','model_presets_title'),section('settings_sec_thinking','settings_default_reasoning_effort','completion_review_setting')]},
  {key:'Conversation',titleKey:'settings_conversation_memory',summaryKey:'settings_cat_conversation_summary',hue:'Blue',symbol:'ChatFilled',direct:false,sections:[
    section('','settings_startup_conversation','conversation_title_settings_title'),section('settings_sec_replies','appearance_turn_stats','appearance_fold_process'),section('ui_memory_b55ff5','ui_memory_b55ff5','compaction_settings_title')]},
  {key:'Tools',titleKey:'settings_cat_tools',summaryKey:'settings_cat_tools_summary',hue:'Amber',symbol:'ExtensionFilled',direct:false,sections:[
    section('','settings_tools_list'),section('settings_sec_web','ui_enable_web_browsing_tools_8b6b03','web_tools_settings_title','image_gen_settings_title'),section('settings_extensions','route_skills','route_mcp_servers','mcp_host_title','ui_misc_route_subagents','eta_characters'),section('settings_sec_files','capability_workspace','ui_enable_terminal_file_tools_18bb43','ui_linux_tool_environment_314d22','route_terminal')]},
  {key:'PhoneTasks',titleKey:'settings_cat_phone',summaryKey:'settings_cat_phone_summary',hue:'Teal',symbol:'SmartphoneFilled',direct:false,sections:[
    section('','ui_enable_device_direct_tools_e2d595','route_scheduled_tasks'),section('settings_sec_speed','light_gui_round_effort_setting'),section('settings_sec_running','run_indicators_title','settings_keep_screen_on','bg_screen_main_wake_title'),section('settings_sec_notify','background_notifications_title','appearance_task_completion_alerts','task37_show_locked')]},
  {key:'Computer',titleKey:'desktop_title',summaryKey:'desktop_settings_entry_summary',hue:'Slate',symbol:'ComputerFilled',direct:true,sections:[section('','desktop_title')]},
  {key:'Assistant',titleKey:'settings_cat_assistant',summaryKey:'settings_cat_assistant_summary',hue:'Violet',symbol:'MicFilled',direct:false,sections:[
    section('','ui_eta_system_assistant_003e9b','native_assistant_title','assistant_test_open','ui_long_press_the_power_button_1958d0','ui_automatically_set_default_assistant_f86963'),section('settings_sec_overlay','assistant_overlay_settings_title','speech_settings_title','eta_more_assistant_settings')]},
  {key:'Permissions',titleKey:'settings_cat_permissions',summaryKey:'settings_cat_permissions_summary',hue:'Green',symbol:'VerifiedUserFilled',direct:false,sections:[
    section('','ui_permission_health_3048bb','onboarding_title','safety_title'),section('settings_sec_sensitive','ui_allow_reading_of_sensitive_device_information_feaec0','ui_allow_sensitive_device_operation_3d42ea'),section('settings_sec_system','ui_floating_window_permissions_076b77','ui_accessibility_enhancement_tools_8fd257','ui_enforce_accessibility_55e838','capability_enhancements')]},
  {key:'General',titleKey:'settings_cat_general',summaryKey:'settings_cat_general_summary',hue:'Rose',symbol:'PaletteFilled',direct:false,sections:[
    section('','appearance_title','settings_language','settings_haptics_title')]},
  {key:'About',titleKey:'settings_cat_about',summaryKey:'settings_cat_about_summary',hue:'Slate',symbol:'InfoFilled',direct:false,sections:[
    section('settings_sec_data','data_backup_title','task_evidence_storage'),section('settings_sec_diagnostics','local_crashes_title','background_diagnostics_title','appearance_render_diagnostics'),section('ui_about_bed172','ui_about_version_title','ui_about_update_title','ui_about_github_star_title')]},
];
export const PANG_SETTINGS_HOME_CARDS: readonly (readonly PangSettingsCategoryKey[])[] = [
  ['Models','Conversation','Tools'], ['PhoneTasks','Computer','Assistant','Permissions'], ['General','About']
];
// Temporary, real legacy local pages at the exact Android destination slot.
// Once the actual Android-equivalent route is available the old page is not duplicated.
const MIGRATION_ROWS:Record<string,string[]> = {
  'data_backup_title':['pang_backup_inventory_title','pang_import_title'],
  'local_crashes_title':['pang_local_diag_title'],
  // 鸿蒙专有的两页先住在「设备直达工具」的位置，并进 HarmonyLinkCard 后删掉。
  'ui_enable_device_direct_tools_e2d595':['phone_ops_title','pang_probe_title'],
  'eta_characters':['pang_role_title'],
};
export function availableSettingsCategories(available: readonly string[]): PangSettingsCategory[] {
  const rows=new Set(available);
  const result:PangSettingsCategory[]=[];
  for(const category of PANG_SETTINGS_CATEGORIES) {
    const sections=category.sections.map(group=>section(group.titleKey,...group.rows.flatMap(key=>rows.has(key)?[key]:(MIGRATION_ROWS[key]||[]).filter(legacy=>rows.has(legacy))))).filter(group=>group.rows.length>0);
    if(sections.length>0)result.push({...category,sections});
  }
  return result;
}
export function settingsHomeCards(available: readonly string[]): PangSettingsCategoryKey[][] {
  const keys=new Set(availableSettingsCategories(available).map(category=>category.key));
  return PANG_SETTINGS_HOME_CARDS.map(card=>card.filter(key=>keys.has(key))).filter(card=>card.length>0);
}
// SettingsGroup.kt, matchingSettings and SettingsWords @ bc970716.
// Resolve the words through the same locale as the displayed row. Only
// available entries participate, including Harmony's local diagnostics row.
const SETTING_WORDS:Record<string,string>={
  settings_keep_screen_on:'eta_settings_background',
  appearance_task_completion_alerts:'eta_settings_background',
  background_notifications_title:'eta_settings_background',
  task37_show_locked:'eta_settings_background',
  appearance_title:'settings_words_appearance',
  run_indicators_title:'settings_words_run_indicators',
  ui_permission_health_3048bb:'settings_words_permissions',
  safety_title:'settings_words_safety',
  desktop_title:'settings_words_computer',
  speech_settings_title:'settings_words_speech',
  ui_model_provider_e8c7f5:'settings_words_models',
  route_scheduled_tasks:'settings_words_scheduled',
  data_backup_title:'settings_words_backup',
  pang_backup_inventory_title:'settings_words_backup',
  pang_import_title:'settings_words_backup',
  pang_local_diag_title:'settings_words_diagnostics'
};
function normalizedSetting(text:string):string{return text.replace(/\s+/g,'').toLowerCase();}
export function searchSettings(available: readonly string[], query:string, label:(key:string)=>string): PangSettingsCategory[] {
  const term=normalizedSetting(query);
  const categories=availableSettingsCategories(available);
  if(!term)return categories;
  const direct:PangSettingsCategory[]=[];
  const related:PangSettingsCategory[]=[];
  for(const category of categories){
    const groupMatch=normalizedSetting(label(category.titleKey)).includes(term);
    const hits:string[]=[];
    const rest:string[]=[];
    for(const group of category.sections){
      for(const row of group.rows){
        const words=SETTING_WORDS[row];
        if(normalizedSetting(label(row)).includes(term)||(words&&normalizedSetting(label(words)).includes(term)))hits.push(row);
        else if(groupMatch)rest.push(row);
      }
    }
    // Android searchGroups flattens the original preference sections into
    // one group per category. Keep exact row matches first in that group.
    if(hits.length||rest.length){
      const target=hits.length?direct:related;
      target.push({...category,sections:[section('',...hits,...rest)]});
    }
  }
  return direct.concat(related);
}

export interface PangSettingsAvailability {
  readonly memory: boolean;
  readonly appearance: boolean;
  readonly language: boolean;
  readonly haptics?:boolean;
  /** Deprecated broad legacy flag: never enables any concrete child entry. */
  readonly localData?: boolean;
  readonly localImport?: boolean;
  readonly localBackup?: boolean;
  readonly localDiagnostics?: boolean;
  readonly localRoles?: boolean;
  /** 手机操作、试一试、导出运行诊断：本应用自己的页面，都接好了才显示。 */
  readonly harmonyEntries?: boolean;
  readonly appUpdates?:boolean;
  readonly sourceLink?: boolean;
  /** 各条线已经能打开的页面，对应的行自动出现。 */
  readonly linePages?: boolean;
  readonly runtimePreferences?:boolean;
  readonly runIndicators?:boolean;
  readonly defaultEffort?:boolean;
  readonly completionReview?:boolean;
  readonly browserTools?:boolean;
  readonly startupConversation?:boolean;
  readonly foldFinished?:boolean;
  readonly taskScreen?:boolean;
  readonly taskVisibility?:boolean;
  readonly storageCleanup?:boolean;
  readonly phone?:boolean;
  readonly workspace?:boolean;
}
export function availableShellSettingRows(value:PangSettingsAvailability):string[]{
  const rows=['ui_model_provider_e8c7f5','ui_about_version_title'];
  if(value.memory)rows.push('ui_memory_b55ff5');
  if(value.appearance)rows.push('appearance_title','appearance_turn_stats');
  if(value.appearance&&value.runIndicators)rows.push('run_indicators_title');
  if(value.runtimePreferences&&value.defaultEffort)rows.push('settings_default_reasoning_effort');
  if(value.appearance&&value.completionReview)rows.push('completion_review_setting');
  if(value.runtimePreferences&&value.startupConversation)rows.push('settings_startup_conversation');
  if(value.appearance&&value.foldFinished)rows.push('appearance_fold_process');
  if(value.browserTools)rows.push('ui_enable_web_browsing_tools_8b6b03');
  if(value.taskScreen)rows.push('settings_keep_screen_on');
  if(value.taskVisibility){
    rows.push('background_notifications_title');
    if(value.appearance)rows.push('appearance_task_completion_alerts');
    rows.push('task37_show_locked');
  }
  if(value.language)rows.push('settings_language');
  if(value.haptics)rows.push('settings_haptics_title');
  if(value.localBackup)rows.push('pang_backup_inventory_title');
  if(value.localImport)rows.push('pang_import_title');
  if(value.localDiagnostics)rows.push('pang_local_diag_title');
  if(value.appearance&&value.harmonyEntries)rows.push('appearance_render_diagnostics');
  if(value.localRoles&&(!value.linePages||!linePageForSettingRow('eta_characters')))rows.push('pang_role_title');
  if(value.harmonyEntries)rows.push('phone_ops_title','pang_probe_title','background_diagnostics_title');
  if(value.appUpdates)rows.push('ui_about_update_title');
  if(value.sourceLink)rows.push('ui_about_github_star_title');
  if(value.linePages&&value.runtimePreferences)rows.push('assistant_test_open');
  if(value.linePages)rows.push(...linePageSettingRows().filter(row=>(row!=='safety_title'||value.phone===true)&&(row!=='task_evidence_storage'||value.storageCleanup===true)&&(row!=='capability_workspace'||value.workspace===true)&&(row!=='eta_characters'||value.localRoles===true)&&((row!=='assistant_overlay_settings_title'&&row!=='compaction_settings_title'&&row!=='conversation_title_settings_title')||value.runtimePreferences===true)));
  return rows;
}

/** Fixed existing local destinations only; search may open the parent, never
 * perform a child operation. The actual callback must independently recheck
 * its own current application state and store. */
export function localSettingEntryCategory(row:string):PangSettingsCategoryKey|null {
  switch(row){
    case 'pang_backup_inventory_title': case 'pang_import_title': case 'pang_local_diag_title': case 'background_diagnostics_title': case 'ui_about_github_star_title':return 'About';
    case 'pang_role_title':return 'Tools';
    case 'phone_ops_title': case 'pang_probe_title':return 'PhoneTasks';
    default:return linePageForSettingRow(row)?PANG_SETTINGS_CATEGORIES.find(category=>category.sections.some(group=>group.rows.includes(row)))?.key||null:null;
  }
}
export type LocalSettingEntryIntent='none'|'openCategory'|'openEntry';
export function localSettingEntryIntent(row:string,current:PangSettingsCategoryKey|'',available:readonly string[],ready:boolean,busy:boolean):LocalSettingEntryIntent{
  const category=localSettingEntryCategory(row);
  if(!ready||busy||category===null||!available.includes(row))return 'none';
  if(current==='')return 'openCategory';
  return current===category?'openEntry':'none';
}
