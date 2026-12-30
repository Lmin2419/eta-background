// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/roleplay/RoleplayRunContext.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { describeRole } from '../../../entry/src/main/ets/core/pang/library/characterHero';
import { defaultPersona,storyGuidance } from '../../../entry/src/main/ets/core/pang/library/story';
import { writeAndroidBackup, prepareAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { AgentMemoryRepository } from '../../../entry/src/main/ets/core/eta/memory/agentMemoryRepository';

function storage(){
  let value='';
  return {read:async()=>value,write:async(s:string)=>{value=s;}};
}
test('role card and user profile are frozen in a conversation, shared plot notes survive reopening, stale edits do not overwrite newer memories',async()=>{
  const disk=storage(),repo=new PangLocalRoleRepository(disk,()=>'bot');
  const {record}=await repo.save({name:'Book',description:'{{char}} and {{user}}'},null);
  await repo.savePersona({name:'Reader',description:'guest'});
  const story=await repo.story(record,true),plain=await repo.story(record,false);
  await repo.savePersona({name:'Another',description:'visitor'});
  assert.match(storyGuidance(story,''),/Book and Reader/);
  assert.doesNotMatch(storyGuidance(plain,''),/Reader|guest/);
  assert.equal(await repo.saveMemory(record.id,'page one',''),true);
  assert.equal(await repo.saveMemory(record.id,'stale',''),false);
  const reopened=new PangLocalRoleRepository(disk,()=>'other');
  assert.equal((await reopened.notes()).persona.name,'Another');
  assert.equal((await reopened.notes()).memories[0].memoryMd,'page one');
  await reopened.remove(record,true);
  assert.equal((await reopened.notes()).memories.length,0);
  assert.match(storyGuidance(story,''),/Book and Reader/);
  await assert.rejects(repo.story(record,true));
});
test('Home → settings → characters → start chat stores the binding and sends it only on the selected conversation with current plot-memory preference',async()=>{
  const c=previewController(true);await c.initialize();
  const repo=c.ports.localRoles!;
  const {record}=await repo.save({name:'Fixture',description:'story text'},null);
  await repo.savePersona({name:'Client',description:'guest'});
  await repo.saveMemory(record.id,'notes text','');
  const memory=new AgentMemoryRepository(storage(),async()=>'',storage());
  c.ports.memory=memory;
  const requests:string[]=[];
  c.ports.transport=()=>({cancel(){},async post(_url,_headers,body){requests.push(body);return JSON.stringify({choices:[{message:{role:'assistant',content:'done'},finish_reason:'stop'}]});}});
  c.ports.profiles.document.profiles[0].streaming=false;
  assert.equal(await c.startCharacterChat(record,true),false);
  c.navigate('settings');c.openSettingsCategory('Tools');
  assert.ok(c.openLinePage('Characters'));
  assert.ok(c.openLinePage('CharacterPersona'));c.back();
  assert.ok(c.openLinePage('CharacterEditor',record.id));c.back();
  assert.ok(c.openLinePage('CharacterDetail',record.id));
  assert.ok(c.openLinePage('CharacterMemory',record.id));c.back();
  assert.ok(await c.startCharacterChat(record,true));
  assert.equal(c.snapshot().screen,'chat');
  assert.equal(requests.length,0);
  const id=c.snapshot().chat.id;
  const send=async(chat:string)=>{c.runtime.start(chat,'hello','preview','示例模型');await c.runtime.idle();};
  await send(id);
  assert.match(requests[0],/story text/);assert.match(requests[0],/notes text/);assert.match(requests[0],/Client/);
  assert.equal(parseConversationDocument(JSON.stringify(c.ports.chats.snapshot())).conversations.find(x=>x.id===id)?.story?.characterId,record.id);
  await memory.setEnabled(false);
  await send(id);
  assert.match(requests[1],/story text/);assert.doesNotMatch(requests[1],/notes text/);
  await c.newConversation();
  await send(c.snapshot().chat.id);
  assert.doesNotMatch(requests[2],/story text|notes text|Client/);
  const raw=await writeAndroidBackup(c.ports.chats.snapshot(),c.ports.profiles.document,'',await repo.list(),
    {put:async()=>{},get:async()=>'',remove:async()=>{}},Date.now(),await repo.notes());
  const plan=prepareAndroidBackup(raw,()=> 'id');
  assert.equal(plan.chats.conversations.find(x=>x.id===id)?.story?.userName,'Client');
  assert.equal(plan.notebook?.memories[0].memoryMd,'notes text');
  assert.equal(plan.notebook?.persona.description,'guest');
});

test('turning off persona uses the localized default on the card and in the reopened conversation without changing the saved persona',async()=>{
  const c=previewController(true);await c.initialize();
  const repo=c.ports.localRoles!;
  const cardJson=JSON.stringify({data:{first_mes:'Hello {{user}}',alternate_greetings:['Welcome {{user}}']}});
  const {record}=await repo.save({name:'River',description:'Meet {{user}}',cardJson},null);
  await repo.savePersona({name:'Reader',description:'private notes'});
  for(const [label,expected] of [['User','User'],['使用者','使用者'],[' ','用户']]){
    c.navigate('settings');c.openSettingsCategory('Tools');
    assert.ok(c.openLinePage('Characters'));assert.ok(c.openLinePage('CharacterDetail',record.id));
    const detail=describeRole(record,defaultPersona(label));
    assert.equal(detail.description,'Meet '+expected);
    assert.equal(detail.greetings[1],'Welcome '+expected);
    assert.ok(await c.startCharacterChat(record,false,1,label));
    const id=c.snapshot().chat.id;
    const saved=parseConversationDocument(JSON.stringify(c.ports.chats.snapshot())).conversations.find(item=>item.id===id)!;
    assert.equal(saved.story?.userName,expected);assert.equal(saved.story?.userDescription,'');
    assert.equal(saved.turns[0].reply,detail.greetings[1]);
    assert.doesNotMatch(storyGuidance(saved.story!,''),/Reader|private notes/);
  }
  const on=await repo.story(record,true,'User');
  assert.equal(on.userName,'Reader');assert.equal(on.userDescription,'private notes');
});
