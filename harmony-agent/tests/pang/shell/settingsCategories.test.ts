import assert from 'node:assert/strict';
import test from 'node:test';
import { PANG_SETTINGS_CATEGORIES, PANG_SETTINGS_HOME_CARDS, availableSettingsCategories, settingsHomeCards, searchSettings, availableShellSettingRows, localSettingEntryCategory, localSettingEntryIntent } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

test('the pinned Android nine categories and three home cards retain exact order',()=>{
  assert.deepEqual(PANG_SETTINGS_CATEGORIES.map(c=>c.key),['Models','Conversation','Tools','PhoneTasks','Computer','Assistant','Permissions','General','About']);
  assert.deepEqual(PANG_SETTINGS_HOME_CARDS,[['Models','Conversation','Tools'],['PhoneTasks','Computer','Assistant','Permissions'],['General','About']]);
  assert.equal(PANG_SETTINGS_CATEGORIES.find(c=>c.key==='Computer')?.direct,true);
  assert.deepEqual(PANG_SETTINGS_CATEGORIES[0].sections.map(s=>s.rows),[['ui_model_provider_e8c7f5','model_presets_title'],['settings_default_reasoning_effort','completion_review_setting']]);
  assert.deepEqual(PANG_SETTINGS_CATEGORIES[7].sections[0].rows,['appearance_title','settings_language','settings_haptics_title']);
});
test('only truly registered rows open categories; no empty or phantom card and no stray rows',()=>{
  const enabled=['ui_model_provider_e8c7f5','appearance_title','ui_about_version_title','not_an_android_row'];
  const categories=availableSettingsCategories(enabled);
  assert.deepEqual(categories.map(c=>c.key),['Models','General','About']);
  assert.deepEqual(settingsHomeCards(enabled),[['Models'],['General','About']]);
  assert.deepEqual(categories.flatMap(c=>c.sections.flatMap(s=>s.rows)),enabled.slice(0,3));
  assert.deepEqual(settingsHomeCards([]),[]);
});
test('search returns individual available rows, ordered by category, never unavailable names',()=>{
  const labels:Record<string,string>={'settings_cat_models':'Models & Thinking','ui_model_provider_e8c7f5':'Model providers','model_presets_title':'Model presets','settings_cat_general':'Appearance & General','appearance_title':'Theme','settings_language':'Language'};
  const enabled=['ui_model_provider_e8c7f5','appearance_title','settings_language'];
  const label=(key:string)=>labels[key]||'';
  assert.deepEqual(searchSettings(enabled,'Language',label).flatMap(c=>c.sections.flatMap(s=>s.rows)),['settings_language']);
  assert.deepEqual(searchSettings(enabled,'models',label).flatMap(c=>c.sections.flatMap(s=>s.rows)),['ui_model_provider_e8c7f5']);
  assert.deepEqual(searchSettings(enabled,'presets',label),[]);
  assert.deepEqual(searchSettings(enabled,'missing',label),[]);
});

test('safe existing local pages occupy only their fixed Android slot until the actual replacement is ready',()=>{
  const available=['pang_backup_inventory_title','pang_import_title','pang_local_diag_title','pang_role_title'];
  const list=availableSettingsCategories(available);
  assert.deepEqual(list.map(c=>c.key),['Tools','About']);
  assert.deepEqual(list[0].sections,[{titleKey:'settings_extensions',rows:['pang_role_title']}]);
  assert.deepEqual(list[1].sections,[{titleKey:'settings_sec_data',rows:['pang_backup_inventory_title','pang_import_title']},{titleKey:'settings_sec_diagnostics',rows:['pang_local_diag_title']}]);
  assert.deepEqual(availableSettingsCategories([...available,'data_backup_title','local_crashes_title','eta_characters']).flatMap(c=>c.sections.flatMap(g=>g.rows)),['eta_characters','data_backup_title','local_crashes_title']);
});

