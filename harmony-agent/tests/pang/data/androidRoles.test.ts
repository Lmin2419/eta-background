// CharacterBackupData.kt and CharacterRepository.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';

test('Android character metadata and sandbox-only avatar aliases survive reopen, edit and favorite',async()=>{
  const avatarKey='00000000-0000-0000-0000-000000000001.png~portrait.png';
  const cardJson=JSON.stringify({data:{name:'Guide',description:'text',first_mes:'Hello'}});
  let raw=JSON.stringify({version:1,roles:[{id:'r',name:'Guide',description:'text',cardJson,avatarKey}]});
  const open=()=>new PangLocalRoleRepository({async read(){return raw;},async write(v){raw=v;}},()=> 'another');
  const [original]=await open().list();
  const toggled=(await open().toggleFavorite(original)).record;
  assert.equal(toggled.avatarKey,avatarKey);
  const edited=(await open().save({name:'Guide',description:'updated'},toggled)).record;
  const story=await open().story(edited,false);
  assert.deepEqual(JSON.parse(story.cardSnapshotJson).data,{name:'Guide',description:'updated',first_mes:'Hello'});
  assert.equal(edited.avatarKey,avatarKey);
  await assert.rejects(open().save({...edited,avatarKey:'../foreign.png'},edited));
  await open().save({...edited,avatarKey:''},edited);
  assert.equal((await open().list())[0].avatarKey,undefined);
  await assert.rejects(open().save(edited,edited));
  raw=JSON.stringify({version:1,roles:[{...edited,avatarKey:'file:///private/other'}]});
  await assert.rejects(open().list());
});

test('Android role library accepts more than 128 characters and follows the Android 512 character name constraint',async()=>{
  const roles=Array.from({length:300},(_,i)=>({id:'r'+i,name:'r'.repeat(512),description:'d'.repeat(2100)}));
  let raw=JSON.stringify({version:1,roles});
  const repo=new PangLocalRoleRepository({async read(){return raw;},async write(v){raw=v;}},()=> 'another');
  assert.equal((await repo.list()).length,300);
  await assert.rejects(repo.save({name:'r'.repeat(513),description:''},null));
});
