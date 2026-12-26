import test from 'node:test';
import assert from 'node:assert/strict';
import { EtaShellNavigation } from '../../entry/src/main/ets/core/eta/etaShellNavigation';

test('local probe preserves the settings stack and is not restored automatically', () => {
  const n = new EtaShellNavigation();
  n.drawer = true;
  n.push('settings');
  const settings = n.eta.saveStack();
  n.push('probe');
  assert.equal(n.screen, 'probe');
  assert.equal(n.eta.saveStack(), settings);
  assert.equal(n.back(), true);
  assert.equal(n.screen, 'settings');
  n.push('probe');
  assert.equal(n.restore(settings), true);
  assert.equal(n.screen, 'settings');
  n.push('probe');
  n.appearance();
  assert.equal(n.screen, 'appearance');
  assert.equal(n.back(), true);
  assert.equal(n.screen, 'settings');
});
