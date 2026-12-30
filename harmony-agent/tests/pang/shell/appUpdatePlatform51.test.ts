// AppUpdateChecker.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import * as updates from '../../../entry/src/main/ets/core/pang/shell/appUpdate';

const code=ts.transpileModule(readFileSync('entry/src/main/ets/platform/AppUpdates.ets','utf8'),
  {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
function setup(){
  const state={info:{versionCode:3} as unknown,denied:false,service:true,offline:false,
    closeFails:false,body:'[]' as unknown,httpCode:200,created:0,closed:0};
  const reports:string[]=[];
  const bundleManager={BundleFlag:{GET_BUNDLE_INFO_DEFAULT:0},getBundleInfoForSelfSync:()=>{
    if(state.denied)throw Error('denied');return state.info;}};
  const http={RequestMethod:{GET:'GET'},HttpDataType:{STRING:1},createHttp:()=>{
    if(!state.service)return undefined;
    state.created++;
    return {request:async(url:string,params:Record<string,unknown>)=>{
      assert.equal(url,updates.PANG_RELEASES_URL);
      assert.equal(params.method,'GET');assert.equal(params.usingCache,false);
      assert.equal(params.readTimeout,8000);assert.equal(params.connectTimeout,8000);
      assert.deepEqual(Object.keys(params.header as object).sort(),['Accept','User-Agent']);
      if(state.offline)throw Error('denied');
      return {responseCode:state.httpCode,result:state.body};
    },destroy:()=>{state.closed++;if(state.closeFails)throw Error('closed');}};
  }};
  const exports={} as {HarmonyAppUpdates:new(log:(stage:string)=>void)=>updates.AppUpdateSource};
  runInNewContext(code,{exports,require:(name:string)=>name.endsWith('/appUpdate')?updates:{http,bundleManager}});
  const source=new exports.HarmonyAppUpdates(stage=>reports.push(stage));
  return {state,reports,check:()=>updates.checkForUpdate(source)};
}
test('update checks are manual, never start a download without a local version, and recover after denial',async()=>{
  const f=setup();
  assert.equal(f.state.created,0);
  f.state.info=undefined;await assert.rejects(f.check(),/INVALID_INSTALLED_VERSION/);
  f.state.denied=true;await assert.rejects(f.check(),/INVALID_INSTALLED_VERSION/);
  assert.equal(f.state.created,0);
  f.state.denied=false;f.state.info={versionCode:3};
  assert.equal((await f.check()).kind,'noHarmonyPackage');
  assert.equal(f.state.closed,1);
});
test('empty, denied and invalid server responses close the request before retry',async()=>{
  const f=setup();
  f.state.service=false;await assert.rejects(f.check(),/RELEASE_LIST_UNAVAILABLE/);
  f.state.service=true;f.state.offline=true;await assert.rejects(f.check());
  f.state.offline=false;f.state.httpCode=403;await assert.rejects(f.check(),/RELEASE_LIST_UNAVAILABLE/);
  f.state.httpCode=200;
  for(const body of [null,'',' ','not JSON']){
    f.state.body=body;await assert.rejects(f.check());
  }
  f.state.body='[]';assert.equal((await f.check()).kind,'noHarmonyPackage');
  assert.equal(f.state.created,7);
  assert.equal(f.state.created,f.state.closed);
});
test('request release errors have a separate diagnostic and never replace a completed result or HTTP error',async()=>{
  const f=setup();f.state.closeFails=true;
  assert.equal((await f.check()).kind,'noHarmonyPackage');
  f.state.httpCode=500;await assert.rejects(f.check(),/RELEASE_LIST_UNAVAILABLE/);
  assert.equal(f.reports.filter(x=>x==='update.release').length,2);
});
