import { test } from 'node:test';
import assert from 'node:assert/strict';
import { CloudSpeechStore,emptyCloud,SpeechCredentialsLost } from '../../../entry/src/main/ets/core/speech/cloudSpeech';

function create(){
  let index=0,alias='speech-missing',denied=false;
  const entries=new Map<string,string>();
  const store=new CloudSpeechStore({
    read:async()=>alias,
    write:async(value)=>{if(denied)throw Error('denied');alias=value;}
  },{
    get:async(name)=>entries.get(name)||'',
    put:async(name,value)=>{entries.set(name,value);},
    remove:async(name)=>{entries.delete(name);}
  },()=>String(++index));
  async function issue(){
    try{await store.read();}catch(error){assert.ok(error instanceof SpeechCredentialsLost);return error;}
    throw Error('expected unavailable credentials');
  }
  return {store,entries,issue,current:()=>alias,set:(value:string)=>{alias=value;},deny:()=>{denied=true;}};
}

test('unreadable speech credentials survive ordinary saves until an explicit reset',async()=>{
  const {store,entries,issue,current}=create();
  entries.set(current(),'partial data');
  const problem=await issue();
  await assert.rejects(store.save({key:'candidate'}),SpeechCredentialsLost);
  assert.equal(entries.get(current()),'partial data');
  await store.recover(problem);
  assert.deepEqual(await store.read(),emptyCloud());
  assert.equal(entries.size,1);
  await store.save({key:'replacement'});
  assert.equal((await store.read()).key,'replacement');
  await assert.rejects(store.recover(problem),/changed/);
  assert.equal((await store.read()).key,'replacement');
});

test('a transient key store failure or a pointer change never discards a valid account',async()=>{
  const {store,issue,entries,current,set}=create();
  const lost=await issue();
  entries.set(current(),JSON.stringify({...emptyCloud(),key:'available-again'}));
  await store.recover(lost);
  assert.equal((await store.read()).key,'available-again');
  set('speech-new');entries.set(current(),JSON.stringify({...emptyCloud(),key:'newer'}));
  await assert.rejects(store.recover(lost),/changed/);
  assert.equal((await store.read()).key,'newer');
});

test('segmented missing entry and failed recovery preserve the old pointer and encrypted fragments',async()=>{
  const {store,issue,entries,current,deny}=create();
  const name=current();
  entries.set(name,'parts:3');
  entries.set(name+'-0','{"key":"a');
  entries.set(name+'-2','b","international":false,"oss":{}}');
  const problem=await issue();
  deny();
  await assert.rejects(store.recover(problem),/denied/);
  assert.equal(current(),name);
  assert.equal(entries.size,3);
  assert.equal(entries.get(name+'-0'),'{"key":"a');
});

test('unreadable pointer errors do not expose credential recovery for another record',async()=>{
  const {store,set}=create();
  set('unexpected-pointer');
  await assert.rejects(store.read(),e=>!(e instanceof SpeechCredentialsLost));
});
