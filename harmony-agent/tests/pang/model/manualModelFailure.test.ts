// Scope: fixed synthetic same profile/model, no autonomous retry or external network.
// Android reference AgentModelFailure.kt and ProviderRetry37Test.kt @ bc970716;
// automatic Retry-After behavior intentionally not implemented in Harmony.
import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository,ModelProfile } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { AgentModelFailure } from '../../../entry/src/main/ets/core/eta/protocol/agentModelFailure';
class Storage {
  raw='';
  async read(){return this.raw;}
  async write(v:string){this.raw=v;}
}
test('same current profile and model: 429 failure remains stopped until explicit existing regenerate action; no automatic replay',async()=>{
 const data=new Storage(),chat=new Storage(),draftStorage=new Storage();
 let seq=0,requests=0;const requestModels:string[]=[];
 const profiles=new ProfileRepository(data,{async get(){return '';},async put(){throw Error('never write keys in this test');},async remove(){}},()=>String(++seq));
 await profiles.load();
 const profile=await profiles.save({id:'',name:'Fixture',baseUrl:'https://example.invalid/v1',model:'fixture-model',models:['fixture-model'],screenshots:false,allowInsecureHttp:false,streaming:false},'',false);
 const chats=new ConversationRepository(chat,()=>String(++seq),Date.now,()=>c?.changed(),2),drafts=new DraftRepository(draftStorage);
 const c=new FoundationController({chats,profiles,drafts,uuid:()=>String(++seq),load:async()=>{await chats.load();await drafts.load();},
   transport:()=>({post:async(_url,_headers,body)=>{
     requests++;requestModels.push((JSON.parse(body) as {model:string}).model);
     if(requests===1)throw AgentModelFailure.http(429,'{"error":{"code":"rate_limit_exceeded","message":"synthetic raw message never shown"}}');
     return JSON.stringify({choices:[{message:{role:'assistant',content:'fixture ok'},finish_reason:'stop'}]});
   },cancel(){}})});
 await c.initialize();
 c.draft('fixture input');await c.send();await c.runtime.idle();
 const failed=c.snapshot();
 assert.equal(failed.chat.profileId,profile.id);assert.equal(failed.chat.model,'fixture-model');
 assert.equal(failed.chat.active,false);assert.deepEqual(failed.chat.queuedMessages,[]);
 assert.equal(failed.chat.rows[0].resultStatus,'failed');
 assert.match(failed.chat.rows[0].notice,/HTTP 429/);assert.ok(!failed.chat.rows[0].notice.includes('synthetic raw message'));
 await new Promise(resolve=>setImmediate(resolve));assert.equal(requests,1);
 const original=failed.chat.rows[0].id;
 c.draft('keep this unsent draft');
 // Existing mutation contract, not a newly exposed failure-notice button.
 await c.requestMessageMutation(original+'-user','regenerate');
 await c.runtime.idle();
 const after=c.snapshot();
 assert.equal(requests,2);assert.deepEqual(requestModels,['fixture-model','fixture-model']);
 assert.equal(after.chat.profileId,profile.id);assert.equal(after.chat.model,'fixture-model');
 assert.equal(after.chat.rows.length,1);assert.equal(after.chat.rows[0].resultStatus,'completed');
 assert.equal(after.chat.rows[0].request,'fixture input');assert.equal(after.chat.input,'keep this unsent draft');
 assert.equal(chats.get(after.chat.id)?.turns[0].revisionOf,original);
 await c.flush();
});
test('fixed typed HTTP cases keep distinct actionable notice and omit raw response content',()=>{
 const body='{"error":{"message":"synthetic raw/private value"}}';
 for(const [status,pattern] of [[400,/参数/],[401,/认证/],[403,/权限/],[404,/不存在/],[429,/限流/]] as const){
   const error=AgentModelFailure.http(status,body);
   assert.equal(error.code,'HTTP_'+status);assert.match(error.message,pattern);assert.ok(!error.message.includes('synthetic raw/private value'));
 }
 const quota=AgentModelFailure.http(429,'{"error":{"code":"insufficient_quota","message":"synthetic raw/private value"}}');
 assert.equal(quota.retryable,false);assert.match(quota.message,/额度|计费/);
 assert.ok(!quota.message.includes('synthetic raw/private value'));
});
test('B8: missing secure key read on actual provider editor is visible and cannot rewrite stored metadata or start a request',async()=>{
 const meta=new Storage(),chat=new Storage(),draftStorage=new Storage();
 let seq=0,failRead=false,requests=0;
 const values=new Map<string,string>();
 const secure={async get(ref:string){if(failRead)throw Error('fixture secure read unavailable');return values.get(ref)||'';},
  async put(ref:string,val:string){values.set(ref,val);},async remove(ref:string){values.delete(ref);}};
 const profiles=new ProfileRepository(meta,secure,()=>String(++seq));await profiles.load();
 const profile:ModelProfile=await profiles.save({id:'',name:'Fixture',baseUrl:'https://example.invalid/v1',model:'fixture-model',models:['fixture-model'],screenshots:false,allowInsecureHttp:false},'synthetic-fixture-key',true);
 const stored=meta.raw;
 const chats=new ConversationRepository(chat,()=>String(++seq),Date.now,()=>c?.changed(),2),drafts=new DraftRepository(draftStorage);
 const c=new FoundationController({chats,profiles,drafts,uuid:()=>String(++seq),load:async()=>{await chats.load();await drafts.load();},
  transport:()=>({post:async()=>{requests++;throw Error('unexpected synthetic call');},cancel(){}})});
 await c.initialize();failRead=true;
 await c.openProvider(profile.id);
 assert.match(c.snapshot().editor.error,/fixture secure read unavailable/);
 assert.equal(meta.raw,stored);assert.equal(profiles.document.profiles[0].secretRef,profile.secretRef);
 assert.equal(values.get(profile.secretRef!),'synthetic-fixture-key');assert.equal(requests,0);
 assert.ok(!meta.raw.includes('synthetic-fixture-key'));
 failRead=false;await c.openProvider(profile.id);
 assert.equal(c.snapshot().editor.draft.id,profile.id);
 assert.equal(c.snapshot().editor.draft.apiKey,'synthetic-fixture-key');
 assert.equal(c.snapshot().editor.error,'');assert.equal(requests,0);
 await c.flush();assert.ok(!draftStorage.raw.includes('synthetic-fixture-key'));assert.equal(meta.raw,stored);
});
