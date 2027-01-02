import test from 'node:test';
import assert from 'node:assert/strict';
import { scanLibraryCatalog } from '../../entry/src/main/ets/core/pang/data/libraryCatalog';
import type { ChatTurn, ConversationDocument } from '../../entry/src/main/ets/core/conversations';
import { libraryReply, librarySize } from './pages/ScrollLibrarySource';

test('the scroll fixture creates 500 separate cards through the real catalog', async () => {
  const turns:ChatTurn[] = Array.from({length:librarySize}, (_, i) => ({
    id:'fixture-'+i,request:'',reply:libraryReply,mode:'chat',
    startedAt:1766450000000,endedAt:1766450000000,modelLabel:'',status:'completed',steps:[],notice:''
  }));
  const doc:ConversationDocument = {version:1,selectedId:'fixture',conversations:[{
    id:'fixture',title:'Library',profileId:'',mode:'chat',createdAt:1766450000000,updatedAt:1766450000000,turns
  }]};
  const catalog = await scanLibraryCatalog(doc, () => true);
  assert.equal(catalog?.complete, true);
  assert.equal(catalog?.entries.length, 500);
  assert.equal(new Set(catalog?.entries.map(item => item.id)).size, 500);
  assert.ok(catalog?.entries.every(item => item.reference.kind === 'table'));
});
