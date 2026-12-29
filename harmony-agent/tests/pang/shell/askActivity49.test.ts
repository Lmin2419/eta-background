import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import ts from 'typescript';

test('the real Want adapter sends ordered, unreadable and valid shares to the question card without importing ahead of confirmation',async()=>{
  const source=readFileSync(new URL('../../../entry/src/main/ets/platform/IncomingShare.ets',import.meta.url),'utf8');
  const js=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText;
  const api:{acceptShare?:(ctx:object,controller:object,want:object)=>void}={};
  const records:string[]=[];
  let finish:(rows:object[])=>void=()=>{};
  const first=new Promise<object[]>(resolve=>{finish=resolve;});
  const owner={async askShared(rows:{text:string}[],bundle:string){
    records.push(bundle+':'+(rows[0]?.text||'unreadable'));
  }};
  runInNewContext(js,{exports:api,require:(path:string)=>{
    if(!path.endsWith('/ShareInput'))throw Error(path);
    return {sharedRecords:async(want:{n:number})=>{
      if(want.n===0)return first;
      if(want.n===1)throw Error('broker');
      return [{text:'final'}];
    }};
  }});
  for(const n of [0,1,2])api.acceptShare!({applicationInfo:{name:'self'}},owner,{n});
  await new Promise(resolve=>setImmediate(resolve));
  assert.deepEqual(records,[]);
  finish([{text:'first'}]);
  await new Promise(resolve=>setImmediate(resolve));
  assert.deepEqual(records,['self:first','self:unreadable','self:final']);
});
