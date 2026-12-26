// PANG 40: preserve actual existing navigation contract, never fabricate a UI route.
import test from 'node:test';
import assert from 'node:assert/strict';
import { EtaShellNavigation } from '../../entry/src/main/ets/core/eta/etaShellNavigation';
test('returning from settings opened in the sidebar restores that sidebar and can re-enter settings',()=>{
  const nav=new EtaShellNavigation();
  nav.drawer=true;
  nav.push('settings');
  assert.equal(nav.screen,'settings');
  assert.equal(nav.back(),true);
  assert.equal(nav.screen,'chat');
  assert.equal(nav.drawer,true,'back restores the original sidebar, not a second history tap');
  nav.push('settings');
  assert.equal(nav.screen,'settings');
  nav.push('providers');
  assert.equal(nav.screen,'providers');
  assert.equal(nav.back(),true);
  assert.equal(nav.screen,'settings');
});
