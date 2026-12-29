import test from 'node:test';
import assert from 'node:assert/strict';
import { toTimelineEntries } from '../../../entry/src/main/ets/core/eta/agentChatTimelineEntries';
import { foldFinishedTurns } from '../../../entry/src/main/ets/core/eta/turnProcessFold';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { writeAndroidBackup,prepareAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { chatFallback, historyPreview, revisionWasCompacted } from '../../../entry/src/main/ets/core/pang/chat/appState';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';

test('disappeared provider falls back to an enabled model when opened, warns once and persists on send',async()=>{
 const c=previewController();await c.initialize();
 const id=c.snapshot().chat.id,events:string[]=[];
 const off=c.feedback.subscribe((name,arg)=>events.push(name+' '+arg));
 const preferred=c.snapshot().pickerGroups[0].models[0];
 await c.ports.chats.preferences(id,'obsolete','chat','missing');
 await c.ports.chats.waitForNetwork(id,'pending',[]);
 await c.newConversation();await c.selectConversation(id);
 assert.equal(events.length,1);assert.ok(events[0].startsWith('conversation_model_unavailable '));
 assert.equal(c.snapshot().chat.profileId,preferred.providerId);
 assert.equal(c.snapshot().chat.model,preferred.modelId);
 assert.equal(c.ports.chats.get(id)?.profileId,'obsolete');
 c.draft('new request');await c.send();await c.runtime.idle();
 assert.equal(c.ports.chats.get(id)?.profileId,preferred.providerId);
 assert.equal(c.ports.chats.get(id)?.preferredModel,preferred.modelId);
 off();await c.selectConversation(id);assert.equal(events.length,1);
 const profiles=c.ports.profiles.document.profiles.map(p=>({...p,isEnabled:false}));
 assert.equal(chatFallback({...c.ports.profiles.document,profiles}),undefined);
});
test('review marker follows a genuine failed tool once, survives Android restore and never submits when tapped or reopened',async()=>{
 const c=previewController();await c.initialize();
 const id=c.snapshot().chat.id;
 c.draft('review-fixture-49');await c.send();await c.runtime.idle();
 const turn=c.ports.chats.get(id)?.turns[0]!;
 assert.equal(turn.steps.length,1);assert.equal(turn.steps[0].status,'failed');
 assert.equal(turn.reviewFailures,1);
 const assertVisible=()=>{
   const entries=toTimelineEntries(c.snapshot().chat.messages);
   const folded=foldFinishedTurns(entries,false,new Set());
   const summary=folded.find(row=>row.kind==='work');
   assert.ok(summary);
   const expanded=foldFinishedTurns(entries,false,new Set([summary.key]));
   for(const view of [entries,folded,expanded]){
     const markers=view.filter(row=>row.kind==='message'&&row.message.kind==='notice'&&row.message.reviewFailures===1);
     assert.equal(markers.length,1,'the review marker remains available exactly once after completion');
   }
 };
 assertVisible();
 assert.ok(c.snapshot().chat.messages.some(m=>m.kind==='notice'&&m.code==='Marker'&&m.reviewFailures===1));
 await c.newConversation();await c.selectConversation(id);
 assert.equal(c.ports.chats.get(id)?.turns[0].steps.length,1);
 assertVisible();
 const encoded=await writeAndroidBackup(c.ports.chats.snapshot(),c.ports.profiles.document,'',[],{get:async()=>'',put:async()=>{},remove:async()=>{}});
 const restored=prepareAndroidBackup(encoded,()=> 'new').chats.conversations.find(a=>a.id===id)!;
 assert.equal(restored.turns[0].reviewFailures,1);
 assert.equal(restored.turns[0].reply,turn.reply);
});
test('queued model and priority image messages identify their next turn, never displace an active request',async()=>{
 const c=previewController();await c.initialize();
 const events:string[]=[],id=c.snapshot().chat.id;
 c.feedback.subscribe(name=>events.push(name));
 let start!:()=>void,done!:()=>void;
 const started=new Promise<void>(r=>start=r),finished=new Promise<void>(r=>done=r);
 c.ports.transport=()=>({cancel(){done();},async post(){start();await finished;throw Error('cancelled');}});
 c.draft('pending request');await c.send();await started;
 try{
   const active=c.runtime.activity(id)!;
   assert.equal(c.snapshot().conversations.find(r=>r.id===id)?.preview,'PANG 正在思考');
   assert.equal(historyPreview({...active,lastTool:'calendar'},'',(_k,v)=>v),'调用工具：calendar');
   c.openTitleModelPicker();
   const target=c.snapshot().pickerGroups[0].models.find(m=>m.modelId!==c.snapshot().chat.model)!;
   c.confirmPickerModel(target);
   for(let n=0;n<100&&c.snapshot().sheet==='models';n++)await new Promise(r=>setTimeout(r,10));
   assert.ok(events.includes('eta_model_queued_next_turn'));
   c.openTitleModelPicker();
   const original=c.snapshot().pickerGroups[0].models.find(m=>m.modelId===active.model)!;
   c.confirmPickerModel(original);
   for(let n=0;n<100&&c.snapshot().sheet==='models';n++)await new Promise(r=>setTimeout(r,10));
   assert.equal(c.snapshot().chat.queuedModel,false);
   assert.equal(c.snapshot().chat.model,active.model);
   assert.equal(events.filter(e=>e==='eta_model_queued_next_turn').length,1);
   const image=attachmentKey('12345678-1234-1234-1234-123456789000','photo.png');
   c.ports.drafts.setAttachments(id,[image]);c.draft('pending image');await c.send(true);
   assert.equal(c.snapshot().chat.queuedMessages[0].attachments?.[0],image);
   assert.equal(c.snapshot().chat.queuedMessages[0].immediateInterrupt,false);
   assert.ok(events.includes('chat_queue_steer_images_deferred'));
   assert.equal(c.runtime.activity(id)?.id,active.id);assert.ok(c.runtime.active(id));
 }finally{c.runtime.stop(id);done();await c.runtime.idle();}
 assert.equal(c.ports.chats.get(id)?.turns.length,1);
});
test('manual compaction stop and interruption are distinct and a compacted revision warns without deleting raw answers',async()=>{
 const c=previewController();await c.initialize();
 const events:string[]=[],id=c.snapshot().chat.id;
 c.feedback.subscribe(name=>events.push(name));
 for(const mode of ['stop','interrupt']){
   c.draft('compact-stop-48');await c.send();await c.runtime.idle();
   const running=c.compactContext(id);await new Promise(r=>setTimeout(r,30));
   if(mode==='stop')c.cancelCompaction(id);else c.foreground(false);
   await running;c.foreground(true);c.dismissCompactionProblem(id);
 }
 assert.deepEqual(events,['ui_misc_compaction_stopped','ui_misc_compaction_interrupted']);
 c.draft('compact-save-48');await c.send();await c.runtime.idle();await c.compactContext(id);
 const chat=c.ports.chats.get(id)!,first=chat.turns[0].id+'-user';
 assert.ok(revisionWasCompacted(chat,first));c.editMessage(first);
 assert.ok(events.includes('state_ui_the_earlier_context_has_been_compressed_and_will_cf6c86'));
 assert.equal(c.ports.chats.get(id)?.turns.length,3);
});

test('export while streaming first checkpoints the live text, write failures never open a picker or disclose a path',async()=>{
 let fail=false;
 const c=previewController(false,undefined,{beforeChatWrite(){if(fail)throw Error('/private/database/path');}});
 await c.initialize();
 const id=c.snapshot().chat.id;
 let started!:()=>void,release!:()=>void,picker=0;
 const active=new Promise<void>(r=>started=r),finished=new Promise<void>(r=>release=r);
 c.ports.exportLabels=()=>{throw Error('labels read before checkpoint');};
 c.ports.exportMarkdown=async()=>{picker++;return true;};
 c.ports.transport=()=>({cancel(){release();},async post(){return '';},async stream(_url,_h,_body,chunk){
   chunk('data: '+JSON.stringify({choices:[{delta:{content:'partial'}}]})+'\n\n');
   started();await finished;
 }});
 c.draft('first question');await c.send();await active;
 try{
   fail=true;
   const result=await c.exportConversation(id);
   assert.equal(result,'failed');assert.equal(picker,0);
   assert.equal(c.snapshot().error,'无法保存对话，请重试');
   assert.doesNotMatch(c.snapshot().error,/private|path/);
 }finally{fail=false;c.runtime.stop(id);release();await c.runtime.idle();}
});

test('retrying the latest failed answer uses one explicit new request, leaves a draft intact and cannot replay a stale button',async()=>{
 let requests=0;
 const c=previewController(false,undefined,{beforeStream:()=>{requests++;}});
 await c.initialize();
 const id=c.snapshot().chat.id;
 c.draft('review-fixture-49');await c.send();await c.runtime.idle();
 const turn=c.ports.chats.get(id)!.turns[0],message=turn.id+'-assistant';
 assert.equal(turn.steps[0].status,'failed');
 assert.equal(requests,3);
 c.draft('my unsent note');
 await c.recheckAnswer(id,message,'  ');
 await c.recheckAnswer(id,'older-assistant','review the last error');
 await c.newConversation();
 await c.recheckAnswer(id,message,'review the last error');
 assert.equal(requests,3);
 await c.selectConversation(id);
 assert.equal(c.snapshot().chat.input,'my unsent note');
 await Promise.all([c.recheckAnswer(id,message,'review the last error'),c.recheckAnswer(id,message,'duplicate tap')]);
 await c.runtime.idle();
 assert.equal(requests,4);
 assert.equal(c.snapshot().chat.input,'my unsent note');
 assert.deepEqual(c.ports.chats.get(id)!.turns.map(t=>t.request),['review-fixture-49','review the last error']);
 await c.newConversation();await c.selectConversation(id);
 await c.recheckAnswer(id,message,'stale answer');
 await c.runtime.idle();
 assert.equal(requests,4);
 assert.equal(c.snapshot().chat.input,'my unsent note');
 assert.equal(c.ports.chats.get(id)!.turns.length,2);
});
