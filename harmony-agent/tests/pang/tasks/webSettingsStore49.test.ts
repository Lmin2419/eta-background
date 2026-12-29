import test from 'node:test';
import assert from 'node:assert/strict';
import {ToolSettingsStore,toolDefaults,remoteWeb,WebIssue,webIssue} from '../../../entry/src/main/ets/core/pang/tools/toolSettings';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {RunControl} from '../../../entry/src/main/ets/core/types';

async function fixture(){
 let raw='',sequence=0;
 const entries=new Map<string,string>();
 const metadata=JSON.stringify({selectedId:'builtin-deepseek',profiles:[{id:'builtin-deepseek',name:'DeepSeek',
  baseUrl:'https://api.deepseek.com/anthropic/v1',model:'deepseek-chat',models:['deepseek-chat'],
  streaming:true,screenshots:false,allowInsecureHttp:false}]});
 const secrets={get:async(k:string)=>entries.get(k)||'',put:async(k:string,v:string)=>{entries.set(k,v);},remove:async(k:string)=>{entries.delete(k);}};
 const profiles=new ProfileRepository({read:async()=>metadata,write:async()=>{}},secrets,()=>String(++sequence));
 await profiles.load();
 const linked=(key:string)=>profiles.rememberSessionKey('builtin-deepseek','https://api.deepseek.com/anthropic/v1',key);
 const repo=()=>new ToolSettingsStore({read:async()=>raw,write:async v=>{raw=v;}},secrets,()=>String(++sequence),profiles);
 return {repo,entries,linked,stored:()=>raw,replace:(value:string)=>{raw=value;}};
}
test('a blank DeepSeek key reuses current matching model credentials only at execution time',async()=>{
 const f=await fixture(),store=f.repo(),draft=store.snapshot();
 draft.search.backend='deepseek';draft.fetch.backend='deepseek';
 await assert.rejects(store.save(draft),/deepKey/);
 f.linked('test-only');assert.ok(await store.hasProvider(''));
 await store.save(draft);
 assert.equal(store.snapshot().deepKey,'');assert.equal(f.entries.size,0);assert.doesNotMatch(f.stored(),/test-only/);
 const reopened=f.repo();await reopened.load();
 f.linked('rotated');const linked=await reopened.resolvedRuntime();
 assert.equal(linked.deepKey,'rotated');assert.equal(linked.deepUrl,'https://api.deepseek.com');
 assert.equal(reopened.snapshot().deepKey,'');
 draft.deepUrl='https://unrelated.example/';await assert.rejects(store.save(draft),/deepKey/);
 f.linked('');assert.deepEqual((await reopened.resolvedRuntime()).disabled,['web_search','web_fetch']);
});
test('WebToolsSettingsStore validation gives a distinct user-facing issue per endpoint and field',async()=>{
 const f=await fixture(),store=f.repo();
 const issue=(expected:WebIssue)=>(e:Error)=>webIssue(e)===expected;
 for(const name of ['search','fetch'] as const){
   const next=toolDefaults(),e=next[name];
   e.backend='custom';await assert.rejects(store.save(next),issue(name==='search'?'searchRequired':'fetchRequired'));
   e.url='https://example.test:99999';await assert.rejects(store.save(next),issue(name==='search'?'searchUrl':'fetchUrl'));
   e.url='https://example.test/api';e.headers='broken';await assert.rejects(store.save(next),issue(name==='search'?'searchHeaders':'fetchHeaders'));
   e.headers='';e.body='{bad';await assert.rejects(store.save(next),issue('body'));
 }
 const deep=toolDefaults();deep.fetch.backend='deepseek';deep.deepKey='explicit';
 deep.deepUrl='wrong';await assert.rejects(store.save(deep),issue('deepUrl'));
 deep.deepUrl='';await store.save(deep);
 assert.equal(webIssue(Error('private network error')),'save');
});
test('custom placeholders are substituted once, JSON escaped and default GET uses q without duplication',async()=>{
 const s=toolDefaults();s.search.backend='custom';s.search.url='https://example.test/api';
 s.search.body='{"q":"{{query}}","other":{{query_json}},"count":{{count}}}';
 const q='a"b {{count}}';
 const calls:string[]=[];
 const transport={cancel(){},get:async(url:string)=>{calls.push(url);return '{"results":[]}';},
   post:async(_url:string,_headers:Record<string,string>,body:string)=>{
     assert.deepEqual(JSON.parse(body),{q,other:q,count:3});return '{"results":[]}';
   }};
 assert.equal((await remoteWeb(transport,s,'search',q,3,new RunControl())).ok,true);
 s.search.method='GET';await remoteWeb(transport,s,'search',q,3,new RunControl());
 assert.equal(calls[0],'https://example.test/api?q='+encodeURIComponent(q));
 s.search.url+='?q={{query}}&count={{count}}';await remoteWeb(transport,s,'search',q,3,new RunControl());
 assert.equal(calls[1],'https://example.test/api?q='+encodeURIComponent(q)+'&count=3');
 s.fetch.backend='custom';s.fetch.method='GET';s.fetch.url='https://example.test/read?item={{raw_url}}';
 await remoteWeb(transport,s,'fetch','https://site.test/page',1,new RunControl());
 assert.equal(calls[2],'https://example.test/read?item=https://site.test/page');
});
test('a failed read prevents overwriting, keeps tools disabled until a fresh load and recovers with the original flags',async()=>{
 const f=await fixture(),store=f.repo();
 const s=toolDefaults();s.disabled=['calendar_draft'];await store.save(s);
 const original=f.stored();f.replace('{broken');
 await assert.rejects(store.load());assert.equal(store.loadFailed,true);
 assert.equal(store.webEnabled,false);assert.ok(store.runtime().disabled.includes('web_search'));
 await assert.rejects(store.save(toolDefaults()),/NOT_LOADED/);assert.equal(f.stored(),'{broken');
 f.replace(original);await store.load();assert.equal(store.loadFailed,false);assert.deepEqual(store.disabledTools(),s.disabled);
});
