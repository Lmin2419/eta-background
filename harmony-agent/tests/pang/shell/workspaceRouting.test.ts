// Ported from the settings-list replace semantics in AgentAppRoot.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
import test from 'node:test';
import assert from 'node:assert/strict';
import { EtaShellNavigation } from '../../../entry/src/main/ets/core/eta/etaShellNavigation';
import { workspaceAccessibleLabel, workspaceListPage, workspaceSettingsCategoryAllowed } from '../../../entry/src/main/ets/core/pang/shell/workspaceRouting';
import { createWorkspacePreviewFixture } from '../../../entry/src/main/ets/core/pang/shell/workspacePreviewFixture';
import { PANG_SETTINGS_CATEGORY_KEYS, PangSettingsCategoryKey } from '../../../entry/src/main/ets/core/pang/base/routeContract';
import { readFileSync,readdirSync } from 'node:fs';
test('candidate workspace route projection shows only actual chat/settings lists, never nested child list',()=>{
  assert.equal(workspaceListPage('chat',null,0),'chat');
  assert.equal(workspaceListPage('settings',null,0),'settings');
  assert.equal(workspaceListPage('settings',{kind:'settingsCategory',category:'Models'},0),'settings');
  for(const panel of [{kind:'localSearch'},{kind:'history'},{kind:'archive'}] as const)assert.equal(workspaceListPage('chat',panel,0),'none');
  assert.equal(workspaceListPage('settings',{kind:'settingsCategory',category:'Models'},1),'none');
  for(const screen of ['providers','provider','localImport','appearance','localRoles','tasks','projects','gallery'] as const)assert.equal(workspaceListPage(screen,null,0),'none');
});
test('explicit workspace category selection replaces a local category with one Back to its original Settings root',()=>{
  const n=new EtaShellNavigation();
  assert.equal(n.selectWorkspaceSettingsCategory('Models'),false);
  n.push('settings');
  const saved=n.eta.saveStack();
  assert.equal(n.selectWorkspaceSettingsCategory('Models'),true);
  assert.deepEqual(n.localPanel,{kind:'settingsCategory',category:'Models'});
  // Prior root-only contract remains intact.
  assert.equal(n.openSettingsCategory('About'),false);
  assert.equal(n.selectWorkspaceSettingsCategory('Models'),false);
  assert.equal(n.selectWorkspaceSettingsCategory('About'),true);
  assert.deepEqual(n.localPanel,{kind:'settingsCategory',category:'About'});
  assert.equal(n.eta.saveStack(),saved);
  assert.equal(n.back(),true);assert.equal(n.localPanel,null);assert.equal(n.screen,'settings');
  assert.equal(n.back(),true);assert.equal(n.screen,'chat');
});
test('workspace category intent rejects invalid keys, direct unavailable route, modal, and all nested settings children',()=>{
  const n=new EtaShellNavigation();n.push('settings');
  assert.equal(n.selectWorkspaceSettingsCategory('bad' as PangSettingsCategoryKey),false);
  for(const excluded of ['Computer','PhoneTasks','Tools','Assistant','Permissions'] as const)assert.equal(n.selectWorkspaceSettingsCategory(excluded),false);
  assert.equal(n.selectWorkspaceSettingsCategory('Models'),true);
  n.sheet='catalog';assert.equal(n.selectWorkspaceSettingsCategory('About'),false);n.back();
  assert.equal(n.linePages.open('ModelPresets'),true);assert.equal(n.selectWorkspaceSettingsCategory('About'),false);n.back();
  n.push('providers');assert.equal(n.selectWorkspaceSettingsCategory('About'),false);
  n.back();assert.deepEqual(n.localPanel,{kind:'settingsCategory',category:'Models'});
});
test('controller only replaces on actual user settings route; confirmation keeps ownership and draft remains untouched',async()=>{
  const fixture=createWorkspacePreviewFixture(),c=fixture.controller;
  assert.equal(c.selectWorkspaceSettingsCategory('About'),false);await c.initialize();
  c.draft('category draft');c.navigate('settings');
  assert.equal(c.selectWorkspaceSettingsCategory('Models'),true);
  c.requestPaneMutation(c.snapshot().chat.id,'delete');
  assert.equal(c.selectWorkspaceSettingsCategory('About'),false);
  assert.ok(c.snapshot().paneMutation);c.back();assert.equal(c.snapshot().paneMutation,null);
  assert.equal(c.selectWorkspaceSettingsCategory('About'),true);
  assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'About'});
  assert.equal(c.snapshot().chat.input,'category draft');assert.equal(fixture.transportAttempts(),0);
  c.back();assert.equal(c.snapshot().localPanel,null);assert.equal(c.snapshot().screen,'settings');
  c.back();assert.equal(c.snapshot().screen,'chat');
});
test('workspace accessibility context is distinct from the matching visible detail and drawer labels',()=>{
  assert.equal(workspaceAccessibleLabel('设置','模型与思考'),'设置 · 模型与思考');
  assert.equal(workspaceAccessibleLabel('最近对话','设置'),'最近对话 · 设置');
  assert.notEqual(workspaceAccessibleLabel('最近对话','设置'),'设置');
  assert.equal(workspaceAccessibleLabel('','English'),'English');
});

