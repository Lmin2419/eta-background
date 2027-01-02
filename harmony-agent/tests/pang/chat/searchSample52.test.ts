import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { compileFunction } from 'node:vm';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { WebTools } from '../../../entry/src/main/ets/core/webTools';
import type { WebBackend } from '../../../entry/src/main/ets/core/eta/web/webHttpTransport';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { toolOutcome } from '../../../entry/src/main/ets/core/toolSummary';

function setup() {
  const unexpected:string[]=[];
  class Unconnected {
    async get(url:string):Promise<never>{ unexpected.push(url);throw Error("no GET expected"); }
    async post(url:string):Promise<never>{ unexpected.push(url);throw Error("no POST expected"); }
    async webGet(url:string):Promise<never>{ unexpected.push(url);throw Error('no network'); }
    cancel():void{}
  }
  const source=readFileSync('scripts/pang-ci/native/overlay/SampleSearch.ets','utf8');
  const js=transpileModule(source,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const sample=compileFunction(js+'\nreturn new exports.SampleSearch();',['exports','require'])({},(id:string)=>{
    assert.equal(id,'./ModelHttp');
    return {HarmonyHttpTransport:Unconnected};
  }) as WebBackend;
  const tools=new WebTools(sample);
  return {unexpected,query:(query:string)=>tools.execute('web_search',{query},new RunControl())};
}

test('native search goes through RSS parsing and the product result summary',async()=>{
  const {query,unexpected}=setup();
  const result=await query('Fixture weather');
  assert.equal(result.ok,true);
  assert.equal(result.data?.count,1);
  assert.equal(result.data?.provider,'bing_rss');
  assert.equal(toolOutcome('web_search',result),'Fixture forecast: sunny');
  assert.deepEqual(unexpected,[]);
});

test('native search failure exhausts both sources and is distinct from no matches',async()=>{
  const {query,unexpected}=setup();
  const result=await query('Fixture unavailable');
  assert.equal(result.ok,false);
  assert.equal(result.code,'SEARCH_UNAVAILABLE');
  assert.deepEqual((result.data?.attempts as {code:string,http_status:number}[]).map(a=>[a.code,a.http_status]),
    [['WEB_HTTP_ERROR',503],['WEB_HTTP_ERROR',503]]);
  assert.deepEqual(unexpected,[]);
  assert.equal((await query('Fixture weather tomorrow')).ok,false);
  assert.equal(unexpected.length,2);
});
