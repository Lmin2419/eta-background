// AgentAppRoot.kt and AdaptiveWorkspace.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { EtaShellNavigation } from '../../../entry/src/main/ets/core/eta/etaShellNavigation';
import { PANG_SETTINGS_CATEGORY_KEYS } from '../../../entry/src/main/ets/core/pang/base/routeContract';
import { availableSettingsCategories, availableShellSettingRows } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

const visible = availableSettingsCategories(availableShellSettingRows({memory:true,appearance:true,language:true,
  linePages:true,harmonyEntries:true,localDiagnostics:true,localBackup:true,runtimePreferences:true})).map(c=>c.key);

test('the complete workspace exposes all nine real destinations, replacing the current detail',()=>{
  assert.deepEqual(visible,PANG_SETTINGS_CATEGORY_KEYS);
  const routes = new EtaShellNavigation();
  assert.equal(routes.selectWorkspaceSettingsCategory('Tools',visible),false);
  routes.push('settings');
  const start = routes.eta.saveStack();
  for (const key of visible.filter(key=>key!=='Computer')){
    assert.equal(routes.selectWorkspaceSettingsCategory(key,visible),true);
    assert.deepEqual(routes.localPanel,{kind:'settingsCategory',category:key});
    assert.equal(routes.selectWorkspaceSettingsCategory(key,visible),false);
    assert.equal(routes.eta.saveStack(),start);
  }
  assert.equal(routes.selectWorkspaceSettingsCategory('Computer',visible),true);
  assert.deepEqual(routes.linePages.snapshot(),[{name:'DesktopBridgeSettings',argument:''}]);
  assert.equal(routes.selectWorkspaceSettingsCategory('Models',visible),false);
  assert.equal(routes.back(),true);
  assert.equal(routes.screen,'settings');
  assert.equal(routes.localPanel,null);
  assert.equal(routes.back(),true);
  assert.equal(routes.screen,'chat');
});

test('an unavailable row, busy modal or nested page never lets the left list steal navigation',()=>{
  const routes = new EtaShellNavigation();
  routes.push('settings');
  assert.equal(routes.selectWorkspaceSettingsCategory('Tools',['Models']),false);
  assert.equal(routes.selectWorkspaceSettingsCategory('Models',[]),false);
  routes.sheet='catalog';
  for (const key of visible)assert.equal(routes.selectWorkspaceSettingsCategory(key,visible),false);
  routes.back();
  assert.equal(routes.selectWorkspaceSettingsCategory('Assistant',visible),true);
  assert.equal(routes.linePages.open('SpeechSettings'),true);
  for (const key of visible)assert.equal(routes.selectWorkspaceSettingsCategory(key,visible),false);
  assert.deepEqual(routes.localPanel,{kind:'settingsCategory',category:'Assistant'});
});
