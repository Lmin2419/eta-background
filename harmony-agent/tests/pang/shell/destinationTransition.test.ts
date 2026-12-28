import test from 'node:test';
import assert from 'node:assert/strict';
import { EtaShellNavigation, localPanelDestination, destinationSettingsCategory, ownsPaneMutation }
  from '../../../entry/src/main/ets/core/eta/etaShellNavigation';
import { PANG_SETTINGS_CATEGORY_KEYS } from '../../../entry/src/main/ets/core/pang/base/routeContract';

test('a popping category keeps the same destination after Back has cleared the local panel',()=>{
  const nav=new EtaShellNavigation();
  nav.push('settings');
  const saved=nav.eta.saveStack();
  for(const key of PANG_SETTINGS_CATEGORY_KEYS){
    assert.equal(nav.openSettingsCategory(key),true);
    const outgoing=localPanelDestination(nav.localPanel);
    assert.equal(nav.back(),true);
    assert.equal(nav.localPanel,null);
    assert.equal(localPanelDestination(nav.localPanel),'');
    assert.equal(destinationSettingsCategory(outgoing),key);
    assert.equal(nav.eta.saveStack(),saved);
    assert.equal(destinationSettingsCategory(outgoing+':Other'),'');
  }
  for(const bad of ['PangLocalSettingsCategory','Other:About','PangLocalSearch','PangLocalSettingsCategory:unknown']){
    assert.equal(destinationSettingsCategory(bad),'');
  }
});

test('replacing a category cannot repaint the outgoing page with the incoming category',()=>{
  const nav=new EtaShellNavigation();
  nav.push('settings');
  assert.equal(nav.selectWorkspaceSettingsCategory('Models'),true);
  const first=localPanelDestination(nav.localPanel);
  assert.equal(nav.selectWorkspaceSettingsCategory('About'),true);
  const second=localPanelDestination(nav.localPanel);
  assert.notEqual(first,second);
  assert.equal(destinationSettingsCategory(first),'Models');
  assert.equal(destinationSettingsCategory(second),'About');
  nav.push('backupInventory');
  assert.equal(nav.localPanel,null);
  assert.equal(destinationSettingsCategory(second),'About');
  assert.equal(nav.back(),true);
  assert.equal(localPanelDestination(nav.localPanel),second);
});

test('overlapping drawer, history and archive present a mutation on the active pane only',()=>{
  const nav=new EtaShellNavigation(),modes=['sidebar','history','archive'] as const;
  const owners=()=>modes.filter(mode=>ownsPaneMutation(mode,nav.localPanel));
  nav.drawer=true;
  assert.deepEqual(owners(),['sidebar']);
  assert.equal(nav.openHistory(),true);
  const history=localPanelDestination(nav.localPanel);
  assert.equal(history,'PangLocalHistory');
  assert.deepEqual(owners(),['history']);
  assert.equal(nav.openArchive(),true);
  assert.equal(localPanelDestination(nav.localPanel),'PangLocalArchive');
  assert.deepEqual(owners(),['archive']);
  assert.equal(nav.back(),true);
  assert.equal(localPanelDestination(nav.localPanel),history);
  assert.deepEqual(owners(),['history']);
  assert.equal(nav.back(),true);
  assert.equal(nav.drawer,true);
  assert.deepEqual(owners(),['sidebar']);
  assert.equal(nav.openLocalSearch(),true);
  assert.equal(localPanelDestination(nav.localPanel),'PangLocalSearch');
  assert.deepEqual(owners(),[]);
  assert.equal(nav.back(),true);
  assert.deepEqual(owners(),['sidebar']);
});
