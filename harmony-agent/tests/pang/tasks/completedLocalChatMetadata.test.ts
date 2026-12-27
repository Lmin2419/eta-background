import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository, ConversationDocument, CompletedLocalChatMetadata } from '../../../entry/src/main/ets/core/conversations';
import { previewSelectedConversationJson } from '../../../entry/src/main/ets/core/import/conversationPreview';
class Memory { raw='';writes=0; async read(){return this.raw;}async write(raw:string){this.raw=raw;this.writes++;} }
const keys=['conversationId','endedAt','mode','runId','startedAt','status','title'];
function assertNarrow(rows:CompletedLocalChatMetadata[]):void{
  for(const row of rows)assert.deepEqual(Object.keys(row).sort(),keys);
  assert.doesNotMatch(JSON.stringify(rows),/PRIVATE_FIXTURE|duration|provider|modelLabel|request|reply|notice|steps|execution|origin/);
}
test('actual repository unloaded vs empty, stored completed/stopped/failed/interrupted and recovery end unknown; projection neither writes nor publishes',async()=>{
  const memory=new Memory();let time=1000,seq=0,changed=0;const id=()=>`own-${++seq}`;const repo=new ConversationRepository(memory,id,()=>time,()=>{changed++;});
  assert.equal(repo.completedLocalChatMetadata(),null);await repo.load();assert.deepEqual(repo.completedLocalChatMetadata(),[]);
  const c=await repo.create('PRIVATE_FIXTURE_PROFILE','chat');await repo.rename(c,'Own title');
  let t=await repo.begin(c,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','PRIVATE_FIXTURE_PROFILE','chat','complete');time=2000;await repo.finish(c,t.turnId,'completed','PRIVATE_FIXTURE_REPLY','PRIVATE_FIXTURE_NOTICE');
  t=await repo.begin(c,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','PRIVATE_FIXTURE_PROFILE','chat','stop');time=3000;await repo.finish(c,t.turnId,'stopped','PRIVATE_FIXTURE_REPLY','PRIVATE_FIXTURE_NOTICE');
  t=await repo.begin(c,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','PRIVATE_FIXTURE_PROFILE','chat','fail');time=4000;await repo.finish(c,t.turnId,'failed','','PRIVATE_FIXTURE_NOTICE');
  t=await repo.begin(c,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','PRIVATE_FIXTURE_PROFILE','chat','interrupted');assert.equal(repo.completedLocalChatMetadata()?.some(r=>r.runId===t.turnId),false);
  time=999999;const restored=new ConversationRepository(memory,id,()=>time,()=>{changed++;});assert.equal(await restored.load(),1);assert.equal(restored.get(c)?.turns.at(-1)?.endedAt,time);
  const saved=memory.raw,writes=memory.writes,changes=changed,rows=restored.completedLocalChatMetadata()!;
  assert.deepEqual(rows.map(r=>[r.runId,r.status,r.endedAt]),[['fail','failed',4000],['stop','stopped',3000],['complete','completed',2000],['interrupted','interrupted',null]]);assert.ok(rows.every(r=>r.title==='Own title'&&r.mode==='chat'&&r.conversationId===c));assertNarrow(rows);assert.equal(memory.raw,saved);assert.equal(memory.writes,writes);assert.equal(changed,changes);
  rows[0].title='changed local projection only';assert.equal(restored.completedLocalChatMetadata()![0].title,'Own title');
});
test('actual repository excludes explicit selected text imports, empty model marker, device turns and currently non-chat conversation',async()=>{
  const memory=new Memory();let now=1000,seq=0;const repo=new ConversationRepository(memory,()=>`fixture-${++seq}`,()=>now);await repo.load();
  const mixed=await repo.create('fixture-profile','chat');await repo.rename(mixed,'Own mixed title');let t=await repo.begin(mixed,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','fixture-profile','device','device-turn');await repo.finish(mixed,t.turnId,'completed','PRIVATE_FIXTURE_REPLY');
  t=await repo.begin(mixed,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','fixture-profile','chat','ordinary-turn');now=2000;await repo.finish(mixed,t.turnId,'completed','PRIVATE_FIXTURE_REPLY');
  const switched=await repo.create('fixture-profile','chat');t=await repo.begin(switched,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','fixture-profile','chat','old-chat-now-device');await repo.finish(switched,t.turnId,'completed','PRIVATE_FIXTURE_REPLY');await repo.preferences(switched,'fixture-profile','device');
  const noLabel=await repo.create('fixture-profile','chat');t=await repo.begin(noLabel,'PRIVATE_FIXTURE_REQUEST','','fixture-profile','chat','no-label');await repo.finish(noLabel,t.turnId,'completed','PRIVATE_FIXTURE_REPLY');
  const imported=previewSelectedConversationJson(JSON.stringify([{uuid:'synthetic-import',name:'Imported synthetic',chat_messages:[{uuid:'u',sender:'human',text:'PRIVATE_FIXTURE_REQUEST'},{uuid:'a',sender:'assistant',text:'PRIVATE_FIXTURE_REPLY'}]}]),'claude');assert.equal(await repo.appendImportedText(imported,true),1);
  const reopened=new ConversationRepository(memory,()=>`fixture-${++seq}`,()=>now);await reopened.load();const rows=reopened.completedLocalChatMetadata()!;
  assert.deepEqual(rows.map(r=>r.runId),['ordinary-turn']);assert.equal(rows[0].conversationId,mixed);assert.equal(rows[0].title,'Own mixed title');assertNarrow(rows);
});
test('actual fully accepted synthetic backup may retain terminal metadata but no execution provenance; invalid, absent, fractional, rollback and interrupted end unknown',async()=>{
  const storage=new Memory();let seq=0,now=1000;const repo=new ConversationRepository(storage,()=>`restore-${++seq}`,()=>now);await repo.load();const c=await repo.create('fixture','chat');await repo.rename(c,'Own restored title');
  for(const run of ['known','none','rollback','invalid-start','fractional-end','out-of-range','interrupted']){const t=await repo.begin(c,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','fixture','chat',run);now+=1000;await repo.finish(c,t.turnId,'completed','PRIVATE_FIXTURE_REPLY');}
  const doc:ConversationDocument=JSON.parse(storage.raw);const t=doc.conversations[0].turns;
  delete t[1].endedAt;t[2].endedAt=t[2].startedAt-1;t[3].startedAt=1.5;t[4].endedAt=4000.5;t[5].endedAt=8640000000000001;t[6].status='interrupted';
  const incoming=JSON.stringify(doc),target=new ConversationRepository(new Memory(),()=>`new-${++seq}`,()=>9000000);target.acceptCommitted(incoming);const rows=target.completedLocalChatMetadata()!;
  assert.deepEqual(rows.map(r=>[r.runId,r.status,r.endedAt]),[['known','completed',2000],['none','completed',null],['rollback','completed',null],['invalid-start','completed',null],['fractional-end','completed',null],['out-of-range','completed',null],['interrupted','interrupted',null]]);assertNarrow(rows);
});
test('real committed bounded latest twenty, stable tie order and no read-time writes',async()=>{
  const storage=new Memory();let seq=0,now=1000;const repo=new ConversationRepository(storage,()=>`bounded-${++seq}`,()=>now);await repo.load();const c=await repo.create('fixture','chat');await repo.rename(c,'Own bounded title');
  for(let i=0;i<25;i++){const t=await repo.begin(c,'PRIVATE_FIXTURE_REQUEST','PRIVATE_FIXTURE_MODEL','fixture','chat',`run-${i}`);now=1000+Math.floor(i/2);await repo.finish(c,t.turnId,'completed','PRIVATE_FIXTURE_REPLY');}
  const writes=storage.writes,rows=repo.completedLocalChatMetadata()!;assert.equal(rows.length,20);assert.equal(rows[0].runId,'run-24');assert.deepEqual(rows.slice(1,3).map(r=>r.runId),['run-22','run-23']);assert.equal(rows.at(-1)?.runId,'run-4');assert.deepEqual(repo.completedLocalChatMetadata(),rows);assertNarrow(rows);assert.equal(storage.writes,writes);
});
