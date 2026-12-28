import test from 'node:test';
import assert from 'node:assert/strict';
import { resolveKeepBottomAnchored as keep } from '../../../entry/src/main/ets/core/eta/agentChatScrollPolicy';

test('A5 reading an expanded work card temporarily suppresses automatic end notifications', () => {
  assert.equal(keep(false, false, true, true), false);
  assert.equal(keep(false, false, false, true), false);
  assert.equal(keep(true, false, false, true), true);
  assert.equal(keep(false, true, true, true), true);
  assert.equal(keep(true, true, false, true), false);
  assert.equal(keep(false, false, true, false), true);
});
