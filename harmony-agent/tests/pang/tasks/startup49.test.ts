import test from 'node:test';
import assert from 'node:assert/strict';
import {FoundationController} from '../../../entry/src/main/ets/core/foundation/controller';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {RuntimePreferencesRepository} from '../../../entry/src/main/ets/core/eta/runtimePreferences';

test('startup mode persists and invalid older values keep resume semantics without dropping preferences',async()=>{
  let raw=JSON.stringify({thinkingEnabled:false,autoCompactionEnabled:true,startupConversationMode:'unknown'});
  const fresh=()=>new RuntimePreferencesRepository({read:async()=>raw,write:async text=>{raw=text;}});
  const first=fresh();await first.load();
  assert.equal(first.snapshot().startupConversationMode??'resume_last','resume_last');
  await first.update({startupConversationMode:'new_conversation'});
  const second=fresh();await second.load();
  assert.equal(second.snapshot().startupConversationMode,'new_conversation');
  assert.equal(second.snapshot().thinkingEnabled,false);
});
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {DraftRepository} from '../../../entry/src/main/ets/core/drafts';
async function saved(withTurn=true){
  const memory=()=>{let raw='';return {read:async()=>raw,write:async(text:string)=>{raw=text;}};};
  const chatStorage=memory(),draftStorage=memory(),preferenceStorage=memory();
  let counter=0;
  const fresh=()=>{
    const chats=new ConversationRepository(chatStorage,()=> 'turn'+(++counter));
    const drafts=new DraftRepository(draftStorage),runtimePreferences=new RuntimePreferencesRepository(preferenceStorage);
    const base=previewController().ports;
    let loaded=false;
    return new FoundationController({...base,chats,drafts,runtimePreferences,load:async()=>{
      if(!loaded){
        await base.load();
        await chats.load();await drafts.load();await runtimePreferences.load();
        loaded=true;
      }
    }});
  };
  const host=fresh();await host.initialize();
  const deps=host.ports,id=deps.chats.selectedId;
  if(withTurn)await deps.chats.appendScheduledResult(id,'title','local','test','request','reply',Date.now());
  deps.drafts.setMessage(id,'keep this text');
  await host.flush();await host.updateRuntimePreferences({startupConversationMode:'new_conversation'});
  return {id,fresh};
}
test('only a normal cold start enters a new conversation, preserving unfinished drafts and later selections',async()=>{
  const {id,fresh}=await saved();
  const reopened=fresh();await reopened.initialize();
  const deps=reopened.ports;
  assert.equal(reopened.shellProperties().ready,true);
  assert.notEqual(deps.chats.selectedId,id);
  assert.equal(deps.drafts.message(id).text,'keep this text');
  assert.equal(reopened.shellProperties().chat.input,'');
  await reopened.selectConversation(id);
  await reopened.initialize();
  assert.equal(deps.chats.selectedId,id);
  await reopened.updateRuntimePreferences({startupConversationMode:'resume_last'});
  const again=fresh();await again.initialize();
  assert.equal(again.ports.chats.selectedId,id);
});
test('switching to blank home retains a draft even if its chat never had a persisted turn',async()=>{
  const {fresh}=await saved(false);
  const host=fresh();await host.initialize();
  const kept=host.ports.drafts.editors().find(d=>d.text==='keep this text');
  assert.equal(kept?.retained,true);
  assert.ok(kept&&host.ports.chats.get(kept.id));
  assert.notEqual(host.ports.chats.selectedId,kept?.id);
  await host.flush();
  const reopened=fresh();await reopened.initialize();
  assert.ok(kept&&reopened.ports.chats.get(kept.id));
  assert.equal(reopened.ports.drafts.message(kept!.id).text,'keep this text');
});
test('explicit launches do not replace their destination before the system finishes delivering it',async()=>{
  const {id,fresh}=await saved();
  const direct=fresh();direct.preserveStartupConversation();
  await direct.initialize();
  assert.equal(direct.ports.chats.selectedId,id);
  const recent=fresh();
  assert.equal(await recent.launchFromDesktop('recent','deleted-conversation'),false);
  assert.equal(recent.ports.chats.selectedId,id);
  assert.equal(recent.ports.drafts.message(id).text,'keep this text');
});
