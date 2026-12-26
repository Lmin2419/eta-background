import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../entry/src/main/ets/core/foundation/previewFixture';

test('local import opens from settings and returns without changing existing selected draft or starting a model', async()=>{
 const c=previewController();await c.initialize();const id=c.snapshot().chat.id;
 c.draft('synthetic unsent draft');
 c.navigateHub('settings');c.navigate('localImport');
 assert.equal(c.snapshot().screen,'localImport');
 assert.equal(c.runtime.active(),false);
 assert.equal(c.snapshot().chat.id,id);
 assert.equal(c.back(),true);assert.equal(c.snapshot().screen,'settings');
 c.navigateHub('chat');
 assert.equal(c.snapshot().chat.input,'synthetic unsent draft');
 await c.flush();
});
