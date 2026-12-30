import test from 'node:test';
import assert from 'node:assert/strict';
import { skillProblem,displaySkillName } from '../../../entry/src/main/ets/core/pang/tools/skillNotices49';
import { ImportedSkill,UserSkills } from '../../../entry/src/main/ets/core/pang/tools/userSkills';
import { ActiveSkills } from '../../../entry/src/main/ets/core/pang/tools/activeSkills';

const item:ImportedSkill={id:'timer',name:'timer',description:'point in time',instructions:'remind',active:false};
test('classify validation, unsafe paths, limits, changed archives, protected names and unavailable storage independently',()=>{
  const expected:Record<string,string>={INVALID_ARCHIVE:'format',ARCHIVE_TOO_LARGE:'limit',TOO_MANY_ENTRIES:'limit',
    DUPLICATE_ENTRY:'unsafe',UNSAFE_ENTRY_PATH:'unsafe',NO_SKILL_FOUND:'missing',MULTIPLE_SKILLS_FOUND:'multiple',
    INVALID_SKILL:'manifest',PACKAGE_CHANGED:'changed',SKILL_CHANGED:'expired',SKILL_CONFLICT:'target',
    BUILTIN_CONFLICT:'builtin',SKILL_FILE_UNAVAILABLE:'read',INVALID_SKILL_LINK:'invalidImage',NO_SKILL:'unavailable',
    SKILL_BAD_SELECTION:'choose',INVALID_SKILLS:'registry',SKILL_RECOVERY_REQUIRED:'recovery'};
  for(const [key,kind] of Object.entries(expected))assert.equal(skillProblem(Error(key)),kind,key);
  assert.equal(skillProblem(Error('private details'),true),'store');
  assert.equal(displaySkillName('  Demo \r\nnot part of name'),'Demo');
  assert.equal(displaySkillName('a'.repeat(151)),'a'.repeat(80));
});
test('only a confirmed settings install enables a reviewed skill; opt-out, stale replacement, delete and reopen persist',async()=>{
  let raw='';
  const create=()=>new UserSkills({read:async()=>raw,write:async v=>{raw=v;}},async()=>null);
  const repo=create();await repo.load();
  const start=repo.version;
  await repo.installReviewed([item],start,undefined,true);
  const reopened=create();await reopened.load();assert.match(reopened.guidance(),/remind/);
  await assert.rejects(repo.installReviewed([item],start,item.id,true),/SKILL_CHANGED/);
  await reopened.installReviewed([item],reopened.version,item.id,false);assert.equal(reopened.guidance(),'');
  await reopened.change(item.id,null);
  await repo.load();assert.deepEqual(repo.list(),[]);
});
test('never overwrite a corrupt registry or silently activate stored instructions after read failure',async()=>{
  let raw='not json',writes=0;
  const storage={read:async()=>raw,write:async(_:string)=>{writes++;}};
  const user=new UserSkills(storage,async()=>null),builtin=new ActiveSkills(storage);
  await assert.rejects(user.load());await assert.rejects(builtin.load());
  assert.equal(user.unavailable,true);assert.equal(builtin.readFailed,true);
  await assert.rejects(user.change(item.id,item),/INVALID_SKILLS/);
  await assert.rejects(builtin.set('skill-creator',true),/INVALID_SKILLS/);
  assert.equal(writes,0);
  raw='[]';await user.load();await builtin.load();
  assert.equal(user.unavailable,false);assert.equal(builtin.readFailed,false);
});
test('interrupted install backs up the known-good registry once and verifies recovery across launches before allowing edits',async()=>{
  let scene='normal',backup='',raw=JSON.stringify([{...item,active:true}]);
  const original=raw;
  const open=()=>new UserSkills({read:async()=>raw,write:async v=>{
    if(scene==='rollback')throw Error('quota');
    if(scene==='partial'){raw='damaged';throw Error('lost');}
    raw=v;
  }},async()=>null,()=>{},{read:async()=>backup,write:async v=>{backup=v;}});
  const store=open();await store.load();scene='rollback';
  await assert.rejects(store.change(item.id,false),/quota/);assert.equal(backup,'');assert.equal(store.unavailable,false);
  scene='partial';await assert.rejects(store.change(item.id,false),/SKILL_RECOVERY_REQUIRED/);
  assert.equal(backup,original);assert.equal(store.guidance(),'');
  await assert.rejects(store.change(item.id,null),/INVALID_SKILLS/);
  const blocked=open();await assert.rejects(blocked.load());assert.equal(backup,original);
  scene='normal';await blocked.load();assert.equal(raw,original);assert.equal(backup,'');
  assert.equal(blocked.unavailable,false);assert.match(blocked.guidance(),/remind/);
});
test('a failed recovery write does not claim to have retained a backup',async()=>{
  let raw=JSON.stringify([item]);
  const store=new UserSkills({read:async()=>raw,write:async()=>{raw='bad';throw Error('quota');}},
    async()=>null,()=>{},{read:async()=>'',write:async()=>{throw Error('no space');}});
  await store.load();await assert.rejects(store.change(item.id,true),/INVALID_SKILLS/);
  assert.equal(store.unavailable,true);
});

