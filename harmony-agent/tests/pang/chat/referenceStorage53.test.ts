// Adapted from AgentConversationStore.kt and AgentMessageQueueReducer.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { userMessage,queuedMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { fromMessageRow,toMessageRow } from '../../../entry/src/main/ets/core/eta/storage/conversationCodec';
import { appendBackupMessages } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { decodeReferences,encodeReferences } from '../../../entry/src/main/ets/core/pang/chat/referenceTokens53';
const content='参考 @Alice';
const references=encodeReferences([{name:'Alice',text:'@Alice',start:3,chat:'conv-alice'}])!;
function file(){
  let raw='';
  return {async read(){return raw;},async write(next:string){raw=next;}};
}
test('draft ownership, offset changes, queue replay and fresh blank carry preserve references separately',async()=>{
  const disk=file(),first=new DraftRepository(disk);
  first.setMessage('a',content,undefined,references);
  first.setMessage('a','🙂 '+content);
  first.setMessage('b',content);
  first.showing('a');
  first.setQueue('b',[{...queuedMessage('queue-1',content),references}]);
  await first.flush();
  const next=new DraftRepository(disk);
  await next.load();next.carry('a','c');
  assert.equal(next.message('b').references,undefined);
  assert.equal(next.message('a').references,undefined);
  assert.equal(decodeReferences(next.message('c').references)[0].start,6);
  assert.equal(next.queue('b')[0].references,references);
  next.setMessage('c','🙂 参考 @Alicia');
  assert.equal(next.message('c').references,undefined);
});
test('user argumentsSummary survives storage and Android backup restore, stale labels and invalid JSON are ignored',()=>{
  const message={...userMessage('m',content),references};
  const row=toMessageRow(message,'c',1)!;
  assert.equal(row.argumentsSummary,references);
  assert.deepEqual(fromMessageRow(row),message);
  const backup={id:'a',type:'user',content,argumentsSummary:references};
  assert.equal(appendBackupMessages([backup],1)[0].references,references);
  assert.equal(appendBackupMessages([{...backup,content:'参考 @Ada'}],1)[0].references,undefined);
  assert.equal(appendBackupMessages([{...backup,argumentsSummary:'bad'}],1)[0].references,undefined);
});
test('offline pending and ordinary turns recover identifiers from committed storage',async()=>{
  const disk=file();
  let n=0;
  const repo=new ConversationRepository(disk,()=>String(++n));
  await repo.load();
  const id=await repo.create('p','chat');
  const waiting=await repo.waitForNetwork(id,content,[],undefined,references);
  assert.equal(repo.get(id)?.turns[0].references,references);
  const admitted=await repo.begin(id,content,'Example','p','chat','',waiting,[],undefined,false,references);
  await repo.finish(id,admitted.turnId,'completed','done');
  const fresh=new ConversationRepository(disk,()=>String(++n));
  await fresh.load();
  assert.equal(fresh.get(id)?.turns[0].references,references);
});
