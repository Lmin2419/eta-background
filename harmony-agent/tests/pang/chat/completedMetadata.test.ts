import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { previewSelectedConversationJson } from '../../../entry/src/main/ets/core/import/conversationPreview';

class Storage {raw='';reads=0;writes=0;async read(){this.reads++;return this.raw;}async write(value:string){this.writes++;this.raw=value;}}
const textImport=()=>previewSelectedConversationJson(JSON.stringify([{uuid:'external-fixture',name:'Imported fixture',chat_messages:[{uuid:'m1',sender:'human',text:'imported text question'},{uuid:'m2',sender:'assistant',text:'imported text answer'}]}]),'claude');
async function fixture(){
  let seq=0,now=100;
  const storage=new Storage(),repo=new ConversationRepository(storage,()=> 'id-'+ ++seq,()=>now,()=>{},2);
  assert.equal(repo.completedLocalChatMetadata(),null);
  await repo.load();assert.deepEqual(repo.completedLocalChatMetadata(),[]);
  const conversation=await repo.create('provider-marker-private','chat');
  await repo.rename(conversation,'Owned fixture');
  const begin=async(mode:'chat'|'device'='chat',label='model-marker-private')=>repo.begin(conversation,'request-marker-private',label,'provider-marker-private',mode);
  return {storage,repo,conversation,begin,clock:(value:number)=>{now=value;}};
}
test('retained terminal chat metadata excludes running, device and imported text; does not copy content or read/write storage',async()=>{
  const f=await fixture();
  const first=await f.begin();f.clock(150);await f.repo.finish(f.conversation,first.turnId,'completed','reply-marker-private','notice-marker-private');
  f.clock(200);const second=await f.begin();f.clock(230);await f.repo.finish(f.conversation,second.turnId,'failed','partial marker','failed-marker-private');
  f.clock(300);const device=await f.begin('device');f.clock(350);await f.repo.finish(f.conversation,device.turnId,'completed','only synthetic device record');
  f.clock(400);await f.repo.appendImportedText(textImport(),true);
  f.clock(450);const running=await f.begin();
  const before=f.repo.snapshot(),raw=f.storage.raw,reads=f.storage.reads,writes=f.storage.writes;
  const rows=f.repo.completedLocalChatMetadata()!;
  assert.deepEqual(rows.map(row=>row.runId),[second.turnId,first.turnId]);
  assert.deepEqual(rows[0],{conversationId:f.conversation,runId:second.turnId,title:'Owned fixture',mode:'chat',status:'failed',startedAt:200,endedAt:230});
  assert.deepEqual(rows[1],{conversationId:f.conversation,runId:first.turnId,title:'Owned fixture',mode:'chat',status:'completed',startedAt:100,endedAt:150});
  assert.equal(f.storage.reads,reads);assert.equal(f.storage.writes,writes);assert.equal(f.storage.raw,raw);
  assert.deepEqual(f.repo.snapshot(),before);
  assert.doesNotMatch(JSON.stringify(rows),/request-marker|reply-marker|notice-marker|provider-marker|model-marker|imported text|imported fixture|partial marker/i);
  rows[0].title='changed copy';assert.equal(f.repo.completedLocalChatMetadata()?.[0].title,'Owned fixture');
  const reopened=new ConversationRepository(f.storage,()=> 'new',()=>999);
  assert.equal(await reopened.load(),1);
  const interrupted=reopened.completedLocalChatMetadata()!.find(row=>row.runId===running.turnId);
  assert.deepEqual(interrupted,{conversationId:f.conversation,runId:running.turnId,title:'Owned fixture',mode:'chat',status:'interrupted',startedAt:450,endedAt:null});
});
test('latest twenty known completions first, unknown clock and interrupted recovery time never invented',async()=>{
  const f=await fixture();
  for(let i=0;i<23;i++){
    f.clock(1000+i*10);const turn=await f.begin();f.clock(1001+i*10);
    await f.repo.finish(f.conversation,turn.turnId,'completed','fixture');
  }
  f.clock(2000);const rollback=await f.begin();f.clock(1500);await f.repo.finish(f.conversation,rollback.turnId,'stopped','fixture');
  f.clock(2000);const malformed=await f.begin();f.clock(9007199254740991);await f.repo.finish(f.conversation,malformed.turnId,'failed','fixture');
  const rows=f.repo.completedLocalChatMetadata()!;
  assert.equal(rows.length,20);
  assert.deepEqual(rows.map(x=>x.endedAt),Array.from({length:20},(_,i)=>1221-i*10));
  assert.ok(!rows.some(x=>x.runId===rollback.turnId||x.runId===malformed.turnId));
  const separate=await fixture();
  separate.clock(500);const back=await separate.begin();separate.clock(400);await separate.repo.finish(separate.conversation,back.turnId,'stopped','fixture');
  separate.clock(500.5);const weird=await separate.begin();separate.clock(700.2);await separate.repo.finish(separate.conversation,weird.turnId,'failed','fixture');
  separate.clock(800);const missingModel=await separate.begin('chat','');separate.clock(900);await separate.repo.finish(separate.conversation,missingModel.turnId,'completed','not proven as model history');
  assert.deepEqual(separate.repo.completedLocalChatMetadata()?.map(row=>[row.runId,row.startedAt,row.endedAt]),[[back.turnId,500,null],[weird.turnId,null,null]]);
});
