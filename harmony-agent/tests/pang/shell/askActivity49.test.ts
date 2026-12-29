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

type ShareWant={parameters?:Record<string,unknown>;uri?:string;type?:string};
interface RuntimeShare {sharedRecords(want:ShareWant):Promise<{text?:string;uri?:string;type?:string}[]>}
function sourceFor(target:'default'|'emulator',systemShare:object={}):RuntimeShare{
  const source=readFileSync('entry/src/'+target+'/ets/platform/ShareInput.ets','utf8');
  const js=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText;
  const api={} as RuntimeShare;
  runInNewContext(js,{exports:api,require:()=>({systemShare})});
  return api;
}
test('plain text already in the launch request works on a first launch without reading a file',async()=>{
  const want={parameters:{'ohos.want.params.text':'shared words'}};
  for(const target of ['default','emulator'] as const){
    let queried=false;
    const kit=sourceFor(target,{getSharedData:async()=>{queried=true;throw Error('unavailable');}});
    const rows=await kit.sharedRecords(want);
    assert.equal(rows[0].text,'shared words');assert.equal(queried,false);
  }
});
test('a declined system file share never treats raw launch parameters as a grant',async()=>{
  const kit=sourceFor('default',{getSharedData:async()=>{throw Error('permission denied');}});
  const parameters={'ohos.want.params.text':'caption','ohos.want.params.stream':'file://external/cache/failed'};
  await assert.rejects(kit.sharedRecords({parameters}),/permission denied/);
  await assert.rejects(kit.sharedRecords({uri:'file://external/cache/failed',parameters}),/permission denied/);
});
test('an empty broker response, a rejected record, and a valid neighbor are distinct',async()=>{
  const run=(rows:unknown[])=>sourceFor('default',{getSharedData:async()=>({getRecords:()=>rows})}).sharedRecords({});
  assert.equal((await run([])).length,0);
  const rows=await run([null,{get content(){throw Error('expired');}},
    {utd:'general.hyperlink',uri:'https://example.org/'},{content:'caption',utd:'general.plain-text'},
    {utd:'general.file',uri:'file://provider/documents/report'}]);
  assert.equal(rows.length,5);
  assert.equal(rows[0].uri,undefined);assert.equal(rows[1].text,undefined);
  assert.equal(rows[2].text,'https://example.org/');assert.equal(rows[3].text,'caption');
  assert.equal(rows[4].uri,'file://provider/documents/report');
});
