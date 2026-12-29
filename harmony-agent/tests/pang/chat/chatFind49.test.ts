// Ported from ChatFind.kt. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { ChatFindSession } from '../../../entry/src/main/ets/core/pang/chat/chatFind';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import type { Conversation } from '../../../entry/src/main/ets/core/conversations';

async function settled(session:ChatFindSession){
  for(let i=0;i<60&&session.snapshot().loading;i++)await new Promise(r=>setTimeout(r,15));
  assert.equal(session.snapshot().loading,false);
}
test('home find searches real turns newest first, preserves drafts and clears when returning to the conversation',async()=>{
  const c=previewController();await c.initialize();
  const id=c.snapshot().chat.id,repo=c.ports.chats;
  for(const request of ['Earth','Mars']){
    const {turnId}=await repo.begin(id,request,'demo','preview','chat');
    await repo.finish(id,turnId,'completed','See planet '+request);
  }
  c.draft('keep this draft');
  c.openChatFind('not selected');assert.equal(c.snapshot().chat.find,undefined);
  c.openChatFind(id);const find=c.findInChat!;
  find.edit('obsolete');find.edit('  pLaNeT ');await settled(find);
  const turns=repo.get(id)!.turns;
  assert.equal(c.snapshot().chat.find?.target,turns[1].id+'-assistant');
  assert.equal(c.snapshot().chat.find?.size,2);
  find.move(-1);assert.equal(find.snapshot().target,turns[0].id+'-assistant');
  find.move(1);assert.equal(find.snapshot().target,turns[1].id+'-assistant');
  find.edit('absent');await settled(find);
  assert.equal(find.snapshot().size,0);
  assert.equal(c.back(),true);assert.equal(c.snapshot().chat.find,undefined);
  assert.equal(c.snapshot().chat.input,'keep this draft');
  c.openChatFind(id);assert.equal(c.snapshot().chat.find?.query,'');
  await c.newConversation();assert.equal(c.snapshot().chat.find,undefined);
});
test('40 is a fetch batch, not a maximum, and failed searches can be retried',async()=>{
  const turns=Array.from({length:93},(_,i)=>({id:String(i),request:'term '+i,reply:'reply',reasoning:'term'}));
  let failed=true,revealed=0;
  const find=new ChatFindSession('chat',()=>{
    if(failed)throw Error('unavailable');
    return {id:'chat',turns} as Conversation;
  },n=>{revealed=n;},()=>{});
  find.edit('term');await settled(find);assert.equal(find.snapshot().failed,true);
  failed=false;find.retry();await settled(find);assert.equal(find.snapshot().size,40);
  for(let i=1;i<93;i++){find.move(1);if(find.snapshot().loading)await settled(find);}
  assert.equal(find.snapshot().size,93);assert.equal(find.snapshot().more,false);
  assert.equal(find.snapshot().target,'0-user');assert.equal(revealed,93);
  find.move(1);assert.equal(find.snapshot().target,'92-user');
  find.edit('reply');find.close();await settled(find);
  assert.equal(find.snapshot().size,0);assert.equal(find.snapshot().target,'');
});

test('lost layout target keeps the search open, isolates stale callbacks and can reveal the same hit again',async()=>{
  const c=previewController();await c.initialize();
  const id=c.snapshot().chat.id,repo=c.ports.chats;
  const {turnId}=await repo.begin(id,'North','demo','preview','chat');
  await repo.finish(id,turnId,'completed','North');
  c.draft('keep');c.openChatFind(id);
  const find=c.findInChat!;find.edit('north');await settled(find);
  const first=find.snapshot();find.move(1);
  assert.equal(find.unavailable(first.target,first.sequence),false);
  const current=find.snapshot();
  assert.equal(find.unavailable(current.target,current.sequence),true);
  assert.equal(find.unavailable(current.target,current.sequence),false);
  assert.equal(c.snapshot().chat.find?.query,'north');assert.equal(c.snapshot().chat.find?.failed,true);
  find.retry();await settled(find);
  assert.equal(find.snapshot().target,current.target);assert.notEqual(find.snapshot().sequence,current.sequence);
  assert.equal(find.snapshot().failed,false);assert.equal(c.snapshot().chat.input,'keep');c.closeChatFind();
});
