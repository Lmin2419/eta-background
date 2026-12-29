// CommonTaskRepository.kt, TaskParameters.kt and TaskParameterDialog.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {SavedTasks,templateNames,renderTemplate,savedTaskLimit,savedTaskNameLength,
  savedTaskInstructionLength} from '../../../entry/src/main/ets/core/pang/tasks/savedTasks';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';

const draft={name:'News',instruction:'Articles about {{主题}} for {{first name }}. {{主题 }}',parameterized:true};
test('Android field names, Unicode, trimming, duplicates, missing values and expanded instruction limits',()=>{
 assert.deepEqual(templateNames(draft.instruction),['主题','first name']);
 assert.deepEqual(templateNames('{{ bad}} {{a.b}} {{a-b}} {{_名}} {{'+'a'.repeat(41)+'}}'),['a-b','_名']);
 assert.equal(renderTemplate(draft,['太阳','Ada']),'Articles about 太阳 for Ada. 太阳');
 assert.equal(renderTemplate(draft,['sun','   ']),null);
 assert.equal(renderTemplate({...draft,parameterized:false},[]),draft.instruction);
 const repeated={...draft,instruction:'{{x}}{{x}}'};
 assert.equal(renderTemplate(repeated,['x'.repeat(4000)])?.length,savedTaskInstructionLength);
 assert.equal(renderTemplate(repeated,['x'.repeat(4001)]),null);
});

test('stored templates survive restart, reject stale edits or failed writes, and leave invalid data untouched',async()=>{
 let body='',n=0,fail=false;
 const repo={read:async()=>body,write:async(raw:string)=>{if(fail)throw Error('disk');body=raw;}};
 const open=async()=>{const svc=new SavedTasks(repo,()=>String(++n));await svc.load();return svc;};
 let svc=await open();
 const id=await svc.save(draft);
 svc=await open();assert.deepEqual(svc.snapshot().items[0].parameters,['主题','first name']);
 await svc.save({...draft,name:'Edited'},id,1);
 await assert.rejects(svc.save(draft,id,1),/conflict/);await assert.rejects(svc.remove(id,1),/conflict/);
 assert.equal(svc.instruction(id,1,['x','y']),null);
 fail=true;await assert.rejects(svc.remove(id,2),/disk/);fail=false;
 svc=await open();assert.equal(svc.snapshot().items[0].name,'Edited');await svc.remove(id,2);
 svc=await open();assert.equal(svc.snapshot().items.length,0);
 body='{';svc=await open();assert.equal(svc.snapshot().failed,true);
 await assert.rejects(svc.save(draft));assert.equal(body,'{');
});

test('saved-task caps are exactly Android CommonTaskRepository limits',async()=>{
 let id=0;
 const svc=new SavedTasks({read:async()=>'',write:async()=>{}},()=>String(++id));await svc.load();
 await assert.rejects(svc.save({...draft,name:'x'.repeat(savedTaskNameLength+1)}));
 await assert.rejects(svc.save({...draft,instruction:'x'.repeat(savedTaskInstructionLength+1)}));
 for(let i=0;i<64;i++)await svc.save({...draft,name:'x'.repeat(60),instruction:'x'.repeat(8000)});
 assert.equal(svc.snapshot().items.length,savedTaskLimit);await assert.rejects(svc.save(draft));
});

test('running a parameterized template uses the real controller, keeps prior draft and never opens a phone action',async()=>{
 const shell=previewController();await shell.initialize();const svc=shell.ports.savedTasks!;
 const previous=shell.ports.chats.selectedId;shell.draft('keep this draft');
 const id=await svc.save(draft);
 assert.equal(await shell.runSavedTask(id,1,['topic',' ']),false);
 assert.equal(shell.ports.chats.selectedId,previous);
 assert.equal(shell.openLinePage('Tasks','saved:'+id),true);
 assert.equal(await shell.runSavedTask(id,1,['topic','Tess']),true);
 const current=shell.ports.chats.selectedId;
 assert.notEqual(current,previous);assert.equal(shell.ports.drafts.message(previous).text,'keep this draft');
 await shell.runtime.idleConversation(current);
 assert.equal(shell.ports.chats.get(current)?.mode,'chat');
 assert.equal(shell.ports.chats.get(current)?.turns[0].request,'Articles about topic for Tess. topic');
 assert.equal(shell.snapshot().linePages.length,0);
 shell.foreground(false);
});