test('workspace new route allowlist contains only ordinary settings categories, preserving original settings category API',()=>{
  assert.deepEqual(PANG_SETTINGS_CATEGORY_KEYS.filter(workspaceSettingsCategoryAllowed),['Models','Conversation','General','About']);
  const nav=new EtaShellNavigation();nav.push('settings');
  assert.equal(nav.selectWorkspaceSettingsCategory('Models'),true);
  for(const excluded of ['PhoneTasks','Computer','Tools','Assistant','Permissions'] as const){
    assert.equal(nav.selectWorkspaceSettingsCategory(excluded),false);
    assert.deepEqual(nav.localPanel,{kind:'settingsCategory',category:'Models'});
  }
  nav.back();
  assert.equal(nav.openSettingsCategory('PhoneTasks'),true);
  assert.deepEqual(nav.localPanel,{kind:'settingsCategory',category:'PhoneTasks'});
});
test('accessibility heading and label use actual generated three-locale resources, without changing visible labels',()=>{
  const project=new URL('../../../',import.meta.url);
  const expected:Record<string,string[]>={
    base:['最近对话 · 设置','设置 · 模型与思考','设置 · 数据与关于'],
    en_US:['Recent conversations · Settings','Settings · Models & Thinking','Settings · Data & About'],
    zh_Hant:['最近對話 · 設定','設定 · 模型與思考','設定 · 資料與關於']
  };
  for(const [locale,labels] of Object.entries(expected)){
    const folder=new URL('entry/src/main/resources/'+locale+'/element/',project);
    const resources=new Map<string,string>();
    for(const entry of readdirSync(folder).filter(name=>name.endsWith('.json'))){
      const doc=JSON.parse(readFileSync(new URL(entry,folder),'utf8')) as {string?:{name:string;value:string}[]};
      for(const row of doc.string||[])resources.set(row.name,row.value);
    }
    // Direct ArkUI resources preserve the exact Android-derived visible copy
    // in every locale. The contextual label is not a second visible string.
    const pairs=[
      ['chat_new','fold37_recent','action_new_conversation'],
      ['chat_search','fold37_recent','hub_settings_search'],
      ['chat_settings','fold37_recent','route_settings'],
      ['settings_models','route_settings','settings_cat_models'],
      ['settings_conversation','route_settings','settings_conversation_memory'],
      ['settings_general','route_settings','settings_cat_general'],
      ['settings_about','route_settings','settings_cat_about']
    ];
    for(const [key,heading,row] of pairs){
      const actual=resources.get('pang_workspace_a11y_'+key);
      assert.equal(actual,workspaceAccessibleLabel(resources.get(heading)!,resources.get(row)!),locale+' '+key);
      assert.notEqual(actual,resources.get(row),locale+' '+key);
    }
    const actual=['chat_settings','settings_models','settings_about'].map(key=>resources.get('pang_workspace_a11y_'+key));
    assert.deepEqual(actual,labels,locale);
    assert.equal(resources.get('pang_workspace_a11y_chat_thread'),workspaceAccessibleLabel(resources.get('fold37_recent')!,'%1$s'),locale);
  }
  const list=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/shell/PangWorkspaceSettingsList.ets',import.meta.url),'utf8');
  const chat=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/shell/PangWorkspaceConversationList.ets',import.meta.url),'utf8');
  assert.match(list,/accessibilityText\(row\.accessibilityLabel\)/);
  assert.match(chat,/accessibilityText\(row\.accessibilityLabel\)/);
  for(const name of ['models','conversation','general','about'])assert.ok(list.includes("$r('app.string.pang_workspace_a11y_settings_"+name+"')"));
  for(const name of ['new','search','settings'])assert.ok(chat.includes("$r('app.string.pang_workspace_a11y_chat_"+name+"')"));
  assert.ok(chat.includes("$r('app.string.pang_workspace_a11y_chat_thread',title)"));
  assert.doesNotMatch(list,/resourceManager\.getStringSync/);
  assert.doesNotMatch(chat,/resourceManager\.getStringSync/);
});
