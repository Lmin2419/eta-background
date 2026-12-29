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
