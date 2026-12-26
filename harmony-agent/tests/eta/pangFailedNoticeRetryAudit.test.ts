// B7 baseline contract audit, synthetic text-only inputs and an in-memory fake transport.
// These characterize existing regeneration, not a failed-only production retry API.
import test from 'node:test';
import assert from 'node:assert/strict';
import {FoundationController} from '../../entry/src/main/ets/core/foundation/controller';
import {ConversationRepository} from '../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../../entry/src/main/ets/core/drafts';
import {HttpTransport} from '../../entry/src/main/ets/core/model';
class Store{raw='';gate:(()=>Promise<void>)|undefined;async read(){return this.raw;}async write(value:string){await this.gate?.();this.raw=value;}}
const answer=(text:string)=>JSON.stringify({choices:[{message:{role:'assistant',content:text},finish_reason:'stop'}]});
async function fixture(continueCurrentTextInBackground=false){
  const chatStore=new Store(),draftStore=new Store(),profileStore=new Store();let seq=0;const id=()=>`b7-${++seq}`;
  const profiles=new ProfileRepository(profileStore,{get:async()=>'',put:async()=>{throw Error('no credential writes');},remove:async()=>{}},id);await profiles.load();
  const first=await profiles.save({id:'',name:'local-fake-a',baseUrl:'https://a.invalid/v1',model:'local-model-a',models:['local-model-a','local-model-b'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  const second=await profiles.save({id:'',name:'local-fake-b',baseUrl:'https://b.invalid/v1',model:'local-model-a',models:['local-model-a'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  await profiles.select(first.id);
  const requests:{url:string;body:{model:string;messages:{role:string;content:string}[]};succeed:(text:string)=>void;fail:()=>void}[]=[];
  let c:FoundationController;const chats=new ConversationRepository(chatStore,id,Date.now,()=>c?.changed(),2),drafts=new DraftRepository(draftStore);
  c=new FoundationController({chats,profiles,drafts,uuid:id,continueCurrentTextInBackground,load:async()=>{await chats.load();await drafts.load();},transport:():HttpTransport=>{
    let cancel=()=>{};return {post:async(url,_headers,body)=>new Promise<string>((resolve,reject)=>{requests.push({url,body:JSON.parse(body),succeed:t=>resolve(answer(t)),fail:()=>reject(new Error('B7 synthetic failure; check local fixture'))});cancel=()=>reject(new Error('CANCELLED'));}),cancel:()=>cancel()};
  }});await c.initialize();return{c,chats,profiles,first,second,requests,chatStore};
}
async function until(check:()=>boolean){for(let i=0;i<200;i++){if(check())return;await new Promise(r=>setImmediate(r));}assert.fail('transition not reached');}
async function begin(f:Awaited<ReturnType<typeof fixture>>,text:string){const count=f.requests.length;f.c.draft(text);await f.c.send();await until(()=>f.requests.length===count+1);return f.requests[count];}
async function failLatest(f:Awaited<ReturnType<typeof fixture>>,text='B7 retry original text'){
  const request=await begin(f,text);request.fail();await f.c.runtime.idle();const state=f.c.snapshot();const row=state.chat.rows.at(-1)!;
  assert.equal(row.resultStatus,'failed');assert.equal(row.reply,'');assert.ok(state.chat.messages.some(x=>x.id===row.id+'-notice'&&x.kind==='notice'&&x.code==='RuntimeFailed'));
  return row.id+'-notice';
}

test('failed no-response notice is a real revision boundary; only explicit old regeneration retries exact original text and keeps prefix/draft',async()=>{
  const f=await fixture();(await begin(f,'B7 prefix')).succeed('B7 prefix reply');await f.c.runtime.idle();
  const prefix=f.chats.get(f.c.snapshot().chat.id)!.turns[0];const notice=await failLatest(f);assert.equal(f.requests.length,2);
  f.c.draft('B7 unsent draft');await f.c.flush();assert.equal(f.requests.length,2);
  assert.equal(f.c.snapshot().chat.input,'B7 unsent draft');assert.equal(f.c.snapshot().chat.active,false);
  // The generic regenerate API already accepts a notice ID; this is deliberately explicit.
  await f.c.requestMessageMutation(notice,'regenerate');await until(()=>f.requests.length===3);
  assert.deepEqual(f.requests[2].body.messages.filter(x=>x.role!=='system'),[{role:'user',content:'B7 prefix'},{role:'assistant',content:'B7 prefix reply'},{role:'user',content:'B7 retry original text'}]);
  assert.equal(f.requests[2].body.model,'local-model-a');assert.equal(f.c.snapshot().chat.input,'B7 unsent draft');
  f.requests[2].succeed('B7 synthetic success');await f.c.runtime.idle();const turns=f.chats.get(f.c.snapshot().chat.id)!.turns;
  assert.deepEqual(turns[0],prefix);assert.equal(turns.length,2);assert.equal(turns[1].status,'completed');assert.equal(turns[1].reply,'B7 synthetic success');
  assert.equal(f.requests.length,3);assert.equal(f.c.snapshot().chat.input,'B7 unsent draft');
  // The replaced failed notice is now stale, not an additional retry boundary.
  await f.c.requestMessageMutation(notice,'regenerate');assert.equal(f.requests.length,3);
});

test('old regeneration rejects notice in a different conversation, while active or editing; historical notice still needs existing confirmation',async()=>{
  const f=await fixture();const notice=await failLatest(f);const id=f.c.snapshot().chat.id;
  await f.c.newConversation();await f.c.requestMessageMutation(notice,'regenerate');assert.equal(f.requests.length,1);await f.c.selectConversation(id);
  f.c.editMessage(notice);await f.c.requestMessageMutation(notice,'regenerate');assert.equal(f.requests.length,1);f.c.cancelMessageEdit();
  const running=await begin(f,'B7 later');await f.c.requestMessageMutation(notice,'regenerate');assert.equal(f.requests.length,2);running.succeed('later answer');await f.c.runtime.idle();
  await f.c.requestMessageMutation(notice,'regenerate');assert.equal(f.requests.length,2);assert.equal(f.c.snapshot().mutation?.laterTurns,1);f.c.dismissMessageMutation();assert.equal(f.c.snapshot().mutation,null);
});

test('baseline gap: generic regeneration uses current model selection, not the original failed model',async()=>{
  const f=await fixture();const notice=await failLatest(f);assert.equal(f.requests.length,1);
  await f.c.useModel({key:f.first.id+':local-model-b',profileId:f.first.id,provider:f.first.name,model:'local-model-b'});
  await f.c.requestMessageMutation(notice,'regenerate');await until(()=>f.requests.length===2);
  assert.equal(f.requests[1].body.model,'local-model-b');assert.equal(f.requests[1].body.messages.at(-1)?.content,'B7 retry original text');
  f.requests[1].succeed('new model fixture');await f.c.runtime.idle();
});

test('baseline gap: same model name on changed provider is accepted by generic regeneration; no durable failed-turn provider identity',async()=>{
  const f=await fixture();const notice=await failLatest(f);assert.equal(f.requests.length,1);
  const failed=f.chats.get(f.c.snapshot().chat.id)!.turns.at(-1)!;assert.equal(failed.contextUsageSource,undefined);assert.equal(Object.hasOwn(failed,'profileId'),false);
  await f.c.useModel({key:f.second.id+':local-model-a',profileId:f.second.id,provider:f.second.name,model:'local-model-a'});
  await f.c.requestMessageMutation(notice,'regenerate');await until(()=>f.requests.length===2);
  assert.notEqual(f.requests[0].url,f.requests[1].url);assert.equal(f.requests[1].body.model,'local-model-a');assert.equal(f.requests[1].body.messages.at(-1)?.content,'B7 retry original text');
  f.requests[1].succeed('other fake provider');await f.c.runtime.idle();
});


test('baseline gap: generic regeneration does not reject a retained pending queue',async()=>{
  const f=await fixture(true);const first=await begin(f,'B7 failed while background');
  f.c.draft('B7 queued unsent');await f.c.send();assert.equal(f.requests.length,1);
  assert.equal(f.c.snapshot().chat.queuedMessages.length,1);
  f.c.foreground(false);first.fail();await f.c.runtime.idle();
  const row=f.c.snapshot().chat.rows.at(-1)!;assert.equal(row.resultStatus,'failed');assert.equal(f.requests.length,1);
  f.c.foreground(true);assert.equal(f.requests.length,1);assert.equal(f.c.snapshot().chat.queuedMessages[0].content,'B7 queued unsent');
  await f.c.requestMessageMutation(row.id+'-notice','regenerate');await until(()=>f.requests.length===2);
  assert.equal(f.requests[1].body.messages.at(-1)?.content,'B7 failed while background');
  assert.equal(f.c.snapshot().chat.queuedMessages[0].content,'B7 queued unsent');
  // Explicit Stop of the synthetic retry keeps that queued item unsent.
  f.c.stop();await f.c.runtime.idle();assert.equal(f.requests.length,2);assert.equal(f.c.snapshot().chat.queuedMessages[0].content,'B7 queued unsent');
});


test('baseline gap: a pending queue handoff does not synchronously reject the generic notice mutation; background prevents both new dispatches',async()=>{
  const f=await fixture();const request=await begin(f,'B7 first fails');f.c.draft('B7 queued pending');await f.c.send();
  let release!:()=>void;const blocked=new Promise<void>(r=>release=r);let waiting=false;
  f.chatStore.gate=async()=>{if(!waiting&&JSON.parse(f.chatStore.raw).conversations[0].turns.at(-1)?.status==='failed'){waiting=true;await blocked;}};
  request.fail();await until(()=>waiting);const row=f.c.snapshot().chat.rows.at(-1)!;
  assert.equal(row.resultStatus,'failed');assert.equal(f.c.snapshot().chat.active,false);assert.equal(f.requests.length,1);
  const retry=f.c.requestMessageMutation(row.id+'-notice','regenerate');
  try{assert.equal(f.c.snapshot().busy,true,'existing generic mutation admitted while pending handoff');assert.equal(f.requests.length,1);}
  finally{f.c.foreground(false);release();}
  await retry;await f.c.runtime.idle();assert.equal(f.requests.length,1);
  assert.equal(f.c.snapshot().chat.queuedMessages[0].content,'B7 queued pending');
});
