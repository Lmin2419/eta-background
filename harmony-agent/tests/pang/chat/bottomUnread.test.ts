import test from 'node:test';
import assert from 'node:assert/strict';
import { resolveBottomUnread as unread } from '../../../entry/src/main/ets/core/eta/agentChatScrollPolicy';

test('A5 a reader away from the tail sees streaming activity even after the reply finishes', () => {
  let shown = unread(false, false, false, false);
  assert.equal(shown, false);
  shown = unread(shown, true, false, false);
  assert.equal(shown, true);
  assert.equal(unread(shown, false, false, false), true);
});

test('A5 reaching the end, resuming follow, or reopening a finished chat clears the indicator', () => {
  for (const streaming of [true, false]) {
    assert.equal(unread(true, streaming, false, true), false);
    assert.equal(unread(true, streaming, true, false), false);
    assert.equal(unread(false, streaming, true, true), false);
  }
  assert.equal(unread(false, false, false, false), false);
});

test('A5 layout can reveal that the final streamed chunk moved beyond the viewport after streaming ended', () => {
  assert.equal(unread(false, true, false, true), false);
  assert.equal(unread(false, false, false, false, true), true);
  assert.equal(unread(true, false, false, true, true), false);
  assert.equal(unread(false, false, true, false, true), false);
});