test('after a failed refresh chat does not use stale bundled guidance before the user retries',async()=>{
  let denied=false,raw='',writes=0;
  const storage={read:async()=>{if(denied)throw Error('unavailable');return raw;},
    write:async(value:string)=>{writes++;raw=value;}};
  const registry=new ActiveSkills(storage,text=>new TextEncoder().encode(text));
  await registry.load();
  assert.deepEqual(registry.snapshot(),[]);
  await registry.set('skill-creator',true);
  assert.match(registry.guidance(),/skill-creator/);
  denied=true;
  await assert.rejects(registry.load(),/unavailable/);
  assert.equal(registry.readFailed,true);
  assert.equal(registry.guidance(),'');
  assert.deepEqual(registry.snapshot(),[]);
  assert.throws(()=>registry.share('skill-creator'),/INVALID_SKILLS/);
  await assert.rejects(registry.set('skill-creator',false),/INVALID_SKILLS/);
  assert.equal(writes,1);
  denied=false;
  await registry.load();
  assert.match(registry.guidance(),/skill-creator/);
  assert.deepEqual(registry.snapshot(),['skill-creator']);
  const reopened=new ActiveSkills(storage);
  await reopened.load();
  assert.deepEqual(reopened.snapshot(),['skill-creator']);
  assert.equal(writes,1);
});

test('empty registry, interrupted install, failed first rollback and reinstallation after a remount',async()=>{
  let payload='[]',backup='',writes=0,picks=0;
  const create=()=>new UserSkills({
    read:async()=>payload,write:async value=>{if(++writes<=2){payload='[';throw Error('WRITE_FAILED');}payload=value;}},
    async()=>{if(++picks===1)return Promise.reject();return item;},()=>{},
    {read:async()=>backup,write:async value=>{backup=value;}});
  const registry=create();
  await registry.load();
  await assert.rejects(registry.pick(),err=>skillProblem(err)==='read');
  assert.equal(registry.unavailable,false);
  assert.deepEqual(registry.list(),[]);
  const preview=await registry.pick();
  assert.ok(preview);
  await assert.rejects(registry.installReviewed([preview],registry.version,undefined,true),/SKILL_RECOVERY_REQUIRED/);
  assert.equal(backup,'[]');
  assert.equal(registry.unavailable,true);
  await assert.rejects(registry.load(),/WRITE_FAILED/);
  assert.equal(registry.unavailable,true);
  assert.equal(backup,'[]');
  await registry.load();
  assert.equal(registry.unavailable,false);
  assert.deepEqual(registry.list(),[]);
  assert.equal(backup,'');
  await registry.installReviewed([preview],registry.version,undefined,true);
  const reopened=create();
  await reopened.load();
  assert.deepEqual(reopened.list(),[{...item,active:true}]);
});
