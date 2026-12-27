import test from 'node:test';
import assert from 'node:assert/strict';
import { zip,skill,codec } from '../../eta/support/skillFixture';
import { readSkill,UserSkills } from '../../../entry/src/main/ets/core/pang/tools/userSkills';

const decode=(b:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(b);
const read=(entries:[string,string][])=>readSkill(zip(entries),{...codec,decode});
test('ZIP skill reads a single instruction document, stays off until approved and persists replacement and deletion',async()=>{
  const item=await read([['demo/SKILL.md',skill('demo','instruction')],['demo/notes.txt','irrelevant']]);
  assert.equal(item.active,false);
  let raw='';
  const create=()=>new UserSkills({read:async()=>raw,write:async value=>{raw=value;}},async()=>item);
  const store=create();
  await store.change(item.id,item);assert.equal(store.guidance(),'');
  await store.change(item.id,true);assert.match(store.guidance(),/# demo/);assert.doesNotMatch(raw,/irrelevant/);
  const reopened=create();await reopened.load();assert.equal(reopened.guidance(),store.guidance());
  await reopened.change(item.id,{...item,instructions:'new',active:true});assert.equal(reopened.guidance(),'');
  await reopened.change(item.id,null);assert.deepEqual(reopened.list(),[]);
});
test('invalid paths, duplicate candidates and overrides of packaged Skills fail before storage',async()=>{
  for(const path of ['../SKILL.md','demo/other.md'])await assert.rejects(read([[path,skill('demo','test')]]));
  await assert.rejects(read([['SKILL.md',skill('skill-creator','test')]]));
  await assert.rejects(read([['a/SKILL.md',skill('a','a')],['b/SKILL.md',skill('b','b')]]));
});
