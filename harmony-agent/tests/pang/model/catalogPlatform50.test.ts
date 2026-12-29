// Exercise the production NetworkKit/ArkData adapter against a local stand-in only.
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import * as catalog from '../../../entry/src/main/ets/core/eta/communityCatalog';

const code=transpileModule(readFileSync('entry/src/main/ets/platform/EtaCommunityCatalog.ets','utf8'),
  {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
const raw=JSON.stringify({demo:{name:'Demo',npm:'@ai-sdk/openai-compatible',api:'https://example.invalid/v1',
  models:{one:{name:'One',tool_call:true,limit:{context:128000},modalities:{input:['text'],output:['text']}}}}});
const ok={responseCode:200,header:{'Content-Type':'application/json; charset=utf-8'},result:raw};
function host(){
  const state={cache:'',snapshot:raw,denied:new Set<string>(),closed:0,writes:0,
    respond:async():Promise<unknown>=>ok};
  function check(name:string){
    if(state.denied.has(name))throw Object.assign(Error('private request data'),{code:201});
  }
  const context={resourceManager:{getRawFileContent:async(name:string)=>{
    check('asset');
    return new TextEncoder().encode(name==='catalog/models-dev-api.json'?state.snapshot:'{}');
  }}};
  const db={read:async()=>{check('read');return state.cache;},
    write:async(_:string,data:string)=>{check('write');state.cache=data;state.writes++;}};
  const modules:Record<string,object>={
    '../core/eta/communityCatalog':catalog,
    '@kit.ArkTS':{util:{TextDecoder:{create:()=>({decodeToString:(data:Uint8Array)=>new TextDecoder("utf-8",{fatal:true}).decode(data)})}}},
    '@kit.NetworkKit':{http:{RequestMethod:{GET:0},HttpDataType:{STRING:0},createHttp:()=>{
      check('create');
      return {request:async()=>{check('request');return state.respond();},destroy:()=>{state.closed++;check('destroy');}};
    }}}
  };
  const exports={} as {EtaCommunityCatalog:new(context:object,db:object)=>catalog.CommunityCatalogPort};
  runInNewContext(code,{exports,require:(key:string)=>{assert.ok(modules[key],key);return modules[key];}});
  const port=new exports.EtaCommunityCatalog(context,db);
  const errors:string[]=[];
  const repo=new catalog.CommunityCatalogRepository(port,()=>100,(name,detail)=>errors.push(name+' '+detail));
  const store=new catalog.CommunityCatalogStore(repo,async()=>'provider',()=>{});
  return {state,repo,store,errors};
}
test('catalog first open reads the package, rejects a damaged cache timestamp and reopens refreshed data offline',async()=>{
  const {state,repo,errors}=host();
  assert.equal((await repo.loadLocal()).source,'snapshot');
  for(const bad of ['{}','{',JSON.stringify({raw,fetchedAt:'yesterday'}),JSON.stringify({raw,fetchedAt:-1})]){
    state.cache=bad;
    assert.equal((await repo.loadLocal()).source,'snapshot');
  }
  assert.equal(errors.length,4);
  state.denied.add('read');
  assert.equal((await repo.loadLocal()).source,'snapshot');
  state.denied.clear();
  assert.equal((await repo.refresh()).source,'online');
  state.denied.add('asset');
  const saved=await repo.loadLocal();
  assert.equal(saved.source,'cache');assert.equal(saved.fetchedAt,100);
});
test('empty first-launch package or denied SDK request retains a recoverable state without publishing private errors',async()=>{
  const {state,store,errors}=host();
  state.snapshot='';
  await store.ensureLoaded();
  assert.equal(store.state.loadError,true);
  state.snapshot=raw;await store.ensureLoaded();
  assert.equal(store.state.loadError,false);
  const original=store.state.catalog;
  for(const point of ['create','request','write']){
    state.denied.add(point);
    await store.refresh();
    assert.equal(store.state.catalog,original);
    assert.equal(store.state.failureKind,point==='write'?'io':'generic');
    assert.equal(store.state.refreshing,false);
    assert.doesNotMatch(JSON.stringify([errors,store.state.refreshError]),/private request data/);
    state.denied.clear();
  }
  assert.equal(state.writes,0);
  state.denied.add('destroy');
  await store.refresh();
  assert.equal(store.state.catalog?.source,'online');
  assert.equal(store.state.refreshError,'');
  assert.equal(state.writes,1);
});
test('malformed and empty HTTP responses cannot replace the cached directory',async()=>{
  const {state,store}=host();
  await store.ensureLoaded();
  for(const value of [null,{}, {...ok,result:''},{...ok,header:null},{...ok,result:'{}'}]){
    state.respond=async()=>value;
    await store.refresh();
    assert.equal(store.state.failureKind,'format');
    assert.equal(store.state.catalog?.source,'snapshot');
  }
  assert.equal(state.writes,0);assert.equal(state.closed,5);
});
test('a cancelled request resolving late cannot overwrite the next successful refresh or destroy it twice',async()=>{
  const {state,repo}=host();
  let finish:(value:unknown)=>void=()=>{throw Error('request never started');};
  state.respond=()=>new Promise(resolve=>{finish=resolve;});
  const old=repo.refresh();
  state.denied.add('destroy');
  repo.cancel();repo.cancel();
  state.denied.clear();
  state.respond=async()=>ok;
  await repo.refresh();
  finish({...ok,result:raw.replace('Demo','Stale')});
  await assert.rejects(old,{kind:'io'});
  assert.equal(state.writes,1);assert.equal(state.closed,2);assert.doesNotMatch(state.cache,/Stale/);
});
