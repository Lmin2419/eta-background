// SkillRuntimeTest, SkillPackageInstallerTest, RunSkillToolsTest @ 263f2bc56.
import assert from 'node:assert/strict';
import test from 'node:test';
import {fixture,put,skill,zip} from '../../eta/support/skillFixture';
import {SkillResourceReader} from '../../../entry/src/main/ets/core/eta/skills/skillResourceReader';
import {SKILL_LIMITS} from '../../../entry/src/main/ets/core/eta/skills/skillTypes';
import {ActiveSkills} from '../../../entry/src/main/ets/core/pang/tools/activeSkills';
import {UserSkills,skillShareZip} from '../../../entry/src/main/ets/core/pang/tools/userSkills';
import {chatSkills} from '../../../entry/src/main/ets/core/pang/tools/chatSkills';
import {RunControl} from '../../../entry/src/main/ets/core/types';

test('invalid UTF-8, oversized and empty documents are manageable beside a readable skill',async()=>{
  const f=await fixture();
  await put(f,'valid','working');
  const invalid=new Map<string,Uint8Array>([['empty',new Uint8Array()],['noyaml',Buffer.from('# text')],
    ['oversized',Buffer.alloc(SKILL_LIMITS.maxSkillFileBytes+1)],['malformed',Uint8Array.of(0xc3,0x28)]]);
  for(const [id,bytes] of invalid){
    await f.fs.mkdir('skills/'+id);
    await f.fs.write('skills/'+id+'/SKILL.md',bytes);
  }
  await f.fs.mkdir('skills/denied');
  const list=f.fs.list.bind(f.fs);
  f.fs.list=async path=>{if(path==='skills/denied')throw Error('unreadable');return list(path);};
  const entries=await f.index.listSkillsForManagement(true);
  const reader=new SkillResourceReader(f.index);
  for(const id of [...invalid.keys(),'denied']){
    const item=entries.find(e=>e.id===id)!;
    assert.equal(item.readable,false,id);
    assert.equal(item.enabled,false,id);
    assert.equal(item.installed,true,id);
    assert.equal(await f.index.findInstalledSkill(id),null);
    await assert.rejects(f.index.setSkillEnabled(id,true),/INVALID_SKILL/);
    await assert.rejects(reader.load(item),/INVALID_SKILL_ROOT/);
    await assert.rejects(reader.listResources(item,'references'),/INVALID_SKILL_ROOT/);
  }
  assert.equal((await f.index.findInstalledSkill('valid'))?.readable,true);
  assert.equal(await f.index.deleteSkill('empty'),true);
  const result=await f.installer.installLocalZip(async()=>zip([['SKILL.md',skill('empty','repaired')]]));
  assert.equal(result.kind,'success');
  assert.equal((await f.index.findInstalledSkill('empty'))?.description,'repaired');
});

function memory(raw='[]'){
  return {read:async()=>raw,write:async(v:string)=>{raw=v;}};
}
const ok={id:'timer',name:'timer',description:'good',instructions:'reminders',active:true};
test('a damaged private row retains the original on unrelated writes and never reaches chat or sharing',async()=>{
  const damaged=[{...ok,id:'bad',instructions:' '},{...ok,id:'missing',instructions:null},
    {...ok,id:'oversized',instructions:'测'.repeat(175000)},{...ok,id:'invalid',references:[null]}];
  const store=memory(JSON.stringify([ok,...damaged]));
  const open=()=>new UserSkills(store,async()=>null);
  const users=open();
  await users.load();
  assert.equal(users.list().length,5);
  assert.equal(users.guidance(),'<skill id="timer">\nreminders\n</skill>');
  for(const row of users.list().slice(1)){
    assert.deepEqual(row,{id:row.id,name:row.id,active:false,readable:false,description:'',instructions:''});
    await assert.rejects(users.change(row.id,true),/INVALID_SKILL/);
    await assert.rejects(skillShareZip(row,{decode:()=>'',inflateRaw:async b=>b}),/INVALID_SKILL/);
  }
  await users.change('timer',false);
  assert.deepEqual(JSON.parse(await store.read()).slice(1),damaged);
  const reopened=open();await reopened.load();
  assert.equal(reopened.guidance(),'');
  await reopened.change('bad',null);
  assert.equal(reopened.list().length,4);
  await reopened.installReviewed([{...ok,id:'missing',name:'missing'}],reopened.version,'missing',true);
  const restored=open();await restored.load();
  assert.equal(restored.guidance(),'<skill id="missing">\nreminders\n</skill>');
});
test('only unchanged, initially available skills can be listed or loaded during a turn',async()=>{
  const users=new UserSkills(memory(JSON.stringify([ok,{...ok,id:'second',name:'second'}])),async()=>null);
  const builtin=new ActiveSkills(memory());
  await users.load();await builtin.load();
  const control=new RunControl(),chat=chatSkills(builtin,users);
  const read=(skillId:string)=>chat.device.execute('skills_read',{skillId},control);
  assert.equal((await read('skills/timer/SKILL.md')).ok,true);
  await users.change('second',false);await users.change('second',true);
  await users.installReviewed([{...ok,id:'new',name:'new'}],users.version,undefined,true);
  assert.equal((await read('timer')).ok,true);
  for(const id of ['new','second'])assert.equal((await read(id)).code,'NEXT_TURN_REQUIRED');
  const result=await chat.device.execute('skills_list',{},control);
  assert.equal(result.data?.count,1);
  assert.equal((await read('missing')).code,'NOT_FOUND');
  chat.device.invalidate?.();
  assert.equal((await read('timer')).code,'NEXT_TURN_REQUIRED');
  const next=chatSkills(builtin,users);
  assert.equal((await next.device.execute('skills_list',{},control)).data?.count,3);
});
