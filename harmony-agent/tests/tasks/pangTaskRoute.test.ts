import test from 'node:test';
import assert from 'node:assert/strict';
import { EtaShellNavigation } from '../../entry/src/main/ets/core/eta/etaShellNavigation';

test('local task center is a distinct ephemeral route; return and restore never schedule anything', () => {
  const n = new EtaShellNavigation();
  n.drawer = true;
  const home = n.eta.saveStack();
  n.push('tasks');
  assert.equal(n.screen, 'tasks');
  assert.equal(n.eta.saveStack(), home);
  assert.equal(n.back(), true);
  assert.equal(n.screen, 'chat');
  assert.equal(n.drawer, true);
  n.push('tasks');
  n.push('probe');
  assert.equal(n.screen, 'probe');
  assert.equal(n.back(), true);
  assert.equal(n.screen, 'chat');
  n.push('tasks');
  assert.equal(n.restore(home), true);
  assert.equal(n.screen, 'chat');
});
