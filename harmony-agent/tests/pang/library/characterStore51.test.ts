// CharacterLibraryStore.kt, CharacterLibraryScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { PangLocalRoleRepository,LocalRole } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { filteredLocalCharacters } from '../../../entry/src/main/ets/core/pang/library/characterPresentation';

const ids=(rows:LocalRole[])=>rows.map(row=>row.id);
const first={id:'a',name:'Acacia',description:'',cardJson:JSON.stringify({name:'Acacia',tags:['Garden']})};
const second={id:'b',name:'Birch',description:''};
const third={id:'c',name:'Cedar',description:''};
const before=[first,second,third];
function fixture(recent?:unknown){
 let value=JSON.stringify({version:1,roles:before,recent}),denied=false,writes=0,seq=1;
 const data={read:async()=>value,write:async(next:string)=>{if(denied)throw Error('test write');value=next;writes++;}};
 const open=()=>new PangLocalRoleRepository(data,()=>String(++seq));
 const screen=async(query='')=>ids(filteredLocalCharacters(await open().list(true),query));
 return {open,screen,read:data.read,deny:(on:boolean)=>{denied=on;},writes:()=>writes};
}

test('successful create, edit, copy and favorite move first within the correct section after a fresh open',async()=>{
 const f=fixture();
 assert.deepEqual(await f.screen(),['a','b','c']);assert.equal(f.writes(),0);
 const original=await f.open().save({name:'Dogwood',description:''},null,'d');
 assert.deepEqual(await f.screen(),['d','a','b','c']);
 assert.deepEqual(ids(original.display),await f.screen());
 assert.deepEqual(ids(original.records),['a','b','c','d']);
 const b=await f.open().save({...second,description:'revised'},second);
 assert.deepEqual(await f.screen(),['b','d','a','c']);assert.deepEqual(ids(b.display),await f.screen());
 const copy=await f.open().duplicate(first,'Acacia Copy','e');
 assert.deepEqual(await f.screen('garden'),['e','a']);assert.deepEqual(ids(copy.display),await f.screen());
 const c=await f.open().toggleFavorite(third);
 await f.open().toggleFavorite(first);
 assert.deepEqual(await f.screen(),['a','c','e','b','d']);assert.deepEqual(await f.screen('GARDEN'),['a','e']);
 await f.open().toggleFavorite(c.record);
 assert.deepEqual(await f.screen(),['a','c','e','b','d']);
 assert.deepEqual(ids(await f.open().list()),['a','b','c','d','e']);
 await assert.rejects(f.open().remove(c.record,true,true));
 const current=(await f.open().list()).find(r=>r.id==='c')!;
 await f.open().remove(current,true);
 assert.deepEqual(await f.screen(),['a','e','b','d']);assert.equal(f.writes(),7);
});

test('failed and stale edits never reorder the view and note changes preserve the most recent card',async()=>{
 const f=fixture();
 const b=(await f.open().save({...second,description:'changed'},second)).record;
 const saved=await f.read();
 await assert.rejects(f.open().toggleFavorite(second));f.deny(true);
 await assert.rejects(f.open().save({...third,name:'changed'},third));
 await assert.rejects(f.open().remove(first,true));assert.equal(await f.read(),saved);
 assert.deepEqual(await f.screen(),['b','a','c']);
 f.deny(false);await f.open().saveMemory('c','sample','');
 assert.deepEqual(await f.screen(),['b','a','c']);
 const left=await f.open().remove(first,true,true);assert.deepEqual(ids(left),['b','c']);
 await f.open().remove(b,true);assert.deepEqual(await f.screen(),['c']);
 assert.equal(Object.hasOwn(JSON.parse(await f.read()),'recent'),false);
});

test('invalid recent order never overwrites the original cards',async()=>{
 for(const recent of [null,{},['x'],['a','a'],[4]]){
  const f=fixture(recent),saved=await f.read();
  await assert.rejects(f.open().list(true));
  await assert.rejects(f.open().toggleFavorite(first));
  assert.equal(f.writes(),0);assert.equal(await f.read(),saved);
 }
});
