import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { AgentFileReferencePromptCodec } from '../../../entry/src/main/ets/core/eta/model/agentFileReferencePrompt';

class Storage {raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;}}
async function selected(answer='  **answer**\nnext line  '){
  let index=0;
  const id=()=>'entry-'+ ++index;
  const chats=new ConversationRepository(new Storage(),id);
  const drafts=new DraftRepository(new Storage());
  const profiles=new ProfileRepository(new Storage(),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  const controller=new FoundationController({chats,profiles,drafts,uuid:id,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();},
    transport:()=>({post:async()=>{throw Error('no model');},cancel:()=>{}})});
  await controller.initialize();
  const conversation=chats.selectedId;
  const question=AgentFileReferencePromptCodec.format('   accepted  ',[
    {displayName:'private.txt',absolutePath:'/private/fixture.txt',kind:'File'}]);
  for(const [prompt,reply] of [['first','unused'],[question,answer]]){
    const t=await chats.begin(conversation,prompt,'test','p','chat');
    await chats.finish(conversation,t.turnId,'completed',reply);
  }
  await controller.selectConversation(conversation);
  controller.draft('draft');
  const current=()=>controller.snapshot().chat.messageSelection;
  const owner=controller.claimMessageSelectionPage();
  const ids=controller.snapshot().chat.messages.map(m=>m.id);
  controller.presentMessageSelectionPage(owner,conversation,0,ids);
  assert.ok(controller.startMessageSelection(current().pageToken,conversation,ids[3]));
  const view=current();
  assert.ok(controller.toggleMessageSelection(view.pageToken,conversation,view.session,ids[2]));
  return {controller,current,conversation,ids,owner,chats};
}

test('copy and share use conversation order, speaker names and stripped question metadata',async()=>{
  const {controller,current,chats,conversation}=await selected();
  const view=current();
  assert.equal(controller.readSelectedMessageText(view,'我','PANG'),'我：accepted\n\nPANG：**answer**\nnext line');
  assert.equal(controller.readSelectedMessageText(view,'Me','PANG'),'Me：accepted\n\nPANG：**answer**\nnext line');
  assert.equal(current().active,true);
  controller.completeSelectedMessageText(view);
  assert.equal(current().active,false);
  assert.equal(controller.snapshot().chat.input,'draft');
  assert.equal(chats.get(conversation)?.turns.length,2);
  assert.equal(controller.readSelectedMessageText(view,'我','PANG'),null);
  await controller.flush();
});
test('a stale export cannot read newly checked rows or clear a newer selection or its long image preview',async()=>{
  const {controller,current,conversation,ids}=await selected();
  const before=current();
  assert.ok(controller.toggleMessageSelection(before.pageToken,conversation,before.session,ids[0]));
  assert.equal(controller.readSelectedMessageText(before,'Me','PANG'),null);
  controller.completeSelectedMessageText(before);
  const next=current();
  assert.equal(next.selectedIds.length,3);
  assert.ok(controller.openSelectedLongImage(next.pageToken,conversation,next.session));
  assert.equal(controller.readSelectedMessageText(next,'Me','PANG'),null);
  controller.completeSelectedMessageText(next);
  assert.equal(current().previewOpen,true);
  controller.back();
  controller.back();
  assert.ok(controller.startMessageSelection(current().pageToken,conversation,ids[3]));
  controller.completeSelectedMessageText(before);
  assert.equal(current().active,true);
  await controller.flush();
});
test('a missing rendered page or an unmounted owner invalidates pending export',async()=>{
  const {controller,current,conversation,ids,owner}=await selected();
  const view=current();
  controller.presentMessageSelectionPage(owner,conversation,2,ids.slice(2));
  assert.equal(controller.readSelectedMessageText(view,'Me','PANG'),null);
  const next=current();
  controller.releaseMessageSelectionPage(owner);
  assert.equal(controller.readSelectedMessageText(next,'Me','PANG'),null);
  await controller.flush();
});

test('text export keeps the whole message even when it exceeds Android image budgets',async()=>{
  const body='正文'.repeat(160000)+'end';
  const {controller,current,conversation}=await selected(body);
  const view=current();
  assert.equal(controller.readSelectedMessageText(view,'我','PANG'),'我：accepted\n\nPANG：'+body);
  assert.equal(controller.openSelectedLongImage(view.pageToken,conversation,view.session),false);
  assert.equal(current().previewOpen,false);
  assert.deepEqual(current().selectedIds,view.selectedIds);
  assert.equal(controller.readSelectedMessageText(current(),'我','PANG'),'我：accepted\n\nPANG：'+body);
});
