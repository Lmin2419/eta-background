// Ported from agent/skill/SkillRuntimeTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { fixture,put,content,skill } from './support/skillFixture';
import { SkillIndexService } from '../../entry/src/main/ets/core/eta/skills/skillIndex';
import { BUILTIN_SKILLS } from '../../entry/src/main/ets/core/eta/skills/builtinSkills';
import { ActiveSkills } from '../../entry/src/main/ets/core/pang/tools/activeSkills';

// Android's bc970716 manifest has two ids. Keep the packaged Harmony catalog
// unchanged and exercise the actual transition from the three-id release.
const next=BUILTIN_SKILLS.filter(b=>b.id==='skill-creator'||b.id==='skill-installer');
const retired='self-improving-agent';

test('seedBuiltinSkillsRemovesRetiredBuiltinsWithoutTouchingUserSkills',async()=>{
  const f=await fixture();
  await f.index.seedBuiltinSkillsIfNeeded();
  await f.index.setSkillEnabled(retired,false);
  await put(f,'local-note','User notes');
  await f.index.registerUsers(['local-note']);
  const after=new SkillIndexService(f.fs,f.registry,next);
  assert.deepEqual((await after.listSkillsForManagement(true)).map(e=>e.id).sort(),['local-note','skill-creator','skill-installer']);
  assert.equal(await f.fs.kind('skills/'+retired),null);
  assert.equal((await f.registry.read())[retired],undefined);
  assert.equal(await content(f,'local-note'),skill('local-note','User notes'));
  assert.equal((await after.findInstalledSkill('local-note'))?.source,'user');
  const reopened=new SkillIndexService(f.fs,f.registry,next);
  assert.equal(await reopened.findInstalledSkill(retired),null);
});

test('a user-installed skill with the retired id stays in place, including on repeated refresh',async()=>{
  const f=await fixture();
  await put(f,retired,'User version');
  f.registry.state[retired]={source:'user',enabled:false,installState:'installed'};
  const after=new SkillIndexService(f.fs,f.registry,next);
  await after.seedBuiltinSkillsIfNeeded();
  const entry=(await after.listSkillsForManagement(true)).find(e=>e.id===retired);
  assert.equal(entry?.source,'user');
  assert.equal(entry?.enabled,false);
  assert.equal(await content(f,retired),skill(retired,'User version'));
});

test('retirement restores the old directory on registry failure and keeps existing notes when updating a manifest',async()=>{
  const f=await fixture();
  await f.index.seedBuiltinSkillsIfNeeded();
  const root='skills/skill-creator';
  await f.fs.mkdir(root+'/data');
  await f.fs.write(root+'/data/notes.md',f.fs.encode('preserve existing data\n'));
  await f.fs.write(root+'/SKILL.md',f.fs.encode(skill('skill-creator','Old English copy.')));
  const before=await content(f,retired);
  const after=new SkillIndexService(f.fs,f.registry,next);
  f.registry.failWrite=true;
  await assert.rejects(after.seedBuiltinSkillsIfNeeded(),/INJECTED_REGISTRY_FAILURE/);
  assert.equal(await content(f,retired),before);
  f.registry.failWrite=false;
  await after.seedBuiltinSkillsIfNeeded();
  assert.equal(await content(f,'skill-creator'),next.find(b=>b.id==='skill-creator')?.files.find(f=>f.path==='SKILL.md')?.content);
  assert.equal(f.fs.decode(await f.fs.read(root+'/data/notes.md',1024)),'preserve existing data\n');
});

test('the app enabled-id document forgets retired ids durably before the next switch is saved',async()=>{
  const writes:string[]=[];
  let raw='["older-built-in","skill-creator"]';
  const store={read:async()=>raw,write:async(text:string)=>{writes.push(text);raw=text;}};
  const skills=new ActiveSkills(store);
  await Promise.all([skills.load(),skills.set('skill-installer',true)]);
  assert.equal(writes[0],'["skill-creator"]');
  const reopened=new ActiveSkills(store);
  await reopened.load();
  assert.deepEqual(reopened.snapshot().sort(),['skill-creator','skill-installer']);
  assert.equal(writes.length,2);
  assert.doesNotMatch(raw,/older-built-in/);
});
