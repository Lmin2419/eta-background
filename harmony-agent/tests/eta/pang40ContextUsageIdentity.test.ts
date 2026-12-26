import test from 'node:test';
import assert from 'node:assert/strict';
import {FoundationController} from '../../entry/src/main/ets/core/foundation/controller';
import {ConversationRepository} from '../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../../entry/src/main/ets/core/drafts';
class Storage{raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;}}
async function fixture(){
 let seq=0,calls=0,reported=true,inputTokens=41,answerText='synthetic answer';const storage=new Storage(),profiles=new ProfileRepository(new Storage(),{async get(){return '';},async put(){},async remove(){}},()=>`p${++seq}`);await profiles.load();
 const seed={id:'',name:'Synthetic',baseUrl:'https://fixture.invalid/v1',model:'same-model',models:['same-model','other-model'],streaming:false,screenshots:false,allowInsecureHttp:false,metadata:[{id:'same-model',name:'same-model',source:'custom' as const,contextWindow:10000},{id:'other-model',name:'other-model',source:'custom' as const,contextWindow:20000}]};
 const a=await profiles.save(seed,'',false),b=await profiles.save({...seed,name:'Other synthetic'},'',false);await profiles.select(a.id);
 const chats=new ConversationRepository(storage,()=>`c${++seq}`),drafts=new DraftRepository(new Storage());
 const controller=new FoundationController({chats,profiles,drafts,uuid:()=>`r${++seq}`,load:async()=>{await chats.load();await drafts.load();},transport:()=>({async post(_u,_h,body){calls++;const summary=String(body).includes('你负责为随身助手生成继续任务所需的上下文摘要');return JSON.stringify({choices:[{message:{role:'assistant',content:summary?'synthetic summary':answerText},finish_reason:'stop'}],...(!summary&&reported?{usage:{prompt_tokens:inputTokens,completion_tokens:9,total_tokens:inputTokens+9}}:{})});},cancel(){}})});
 await controller.initialize();const id=controller.snapshot().chat.id;
 async function send(text:string){controller.draft(text);await controller.send();await controller.runtime.idle();}
 return {controller,chats,profiles,storage,a,b,id,send,calls:()=>calls,missing:()=>{reported=false;},large:()=>{inputTokens=9000;answerText='synthetic long fact '.repeat(100);}};
}
test('changing provider or model cannot pair old usage with the selected model window',async()=>{
 const f=await fixture();await f.send('first');assert.deepEqual(f.controller.snapshot().contextUsage,{contextTokens:41,contextWindow:10000});
 await f.controller.useModel({key:'unused',profileId:f.b.id,provider:f.b.name,model:'same-model'});
 assert.deepEqual(f.controller.snapshot().contextUsage,{contextTokens:null,contextWindow:10000});
 await f.controller.useModel({key:'unused',profileId:f.a.id,provider:f.a.name,model:'other-model'});
 assert.deepEqual(f.controller.snapshot().contextUsage,{contextTokens:null,contextWindow:20000});assert.equal(f.calls(),1);
 assert.equal(f.chats.get(f.id)?.turns[0].usage?.input,41);
});
test('missing latest response usage never falls back to previous response usage',async()=>{
 const f=await fixture();await f.send('first');f.missing();await f.send('second');assert.equal(f.calls(),2);
 assert.deepEqual(f.controller.snapshot().contextUsage,{contextTokens:null,contextWindow:10000});assert.equal(f.chats.get(f.id)?.turns[0].usage?.input,41);
});

test('old unbound measurement remains in message details but cannot become a model-window estimate; new measurement survives cold reopen',async()=>{
 const f=await fixture();const old=await f.chats.begin(f.id,'legacy','same-model',f.a.id,'chat');await f.chats.annotate(f.id,old.turnId,{usage:{input:31,output:6,total:37}});await f.chats.finish(f.id,old.turnId,'completed','legacy answer');
 assert.equal(f.chats.get(f.id)?.turns[0].usage?.input,31);assert.deepEqual(f.controller.snapshot().contextUsage,{contextTokens:null,contextWindow:10000});
 await f.send('measured');const reopened=new ConversationRepository(f.storage,()=> 'cold'),drafts=new DraftRepository(new Storage());
 const c=new FoundationController({chats:reopened,profiles:f.profiles,drafts,uuid:()=> 'cold-run',transport:()=>{throw Error('no automatic request');},load:async()=>{await reopened.load();await drafts.load();}});await c.initialize();
 assert.deepEqual(c.snapshot().contextUsage,{contextTokens:41,contextWindow:10000});
 assert.equal(reopened.get(f.id)?.turns[0].usage?.input,31);assert.deepEqual(reopened.get(f.id)?.turns[1].contextUsageSource,{profileId:f.a.id,contextWindow:10000});assert.equal(f.calls(),1);
});
test('an actual existing automatic compaction checkpoint hides stale pre-compaction usage while preserving original measured counters',async()=>{
 const f=await fixture();for(let i=0;i<3;i++){await f.chats.preferences(f.id,f.a.id,'chat','same-model');const {turnId}=await f.chats.begin(f.id,'older-'+i,'same-model',f.a.id,'chat');await f.chats.finish(f.id,turnId,'completed','synthetic long fact '.repeat(200));}
 f.large();await f.send('measured after old history');const history=f.chats.get(f.id)!;assert.equal(f.calls(),2);assert.ok(history.modelCheckpoint);assert.equal(history.turns.at(-1)?.usage?.input,9000);assert.equal(f.controller.snapshot().contextUsage.contextTokens,null);assert.equal(history.turns.length,4);
});
