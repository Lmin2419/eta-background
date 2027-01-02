// TaskCompletionCard.kt and TaskEvidenceContent.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { compileFunction } from 'node:vm';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { WebTools } from '../../../entry/src/main/ets/core/webTools';
import type { WebBackend } from '../../../entry/src/main/ets/core/eta/web/webHttpTransport';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { toolSources } from '../../../entry/src/main/ets/core/pang/chat/messageSources';

function overlay(name:string,ports:Record<string,unknown>){
  const source=readFileSync('scripts/pang-ci/native/overlay/'+name+'.ets','utf8');
  const js=transpileModule(source,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  return compileFunction(js+'\nreturn exports;',['exports','require'])({},(id:string)=>{
    assert.ok(Object.hasOwn(ports,id),id);
    return ports[id];
  });
}

test('only the completion trial can omit weather citations and it still completes a successful real search',async()=>{
  const unexpected:string[]=[];
  class Unconnected {
    async get(url:string):Promise<never>{unexpected.push(url);throw Error('unexpected GET');}
    async post(url:string):Promise<never>{unexpected.push(url);throw Error('unexpected POST');}
    async webGet(url:string):Promise<never>{unexpected.push(url);throw Error('no network');}
    cancel():void{}
  }
  const search=overlay('SampleSearch',{'./ModelHttp':{HarmonyHttpTransport:Unconnected}});
  const {TrialTaskServices}=overlay('TrialTaskServices',{
    './SampleSearch':search,'./TrialTaskStorage':{TrialTaskStorage:{start:()=>{}}},'@kit.CoreFileKit':{}
  });
  const tools=new WebTools(new search.SampleSearch() as WebBackend);
  const query=()=>tools.execute('web_search',{query:'Fixture weather'},new RunControl());
  const trial=JSON.parse(readFileSync('tests/pang/tasks/task49-completion.json','utf8'));
  assert.equal(trial.trialTask,'taskNoSources');
  const want={parameters:{pangSeed:trial.trialTask}};
  TrialTaskServices.start({},want,'pages/Index');
  const empty=await query();
  assert.equal(empty.ok,true);
  assert.equal(empty.data?.result_state,'no_results');
  assert.deepEqual(empty.data?.attempts,[{provider:'bing_rss',code:'OK'}]);
  assert.deepEqual(toolSources('web_search',empty),[]);
  TrialTaskServices.start({},{parameters:{pangSeed:'no'}},'pages/Index');
  const weather=await query();
  assert.equal(weather.ok,true);
  assert.equal(weather.data?.count,1);
  assert.deepEqual(toolSources('web_search',weather),[{url:'https://weather.example/fixture',title:'Fixture forecast: sunny'}]);
  for(const other of [{pangOld:'yes'},{pangBackupRead:'plain'}]){
    TrialTaskServices.start({},want,'pages/Index');
    TrialTaskServices.start({},{parameters:{...want.parameters,...other}},'pages/Index');
    assert.equal(search.SampleSearch.emptyWeather,false);
  }
  TrialTaskServices.start({},want,'pages/Index');
  TrialTaskServices.start({},want,'pages/FoundationPreview');
  assert.equal(search.SampleSearch.emptyWeather,false);
  assert.deepEqual(unexpected,[]);
});
