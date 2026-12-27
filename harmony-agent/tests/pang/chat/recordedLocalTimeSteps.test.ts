import test from 'node:test';
import assert from 'node:assert/strict';
import { Conversation,ChatStep,ChatTurn,CHAT_LIMITS } from '../../../entry/src/main/ets/core/conversations';
import { recordedLocalTimeSteps } from '../../../entry/src/main/ets/core/pang/chat/recordedLocalTimeSteps';
import { foundationChatMessages } from '../../../entry/src/main/ets/core/eta/foundationChatMessages';
import { toTimelineEntries } from '../../../entry/src/main/ets/core/eta/agentChatTimelineEntries';
import { MessageRow } from '../../../entry/src/main/ets/core/foundation/controller';
function step(status:ChatStep['status']='completed'):ChatStep{return {id:'synthetic-private-step-id',tool:'time_now',status,startedAt:1,endedAt:2,detail:'synthetic-private-detail'};}
function turn(steps:ChatStep[]=[step()]):ChatTurn{return {id:'turn1',request:'Ordinary question',reply:'Recorded answer',mode:'chat',modelLabel:'Fixture',startedAt:1,endedAt:3,steps,status:'completed',notice:''};}
function conversation(turns:ChatTurn[]=[turn()]):Conversation{return {id:'chat1',title:'Fixture',createdAt:1,updatedAt:3,profileId:'p',mode:'chat',turns};}
const row:MessageRow={id:'turn1',request:'Ordinary question',reply:'Recorded answer',reasoning:'Recorded thought',model:'Fixture',status:'completed',notice:'',active:false};
test('only retained local clock metadata, never detail, arguments, commands, timestamps or old private step ID',()=>{
 const value=recordedLocalTimeSteps(conversation()).get('turn1')!;
 assert.equal(value.length,1);
 assert.deepEqual(value[0],{kind:'tool',id:'local-time-step:["turn1",0]',toolName:'time_now',status:'Success',argumentsSummary:'',command:null,resultSummary:null,imageCount:0});
 assert.doesNotMatch(JSON.stringify(value),/synthetic-private/);
});
test('actual stored statuses, inconsistent running records withheld, stable identity across status changes',()=>{
 const running={...turn([step('running')]),status:'running' as const};
 const a=recordedLocalTimeSteps(conversation([running])).get('turn1')![0];
 const b=recordedLocalTimeSteps(conversation()).get('turn1')![0];
 assert.equal(a.status,'Running');assert.equal(a.id,b.id);
 for(const [status,expected] of [['failed','Failed'],['interrupted','Unknown']] as const)assert.equal(recordedLocalTimeSteps(conversation([turn([step(status)])])).get('turn1')![0].status,expected);
 assert.equal(recordedLocalTimeSteps(conversation([turn([step('running')])])).size,0);
});
test('whole ordinary-history eligibility fails closed, not mixed safe-looking partial rows',()=>{
 const unsafe=[{...conversation(),mode:'device' as const},{...conversation(),projectId:'p'},conversation([{...turn(),attachments:['fixture']}]),conversation([{...turn(),revisionOf:'fixture'}]),conversation([{...turn(),contextNote:'fixture'}]),conversation([{...turn(),mode:'device'}]),conversation([turn(),{...turn([{...step(),tool:'unknown'}]),id:'turn2'}]),conversation([turn([step(),step()])]),conversation([turn(),turn()]),conversation(Array.from({length:CHAT_LIMITS.turns+1},(_,i)=>({...turn([]),id:String(i)})))];
 for(const fixture of unsafe)assert.equal(recordedLocalTimeSteps(fixture).size,0);
 assert.equal(recordedLocalTimeSteps(undefined).size,0);
});
test('display-only opt-in uses actual timeline work group; default message projections unchanged',()=>{
 const standard=foundationChatMessages([row]);
 assert.deepEqual(standard.map(m=>m.kind),['user','thinking','assistant']);
 const projected=foundationChatMessages([row],standard,recordedLocalTimeSteps(conversation()));
 assert.deepEqual(projected.map(m=>m.kind),['user','thinking','tool','assistant']);
 assert.equal(projected[0],standard[0]);assert.equal(projected[3],standard[2]);
 const entries=toTimelineEntries(projected);
 const work=entries.find(e=>e.kind==='work');
 assert.ok(work);assert.deepEqual(work.messages.map(m=>m.kind),['thinking','tool']);
 assert.deepEqual(foundationChatMessages([row],projected).map(m=>m.kind),['user','thinking','assistant']);
});

