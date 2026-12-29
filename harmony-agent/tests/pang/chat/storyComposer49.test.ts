// Ported from ui/app/AgentAppState.kt and RoleplayConversationReducer.edit.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';

async function story(){
  const c=previewController(true);
  await c.initialize();
  const {record}=await c.ports.localRoles!.save({name:'Reader',description:'example'},null);
  c.navigate('settings');c.openSettingsCategory('Tools');
  assert.ok(c.openLinePage('Characters'));assert.ok(c.openLinePage('CharacterDetail',record.id));
  assert.ok(await c.startCharacterChat(record,false));
  let requests=0;
  c.ports.profiles.document.profiles[0].streaming=false;
  c.ports.transport=()=>({cancel(){},async post(){
    return JSON.stringify({choices:[{message:{role:'assistant',content:'answer '+(++requests)},finish_reason:'stop'}]});
  }});
  for(const text of ['one','two']){c.draft(text);await c.send();await c.runtime.idle();}
  assert.equal(requests,2);
  return {c,id:c.snapshot().chat.id,requests:()=>requests};
}
test('roleplay edits preserve the unsent draft and all subsequent messages without reissuing a request',async()=>{
  const {c,id,requests}=await story();
  const first=c.ports.chats.get(id)!.turns[0],second=c.ports.chats.get(id)!.turns[1];
  c.draft('before editing');
  for(const [suffix,value] of [['-user','new question'],['-assistant','new answer']]){
    c.editMessage(first.id+suffix);
    assert.equal(c.snapshot().chat.messageEdit?.preserveFollowingMessages,true);
    assert.ok(c.snapshot().chat.messages.some(m=>m.id===second.id+'-assistant'));
    c.draft('abandoned');c.cancelMessageEdit();assert.equal(c.snapshot().chat.input,'before editing');
    c.editMessage(first.id+suffix);c.draft(value);await c.send();
    assert.equal(c.snapshot().chat.messageEdit,null);
    assert.equal(c.snapshot().chat.input,'before editing');
    assert.ok(c.snapshot().chat.messages.some(m=>m.id===first.id+suffix&&'content' in m&&m.content===value));
    assert.equal(requests(),2);
  }
  const reopened=parseConversationDocument(JSON.stringify(c.ports.chats.snapshot())).conversations.find(x=>x.id===id)!;
  assert.equal(reopened.turns.length,2);
  assert.equal(reopened.turns[0].request,'new question');assert.equal(reopened.turns[0].reply,'new answer');
  assert.equal(reopened.turns[1].request,second.request);assert.equal(reopened.turns[1].reply,second.reply);
});
test('a stale editor cannot overwrite another revision or modify an unrelated conversation',async()=>{
  const {c,id,requests}=await story();
  const row=c.ports.chats.get(id)!.turns[0],mid=row.id+'-assistant';
  c.editMessage(mid);
  await c.ports.chats.editStoryText(id,mid,row.reply,'latest edit');
  c.draft('older edit');await c.send();
  assert.equal(c.ports.chats.get(id)?.turns[0].reply,'latest edit');
  assert.equal(c.snapshot().chat.input,'older edit');
  c.cancelMessageEdit();
  await c.newConversation();
  await assert.rejects(c.ports.chats.editStoryText(id,mid,'latest edit','wrong chat'));
  assert.equal(requests(),2);
});

test('rewriting an earlier character answer appends a candidate without deleting subsequent messages',async()=>{
  const {c,id,requests}=await story();
  const [first,second]=c.ports.chats.get(id)!.turns;
  c.draft('preserved');
  await c.requestMessageMutation(first.id+'-assistant','regenerate');
  await c.runtime.idle();await c.flush();
  assert.equal(c.snapshot().mutation,null);assert.equal(requests(),3);
  const after=c.ports.chats.get(id)!.turns;
  assert.equal(after.length,2);assert.equal(after[0].id,first.id);assert.deepEqual(after[1],second);
  assert.equal(after[0].reply,'answer 3');
  assert.deepEqual(after[0].replyCandidates,{original:'answer 1',candidates:['answer 1','answer 3'],selected:1});
  const message=c.snapshot().chat.messages.find(m=>m.id===first.id+'-assistant');
  assert.ok(message?.kind==='assistant'&&message.characterEditable&&message.candidateCount===2&&message.selectedCandidate===1);
  await c.chooseCandidate(id,first.id+'-assistant','answer 3',0);
  await c.chooseCandidate(id,first.id+'-assistant','answer 3',1);
  const reopened=parseConversationDocument(JSON.stringify(c.ports.chats.snapshot())).conversations.find(x=>x.id===id)!;
  assert.equal(reopened.turns[0].reply,'answer 1');
  assert.equal(reopened.turns[0].replyCandidates?.selected,0);
  assert.equal(reopened.turns[1].reply,second.reply);
  assert.equal(c.snapshot().chat.input,'preserved');assert.equal(requests(),3);
});
test('interrupted or failed character rewrites retain the original and never publish an incomplete candidate',async()=>{
  const {c,id}=await story(),repo=c.ports.chats,first=repo.get(id)!.turns[0];
  const pending=await repo.begin(id,first.request,first.modelLabel,repo.get(id)!.profileId,'chat','r1',first.id,[],null,true);
  assert.deepEqual(pending.context.messages,[]);
  await repo.progress(id,'r1','partial');
  const {ConversationRepository}=await import('../../../entry/src/main/ets/core/conversations');
  let raw=JSON.stringify(repo.snapshot());
  const fresh=new ConversationRepository({read:async()=>raw,write:async value=>{raw=value;}},()=> 'other');
  assert.equal(await fresh.load(),1);
  assert.equal(fresh.get(id)!.turns.length,2);assert.equal(fresh.get(id)!.turns[0].reply,first.reply);
  assert.equal(fresh.get(id)!.turns[0].rewriteInterrupted,true);
  assert.equal(raw.includes('partial'),false);
  await repo.finish(id,'r1','failed','incomplete','error');
  assert.equal(repo.get(id)!.turns[0].reply,first.reply);
  assert.equal(repo.get(id)!.turns[0].replyCandidates,undefined);
  await assert.rejects(repo.finish(id,'r1','completed','late'));
});