test('concrete existing local entry availability is independent; broad legacy state never enables a child',()=>{
  const base={memory:false,appearance:false,language:false};
  const initial=availableShellSettingRows(base);
  assert.deepEqual(availableShellSettingRows({...base,localData:true}),initial);
  assert.deepEqual(availableShellSettingRows({...base,localImport:true}),[...initial,'pang_import_title']);
  assert.deepEqual(availableShellSettingRows({...base,localBackup:true}),[...initial,'pang_backup_inventory_title']);
  assert.deepEqual(availableShellSettingRows({...base,localDiagnostics:true}),[...initial,'pang_local_diag_title']);
  assert.deepEqual(availableShellSettingRows({...base,localRoles:true}),[...initial,'pang_role_title']);
});
test('local-entry intent is exact and state guarded, root search only opens parent category',()=>{
  const rows=['pang_backup_inventory_title','pang_import_title','pang_local_diag_title','pang_role_title'];
  for(const row of rows){
    const category=localSettingEntryCategory(row);
    assert.equal(category,row==='pang_role_title'?'Tools':'About');
    assert.equal(localSettingEntryIntent(row,'',rows,true,false),'openCategory');
    assert.equal(localSettingEntryIntent(row,category!,rows,true,false),'openEntry');
    assert.equal(localSettingEntryIntent(row,category==='Tools'?'About':'Tools',rows,true,false),'none');
    assert.equal(localSettingEntryIntent(row,category!,rows,false,false),'none');
    assert.equal(localSettingEntryIntent(row,category!,rows,true,true),'none');
    assert.equal(localSettingEntryIntent(row,category!,[],true,false),'none');
  }
  assert.deepEqual(['phone_ops_title','pang_probe_title','background_diagnostics_title','ui_about_github_star_title'].map(localSettingEntryCategory),['PhoneTasks','PhoneTasks','About','About']);
  assert.equal(localSettingEntryCategory('unrecognized'),null);
  assert.equal(localSettingEntryIntent('unrecognized','',rows,true,false),'none');
});

test('phone operation, trial and run diagnostics stay reachable in their Android slots',()=>{
  const rows=availableShellSettingRows({memory:false,appearance:false,language:false,localDiagnostics:true,harmonyEntries:true,sourceLink:true});
  const list=availableSettingsCategories(rows);
  assert.deepEqual(list.map(c=>c.key),['Models','PhoneTasks','About']);
  assert.deepEqual(list[1].sections,[{titleKey:'',rows:['phone_ops_title','pang_probe_title']}]);
  assert.deepEqual(list[2].sections.map(g=>g.rows),[['pang_local_diag_title','background_diagnostics_title'],['ui_about_version_title','ui_about_github_star_title']]);
  assert.equal(settingsHomeCards(rows)[1][0],'PhoneTasks');
});

test('SettingsGroup strips whitespace and prioritizes matching titles and translated keywords over category matches',()=>{
  const labels:Record<string,string>={
    settings_cat_models:'Search settings',settings_cat_tools:'Tools',
    ui_model_provider_e8c7f5:'Model providers',settings_words_models:'API Key, OpenAI',
    route_mcp_servers:'MCP servers',settings_tools_list:'Search tools',mcp_host_title:'Host MCP',
    settings_words_backup:'Restore',data_backup_title:'Backup'
  };
  const available=['ui_model_provider_e8c7f5','route_mcp_servers','settings_tools_list','mcp_host_title'];
  const rows=(q:string)=>searchSettings(available,q,k=>labels[k]||'').flatMap(c=>c.sections.flatMap(s=>s.rows));
  assert.deepEqual(rows(' seAR ch '),['settings_tools_list','ui_model_provider_e8c7f5']);
  assert.deepEqual(rows('M C\tP'),['route_mcp_servers','mcp_host_title']);
  assert.deepEqual(rows('apikey'),['ui_model_provider_e8c7f5']);
  assert.deepEqual(rows('restore'),[]);
  assert.deepEqual(rows('tools'),['settings_tools_list','route_mcp_servers','mcp_host_title']);
});