import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
class Memory { constructor(private raw=''){} async read(){return this.raw;} async write(value:string){this.raw=value;} }
test('actual controller reopens a seeded ordinary conversation; only stored status appears and no transport is constructed',async()=>{
 let serial=0,transportInstantiations=0;
 const id=()=>String(++serial);
 const storage=new Memory(JSON.stringify({version:1,selectedId:'chat1',conversations:[conversation()]}));
 const chats=new ConversationRepository(storage,id);
 const profiles=new ProfileRepository(new Memory(),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
 const drafts=new DraftRepository(new Memory());
 const controller=new FoundationController({chats,profiles,drafts,uuid:id,transport:()=>{transportInstantiations++;throw Error('No transport in read-only fixture');},load:async()=>{await chats.load();await drafts.load();}});
 await controller.initialize();
 try{
   const state=controller.snapshot().chat;
   assert.equal(state.id,'chat1');assert.equal(state.rows.length,1);assert.equal(state.rows[0].reply,'Recorded answer');
   const visible=state.messages.find(message=>message.kind==='tool');
   assert.equal(visible?.status,'Success');assert.doesNotMatch(JSON.stringify(visible),/synthetic-private/);
   assert.equal(transportInstantiations,0);
 }finally{await controller.flush();}
});

import { createRecordedLocalTimePreviewFixture,RECORDED_LOCAL_TIME_REPLY,RECORDED_LOCAL_TIME_PRIVATE_DETAIL } from '../../../entry/src/main/ets/core/pang/chat/thinkingPreviewFixture';
import { readFileSync } from 'node:fs';
test('actual dedicated own-app preview fixture initializes from its retained local record, no transport attempts',async()=>{
 const f=createRecordedLocalTimePreviewFixture();
 await f.controller.initialize();
 try{
   const chat=f.controller.snapshot().chat;
   assert.equal(chat.id,'local-time-preview-chat');
   assert.equal(chat.rows.length,1);assert.equal(chat.rows[0].reply,RECORDED_LOCAL_TIME_REPLY);
   const cards=chat.messages.filter(m=>m.kind==='tool');
   assert.equal(cards.length,1);
   assert.deepEqual(cards[0],{kind:'tool',id:'local-time-step:["local-time-preview-turn",0]',toolName:'time_now',status:'Success',argumentsSummary:'',command:null,resultSummary:null,imageCount:0});
   assert.ok(!JSON.stringify(chat.messages).includes(RECORDED_LOCAL_TIME_PRIVATE_DETAIL));
   assert.equal(f.requestCount(),0);
 }finally{await f.controller.flush();}
});
test('stored local fixture is omitted from production routes, uses actual shell and explicit dedicated scene',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url);
 const main=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')) as {src:string[]};
 assert.ok(!main.src.includes('pages/PangThinkingPreview'));
 const dedicated=readFileSync(new URL('ets/pages/PangThinkingPreview.ets',root),'utf8');
 assert.ok(dedicated.includes('createRecordedLocalTimePreviewFixture()'));
 assert.ok(dedicated.includes('controller:this.localHistoryFixture.controller'));
 const scene=JSON.parse(readFileSync(new URL('./60-pang-recorded-local-time.json',import.meta.url),'utf8'));
 assert.equal(scene.page,'pages/PangThinkingPreview');
 assert.equal(scene.steps.filter((s:Record<string,unknown>)=>s.type!==undefined).length,0);
 assert.ok(scene.steps.every((s:Record<string,unknown>)=>!(s.tap as {id?:string}|undefined)?.id?.startsWith('eta-send')));
});
