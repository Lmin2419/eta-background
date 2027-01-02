// core/Cancellation.kt, AgentMemoryStore.kt and ReferenceCatalog.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {operationCancelled,propagateCancellation} from '../../../entry/src/main/ets/core/operationCancellation';
import {AgentMemoryRepository} from '../../../entry/src/main/ets/core/eta/memory/agentMemoryRepository';
import {AgentMemoryUiStore} from '../../../entry/src/main/ets/core/eta/memory/agentMemoryStore';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {loadReferences,memoryEntries,validateReferences} from '../../../entry/src/main/ets/core/pang/chat/referenceCatalog53';
import {encodeReferences} from '../../../entry/src/main/ets/core/pang/chat/referenceTokens53';
import {availableAttachment53} from '../../../entry/src/main/ets/core/pang/media/conversationAttachments53';
import {attachmentKey} from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import type {AttachmentShelf} from '../../../entry/src/main/ets/core/pang/media/chatAttachments';

function store(value:string){
  return {value,fault:undefined as Error|undefined,writeFault:undefined as Error|undefined,
    async read(){if(this.fault)throw this.fault;return this.value;},
    async write(raw:string){if(this.writeFault)throw this.writeFault;this.value=raw;}};
}
function memory(){
  const document=store('retained'),settings=store('true'),diagnostics:string[]=[];
  const repo=new AgentMemoryRepository(document,async raw=>'rev-'+raw,settings);
  const ui=new AgentMemoryUiStore(repo,()=>{},step=>diagnostics.push(step));
  return {document,settings,diagnostics,repo,ui};
}
test('only structured aborts and the exact runtime marker propagate; ordinary failures keep their types',()=>{
  for(const error of [Error('CANCELLED'),Object.assign(Error('interrupted'),{name:'AbortError'}),{code:'ABORT_ERR'}]){
    assert.equal(operationCancelled(error),true);
    assert.throws(()=>propagateCancellation(error),e=>e===error);
  }
  for(const error of [Error('deadline'),Error('could not cancel operation'),Error('CANCELLED in transport'),{code:201},undefined]){
    assert.equal(operationCancelled(error),false);assert.doesNotThrow(()=>propagateCancellation(error));
  }
});
test('cancelled read, switch, save and clear preserve the draft, release busy state, and never log cancellation as an ordinary error',async()=>{
  const {document,settings,diagnostics,ui,repo}=memory();
  const cancel=Error('CANCELLED');
  await ui.refresh(null);ui.draft('draft');
  document.fault=cancel;await assert.rejects(repo.snapshot(),error=>error===cancel);
  await ui.refresh(null);assert.equal(ui.snapshot().isLoading,false);assert.equal(ui.snapshot().notice,'');
  assert.equal(ui.snapshot().draft,'draft');document.fault=undefined;
  settings.writeFault=cancel;await ui.toggle(false);assert.equal(ui.snapshot().enabled,true);
  assert.equal(ui.snapshot().notice,'');settings.writeFault=undefined;await ui.toggle(false);
  assert.equal(ui.snapshot().enabled,false);assert.equal(settings.value,'false');
  document.writeFault=cancel;await ui.save();assert.equal(ui.snapshot().isSaving,false);
  assert.equal(ui.snapshot().canSave,true);assert.equal(ui.snapshot().notice,'');
  await ui.clear();assert.equal(document.value,'retained');assert.equal(ui.snapshot().notice,'');
  assert.equal(ui.snapshot().draft,'draft');assert.deepEqual(diagnostics,[]);
  document.writeFault=Error('disk unavailable');await ui.save();assert.equal(ui.snapshot().notice,'save_failed');
  assert.equal(diagnostics.length,1);document.writeFault=undefined;await ui.save();
  assert.equal(ui.snapshot().notice,'saved');assert.equal(document.value,'draft');
});
test('a cancelled reference load stops before the next source, does not mark missing, and does not send without its reference',async()=>{
  const app=previewController();await app.initialize();
  const {repo,document}=memory();app.ports.memory=repo;
  const id=app.snapshot().chat.id,cancel=Error('CANCELLED');
  const token={start:0,text:'@note',name:'note',memory:[...memoryEntries('retained').keys()][0]};
  let reads=0;
  const original=document.read.bind(document);
  document.read=async()=>{reads++;return original();};
  const mcp=app.ports.mcp!;
  const list=mcp.list.bind(mcp);
  mcp.list=async()=>{throw cancel;};
  await assert.rejects(loadReferences(app.ports,id,[],()=>true),error=>error===cancel);
  assert.equal(reads,0);
  mcp.list=async()=>{throw Error('service unavailable');};
  const catalog=await loadReferences(app.ports,id,[],()=>true);
  assert.equal((await catalog.search('retained',[],()=>true)).some(row=>row.kind==='memory'),true);
  mcp.list=list;
  document.fault=cancel;
  await assert.rejects(validateReferences(app.ports,id,[],[token]),error=>error===cancel);
  app.draft(token.text,encodeReferences([token]));await app.send();
  assert.equal(app.snapshot().error,'');assert.equal(app.snapshot().busy,false);
  assert.equal(app.ports.drafts.message(id).text,token.text);
  assert.equal(app.ports.chats.get(id)?.turns.length,0);
  document.fault=Error('ordinary read failure');
  const resolved=await validateReferences(app.ports,id,[],[token]);assert.equal(resolved.missing,token);
});
test('cancelled file access propagates while an ordinary unavailable file remains a missing attachment',async()=>{
  const key=attachmentKey('12345678-1234-1234-1234-123456789012','notes.txt'),cancel=Error('CANCELLED');
  let error=cancel;
  const shelf={readable:async()=>{throw error;}} as unknown as AttachmentShelf;
  await assert.rejects(availableAttachment53(shelf,'chat',[key],key),cause=>cause===cancel);
  error=Error('missing');assert.equal(await availableAttachment53(shelf,'chat',[key],key),false);
});
