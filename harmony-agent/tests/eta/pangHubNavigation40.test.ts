import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../entry/src/main/ets/core/foundation/previewFixture';

test('four real local hub tabs preserve selected conversation and draft without stacking or sending', async () => {
  const c=previewController();
  await c.initialize();
  const id=c.snapshot().chat.id;
  c.draft('synthetic unsent draft');
  for (const tab of ['projects','gallery','tasks','settings','chat'] as const) {
    c.navigateHub(tab);
    assert.equal(c.snapshot().screen, tab);
    assert.equal(c.snapshot().chat.id,id);
    assert.equal(c.snapshot().chat.input,'synthetic unsent draft');
    assert.equal(c.runtime.active(),false);
    assert.ok(c.navigation.routes.length<=2);
    const before=c.navigation.eta.saveStack();
    c.navigateHub(tab);
    assert.equal(c.navigation.eta.saveStack(),before);
  }
  c.navigateHub('gallery');
  assert.equal(c.back(),true);
  assert.equal(c.snapshot().screen,'chat');
  assert.equal(c.snapshot().chat.input,'synthetic unsent draft');
  await c.flush();
});

test('read-only usage and explicit diagnostics return to actual settings without changing chat or draft', async () => {
  const c=previewController();
  await c.initialize();
  c.draft('synthetic local draft');
  const before=c.ports.chats.snapshot();
  c.navigate('settings');
  for (const page of ['localUsage','localDiagnostics'] as const) {
    c.navigate(page);
    assert.equal(c.snapshot().screen,page);
    assert.equal(c.back(),true);
    assert.equal(c.snapshot().screen,'settings');
    assert.deepEqual(c.ports.chats.snapshot(),before);
    assert.equal(c.snapshot().chat.input,'synthetic local draft');
    assert.equal(c.runtime.active(),false);
  }
  c.navigate('localDiagnostics');
  c.navigate('chat');
  assert.equal(c.snapshot().screen,'chat');
});

test('local backup inventory and role library remain settings destinations without model activity', async () => {
  const c=previewController();
  await c.initialize();
  c.draft('synthetic draft retained');
  const before=c.ports.chats.snapshot();
  c.navigate('settings');
  for (const page of ['localRoles','backupInventory'] as const) {
    c.navigate(page);
    assert.equal(c.snapshot().screen,page);
    assert.equal(c.back(),true);
    assert.equal(c.snapshot().screen,'settings');
    assert.equal(c.snapshot().chat.input,'synthetic draft retained');
    assert.deepEqual(c.ports.chats.snapshot(),before);
    assert.equal(c.runtime.active(),false);
  }
});
