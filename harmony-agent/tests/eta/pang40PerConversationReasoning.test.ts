import test from 'node:test';
import assert from 'node:assert/strict';
import {FoundationController} from '../../entry/src/main/ets/core/foundation/controller';
import {ConversationRepository} from '../../entry/src/main/ets/core/conversations';
import {DraftRepository} from '../../entry/src/main/ets/core/drafts';
import {ProfileRepository} from '../../entry/src/main/ets/core/profiles';
import {HttpTransport} from '../../entry/src/main/ets/core/model';
import {foundationReasoningChoices} from '../../entry/src/main/ets/core/eta/foundationReasoningConfig';
import {event,latch} from './support/providerHttpFixture';
class Storage {raw='';fail=false;async read(){return this.raw;}async write(raw:string){if(this.fail)throw Error('fixture write failed');this.raw=raw;}}
async function fixture(io:()=>HttpTransport){
 let seq=0;const chat=new Storage(), profiles=new ProfileRepository(new Storage(),{async get(){return '';},async put(){},async remove(){}},()=>`p${++seq}`);
 await profiles.load();const profile=await profiles.save({id:'',name:'fixture',baseUrl:'https://fixture.invalid/v1',model:'gpt-6-sol',models:['gpt-6-sol','gpt-6-astra','unknown'],protocol:'responses',screenshots:false,allowInsecureHttp:false},'',false);
 const chats=new ConversationRepository(chat,()=>`c${++seq}`),drafts=new DraftRepository(new Storage()), c=new FoundationController({chats,profiles,drafts,transport:io,uuid:()=>`r${++seq}`,load:async()=>{await chats.load();await drafts.load();}});
 await c.initialize();return {c,chats,chat,profile,profiles,id:c.snapshot().chat.id};
}
function reply(){return event('response.completed',{response:{status:'completed',output:[{type:'message',id:'m',content:[{type:'output_text',text:'OK'}]}]}});}
test('reasoning override persists on this conversation only, influences next actual text request, and clears atomically on model switch',async()=>{
 const bodies:Record<string,unknown>[]=[];const f=await fixture(()=>({async post(){throw Error('SSE');},async stream(_u,_h,b,chunk){bodies.push(JSON.parse(b));chunk(reply());},cancel(){}}));
 assert.ok(f.c.reasoningChoices().efforts.includes('high'));assert.equal(await f.c.setConversationReasoning(f.id,'high'),true);assert.equal(bodies.length,0);
 f.c.draft('first');await f.c.send();await f.c.runtime.idle();assert.deepEqual(bodies[0].reasoning,{summary:'auto',effort:'high'});
 const copy=new ConversationRepository(f.chat,()=> 'new');await copy.load();assert.equal(copy.get(f.id)?.reasoningOverride,'high');
 await f.c.newConversation();const other=f.c.snapshot().chat.id;assert.notEqual(other,f.id);assert.equal(f.c.reasoningChoices().override,null);
 f.c.draft('other');await f.c.send();await f.c.runtime.idle();assert.deepEqual(bodies[1].reasoning,{summary:'auto'});
 assert.equal(f.chats.get(f.id)?.reasoningOverride,'high');assert.equal(f.profiles.document.profiles[0].reasoningEffort,undefined);
 await f.chats.select(f.id);await f.c.useModel({key:'unused',profileId:f.profile.id,provider:f.profile.name,model:'gpt-6-astra'});
 assert.equal(f.chats.get(f.id)?.reasoningOverride,undefined);assert.ok(!f.c.reasoningChoices().efforts.includes('off'));
 assert.equal(await f.c.setConversationReasoning(f.id,'off'),false);assert.equal(bodies.length,2);
});
test('run lock, failed write, clear and unsupported model leave other preferences and requests unchanged',async()=>{
 const entered=latch(),release=latch();let count=0;const f=await fixture(()=>({async post(){throw Error('SSE');},async stream(_u,_h,_b,chunk){count++;entered.done();await release.wait();chunk(reply());},cancel(){}}));
 assert.equal(await f.c.setConversationReasoning(f.id,'low'),true);f.chat.fail=true;assert.equal(await f.c.setConversationReasoning(f.id,'high'),false);assert.equal(f.chats.get(f.id)?.reasoningOverride,'low');f.chat.fail=false;
 try{f.c.draft('pending');await f.c.send();await entered.wait();assert.equal(f.c.reasoningChoices().locked,true);assert.equal(await f.c.setConversationReasoning(f.id,'high'),false);assert.equal(f.chats.get(f.id)?.reasoningOverride,'low');}finally{release.done();await f.c.runtime.idle();}
 assert.equal(await f.c.setConversationReasoning(f.id,null),true);assert.equal(f.chats.get(f.id)?.reasoningOverride,undefined);
 await f.c.useModel({key:'unused',profileId:f.profile.id,provider:f.profile.name,model:'unknown'});assert.deepEqual(f.c.reasoningChoices().efforts,[]);assert.equal(await f.c.setConversationReasoning(f.id,'max'),false);assert.equal(count,1);
});
test('only existing protocol/model capability choices are available including mandatory and unsupported cases',async()=>{
 const f=await fixture(()=>{throw Error('no transport');});const p=f.profile;
 assert.deepEqual(foundationReasoningChoices({...p,protocol:'gemini'},'gemini-3-pro-preview'),['default','low','high']);
 assert.deepEqual(foundationReasoningChoices({...p,protocol:'gemini'},'unknown'),[]);
 assert.deepEqual(foundationReasoningChoices({...p,protocol:'anthropic',metadata:[{id:'model',name:'model',source:'custom',reasoningCapabilities:{supportedEfforts:['minimal','high'],mandatory:true}}]},'model'),['default','high']);
 assert.deepEqual(foundationReasoningChoices({...p,protocol:'chat_completions',metadata:[{id:'model',name:'model',source:'custom',reasoningCapabilities:{supportedEfforts:['high']}}]},'model'),['default','high']);
 assert.deepEqual(foundationReasoningChoices({...p,isEnabled:false},'gpt-6-sol'),[]);
});
