// CharacterLibraryScreen.kt and CharacterRepository.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { defaultCharacter } from '../../../entry/src/main/ets/core/pang/library/defaultCharacter';
import { filteredLocalCharacters } from '../../../entry/src/main/ets/core/pang/library/characterPresentation';
import { describeRole } from '../../../entry/src/main/ets/core/pang/library/characterHero';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { storyGreeting } from '../../../entry/src/main/ets/core/pang/library/story';

test('A fresh installation seeds Android’s original local character exactly once and never undoes deletion',async()=>{
  let state='',next=0;
  const storage={read:async()=>state,write:async(text:string)=>{state=text;}};
  const open=()=>new PangLocalRoleRepository(storage,()=>String(++next),defaultCharacter);
  const first=open();await Promise.all([first.ensureDefaultCharacter(),first.ensureDefaultCharacter()]);
  const records=await first.list();
  assert.equal(records.length,1);const role=records[0];
  assert.equal(role.name,'小满');assert.ok(role.description.includes('GRPO'));
  const card=describeRole(role);
  assert.equal(card.greetings.length,3);assert.equal(card.creator,'Eta');assert.equal(card.version,'1.0');
  assert.deepEqual(card.tags,['大模型','模型训练','元气']);
  assert.equal(storyGreeting(await first.story(role,true),2),card.greetings[2]);
  const existing=open();await existing.ensureDefaultCharacter();
  assert.deepEqual(await existing.list(),records);
  await existing.remove(role,true);
  const reopened=open();await reopened.ensureDefaultCharacter();
  assert.deepEqual(await reopened.list(),[]);
  const restored=await reopened.save(defaultCharacter(),null);
  assert.notEqual(restored.record.id,role.id);assert.equal(restored.record.cardJson,role.cardJson);
  assert.deepEqual(await open().list(),restored.records);
});
test('Failed seeding leaves first use retryable. Existing cards and a restored empty library are untouched',async()=>{
  let state='',fail=true;
  const storage={read:async()=>state,write:async(text:string)=>{if(fail)throw Error('write');state=text;}};
  const repo=new PangLocalRoleRepository(storage,()=> 'nova',defaultCharacter);
  await assert.rejects(repo.ensureDefaultCharacter(),/write/);assert.equal(state,'');
  fail=false;await repo.ensureDefaultCharacter();assert.equal((await repo.list()).length,1);
  state='{"version":1,"roles":[]}';await repo.ensureDefaultCharacter();assert.equal((await repo.list()).length,0);
  await repo.save({name:'Custom',description:'story'},null);
  const before=state;await repo.ensureDefaultCharacter();assert.equal(state,before);
});
test('Search includes literal tag fragments with the original favorite ordering. Descriptions remain private',()=>{
  const roles=['One','Two','Three'].map((name,index)=>({name,id:String(index),description:'private',favorite:index===1,
    cardJson:JSON.stringify({data:{tags:['Astronomy','夜空']}})}));
  assert.deepEqual(filteredLocalCharacters(roles,' astro ').map(row=>row.name),['Two','One','Three']);
  assert.equal(filteredLocalCharacters(roles,'夜空').length,3);
  assert.deepEqual(filteredLocalCharacters(roles,'private'),[]);
  assert.deepEqual(filteredLocalCharacters(roles,'astro.*'),[]);
});
