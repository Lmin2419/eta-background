// Covers Android CharacterEditorScreen.kt / CharacterCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { CharacterField,changeGreeting,characterField,editCharacter,setCharacterField,writeCharacter } from '../../../entry/src/main/ets/core/pang/library/characterDraft';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { editBook,writeBook } from '../../../entry/src/main/ets/core/pang/library/worldbook';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { prepareAndroidBackup,writeAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { storyProjection } from '../../../entry/src/main/ets/core/pang/library/story';

test('Imported v2 cards retain aliases, numeric primitives, worldbooks and unknown extensions on edit',()=>{
  const data={personality:123,first_mes:'hi',unknown:{a:true},tags:['alpha','','beta'],creatorcomment:'old',
    alternate_greetings:['zero','one','two'],extensions:{scripts:['untrusted()']},character_book:{name:'book',extra:true,entries:[]}};
  const raw=JSON.stringify({data,creatorcomment:'old',first_mes:'hi',spec:'chara_card_v2'});
  const initial=editCharacter(raw);
  assert.equal(writeCharacter(undefined,editCharacter()),undefined);
  assert.equal(writeCharacter(raw,initial),raw);
  assert.equal(initial.fields.tags,'alpha\n\nbeta');
  assert.equal(initial.fields.personality,'123');assert.equal(initial.fields.creator_notes,'old');
  let draft=changeGreeting(initial,1);
  draft=changeGreeting(draft,1,'replacement');draft=changeGreeting(draft,2,'extra');
  draft=setCharacterField(draft,'creator_notes','');draft=setCharacterField(draft,'first_mes','new');
  draft=setCharacterField(draft,'tags','a\r\n\r\nb');
  const result=JSON.parse(writeCharacter(raw,draft)!);
  assert.deepEqual(result.data.alternate_greetings,['zero','replacement','extra']);
  assert.deepEqual(initial.alternatives,['zero','one','two']);
  assert.deepEqual(result.data.tags,['a','','b']);assert.equal(result.first_mes,'new');
  assert.equal(result.data.first_mes,'new');assert.equal(result.creatorcomment,'');assert.equal(result.data.creatorcomment,'');
  assert.equal(result.data.personality,123);
  assert.deepEqual(result.data.unknown,data.unknown);assert.deepEqual(result.data.character_book,data.character_book);
  assert.deepEqual(result.data.extensions,data.extensions);
  assert.equal(editCharacter(JSON.stringify(result)).fields.creator_notes,'');
});
test('Advanced fields and many alternate greetings survive save, reopen, editing the embedded book and duplication',async()=>{
  let raw='',id=0;
  const storage={read:async()=>raw,write:async(next:string)=>{raw=next;}};
  const repo=new PangLocalRoleRepository(storage,()=> 'r'+(++id));
  let draft=editCharacter();
  for(const field of Object.keys(draft.fields) as CharacterField[]){
    draft=setCharacterField(draft,field,'{{char}} '+field+'\n{{user}}');
    assert.equal(characterField(draft,field),'{{char}} '+field+'\n{{user}}');
  }
  for(let i=0;i<240;i++)draft=changeGreeting(draft,i,'alternative '+i);
  const book=editBook();book.name='custom';
  const {record}=await repo.save({name:'Cass',description:'story',cardJson:writeBook(writeCharacter(undefined,draft),book)},null);
  const reopened=new PangLocalRoleRepository(storage,()=> 'r'+(++id));
  const saved=(await reopened.list())[0];
  assert.deepEqual(editCharacter(saved.cardJson),draft);
  const story=await reopened.story(saved,true);
  assert.deepEqual(editCharacter(story.cardSnapshotJson),draft);
  assert.equal(editBook(story.cardSnapshotJson).name,'custom');
  const duplicate=await reopened.duplicate(record,'Copy');
  assert.deepEqual(editCharacter(duplicate.record.cardJson),draft);
  await assert.rejects(reopened.save({name:'invalid',description:'',cardJson:'[]'},record));
  assert.equal((await reopened.list()).length,2);
});
test('Occurrence-specific role hints are applied after history without modifying source turns',()=>{
  const source=[{role:'system',content:'tools'},{role:'user',content:'question'},{role:'assistant',content:'answer'}];
  const projection=storyProjection({characterName:'Cass',characterId:'cass',userName:'Ken',userDescription:'',
    cardSnapshotJson:JSON.stringify({data:{extensions:{depth_prompt:{depth:1,prompt:'{{char}} depth',role:'assistant'}},post_history_instructions:'end {{user}}'}})})!;
  const projected=projection(source);
  assert.equal(projected[2].content,'Cass depth');assert.equal(projected[2].role,'assistant');
  assert.match(String(projected[4].content),/end Ken/);assert.equal(projected[4].role,'system');
  assert.equal(source.length,3);assert.equal(projection(source).length,5);
  assert.equal(storyProjection(),undefined);
});
test('From the library the model sees the frozen card prompts but never private credits or unsent alternates',async()=>{
  const c=previewController(true);await c.initialize();
  const repo=c.ports.localRoles!;
  const draft=editCharacter(JSON.stringify({personality:'kind',scenario:'on Mars',system_prompt:'You are {{char}}',
    mes_example:'Here we go',post_history_instructions:'speak as {{char}}',creator_notes:'internal note',alternate_greetings:['other greeting']}));
  const {record}=await repo.save({name:'Cass',description:'traveler',cardJson:writeCharacter(undefined,draft)},null);
  const requests:string[]=[];
  c.ports.transport=()=>({cancel(){},async post(_url,_headers,body){requests.push(body);return JSON.stringify({choices:[
    {message:{role:'assistant',content:'done'},finish_reason:'stop'}]});}});
  c.ports.profiles.document.profiles[0].streaming=false;
  c.navigate('settings');c.openSettingsCategory('Tools');assert.ok(c.openLinePage('Characters'));
  assert.ok(c.openLinePage('CharacterDetail',record.id));assert.ok(await c.startCharacterChat(record,true));
  await repo.save({name:'Cass',description:'traveler',cardJson:'{}'},record);
  async function send(text:string){c.runtime.start(c.snapshot().chat.id,text,'preview','示例模型');await c.runtime.idle();}
  await send('first');await send('then');
  assert.equal(requests.length,2);
  for(const body of requests){
    for(const value of ['kind','on Mars','You are Cass','Here we go','speak as Cass'])assert.ok(body.includes(value),value);
    assert.equal(body.split('speak as Cass').length,2);
    assert.doesNotMatch(body,/internal note|other greeting/);
    // RoleplayRunContext appends this instruction after history. Android's
    // OpenAiRequestMessages.collectInstructions then gathers system rows up front.
    const wire=JSON.parse(body).messages;
    assert.equal(wire[0].role,'system');
    assert.equal(wire.filter((row:{role:string})=>row.role==='system').length,1);
    assert.match(wire[0].content,/以下是角色补充设定，只约束人物表达，不改变真实工具权限与执行事实：\nspeak as Cass$/);
    assert.equal(wire.at(-1).role,'user');
    assert.equal(wire.at(-1).content,body===requests[0]?'first':'then');
    const projected=storyProjection(c.ports.chats.snapshot().conversations.find(item=>item.story)!.story)!(wire.slice(1));
    assert.match(String(projected.at(-1)!.content),/speak as Cass$/);
  }
  const snapshot=c.ports.chats.snapshot();
  assert.doesNotMatch(JSON.stringify(snapshot.conversations.find(item=>item.story)!.turns),/speak as Cass/);
  const raw=await writeAndroidBackup(snapshot,c.ports.profiles.document,'',await repo.list(),
    {put:async()=>{},get:async()=>'',remove:async()=>{}},Date.now(),await repo.notes());
  const restored=prepareAndroidBackup(raw,()=> 'restored');
  assert.deepEqual(editCharacter(restored.chats.conversations.find(item=>item.story)!.story!.cardSnapshotJson),draft);
  await c.newConversation();await send('normal');
  assert.doesNotMatch(requests[2],/speak as Cass|on Mars/);
});
test('The chosen greeting opens as one assistant message, expands the saved persona and survives Android backup',async()=>{
  const c=previewController(true);await c.initialize();
  const repo=c.ports.localRoles!;
  await repo.savePersona({name:'Sam',description:'reader'});
  const {record}=await repo.save({name:'Cass',description:'traveler',
    cardJson:JSON.stringify({first_mes:'Hi {{user}}',alternate_greetings:['','Welcome {{user}}, this is {{char}}']})},null);
  async function start(index:number,persona:boolean){
    c.navigate('settings');c.openSettingsCategory('Tools');assert.ok(c.openLinePage('Characters'));
    assert.ok(c.openLinePage('CharacterDetail',record.id));
    assert.ok(await c.startCharacterChat(record,persona,index));
    const id=c.snapshot().chat.id;
    return c.ports.chats.get(id)!;
  }
  const blank=await start(1,true);assert.equal(blank.turns.length,0);
  const fallback=await start(9,false);assert.equal(fallback.turns[0].reply,'Hi 用户');
  const chat=await start(2,true);
  assert.equal(chat.turns.length,1);assert.equal(chat.turns[0].reply,'Welcome Sam, this is Cass');
  assert.equal(chat.turns[0].deletedUser,true);assert.equal(chat.turns[0].request,'');
  assert.equal(chat.turns[0].id,'greeting-'+chat.id);
  const requests:string[]=[];
  c.ports.transport=()=>({cancel(){},async post(_url,_headers,body){requests.push(body);return JSON.stringify({choices:[
    {message:{role:'assistant',content:'done'},finish_reason:'stop'}]});}});
  c.ports.profiles.document.profiles[0].streaming=false;
  c.runtime.start(chat.id,'first','preview','示例模型');await c.runtime.idle();
  const messages=JSON.parse(requests[0]).messages;
  assert.deepEqual(messages.slice(-2).map((m:{role:string;content:string})=>[m.role,m.content]),
    [['assistant','Welcome Sam, this is Cass'],['user','first']]);
  const raw=await writeAndroidBackup(c.ports.chats.snapshot(),c.ports.profiles.document,'',await repo.list(),
    {put:async()=>{},get:async()=>'',remove:async()=>{}},Date.now(),await repo.notes());
  let n=0;
  const restored=prepareAndroidBackup(raw,()=> 'restored'+(++n));
  const greeting=restored.chats.conversations.flatMap(item=>item.turns).find(item=>item.reply==='Welcome Sam, this is Cass');
  assert.ok(greeting);assert.equal(greeting.deletedUser,true);assert.equal(greeting.request,'');
});
