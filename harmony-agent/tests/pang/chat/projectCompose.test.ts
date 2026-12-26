import test from 'node:test';
import assert from 'node:assert/strict';
import { CHAT_LIMITS, ConversationRepository, parseConversationDocument, conversationContext } from '../../../entry/src/main/ets/core/conversations';

class Storage {
  raw=''; failWrite=false;
  async read(){return this.raw;}
  async write(raw:string){if(this.failWrite)throw Error('fixture disk unavailable');this.raw=raw;}
}

async function fixture(){
  let seq=0,forcedId:string|undefined,now=1000;
  const storage=new Storage();
  const repo=new ConversationRepository(storage,()=>forcedId??'id-'+ ++seq,()=>now);
  repo.useEtaEmptyConversationPolicy();await repo.load();
  const project=await repo.createLocalProject('work fixture');
  const prior=await repo.create('profile','chat');
  const run=await repo.begin(prior,'prior question','fixture model','profile','chat');
  await repo.finish(prior,run.turnId,'completed','prior answer');
  return {storage,repo,project,prior,run:run.turnId,force:(value?:string)=>{forcedId=value;},clock:(value:number)=>{now=value;}};
}
test('project compose atomically selects a real project draft, only the explicit first user turn admits it to durable history',async()=>{
  const f=await fixture(),before=f.repo.get(f.prior)!,projects=f.repo.snapshot().projects;
  const id=await f.repo.createInLocalProject(f.project,'profile','fixture model');
  assert.equal(f.repo.selectedId,id);
  const blank=f.repo.get(id)!;
  assert.equal(blank.projectId,f.project);assert.equal(blank.profileId,'profile');assert.equal(blank.preferredModel,'fixture model');
  assert.equal(blank.mode,'chat');assert.deepEqual(blank.turns,[]);
  assert.deepEqual(conversationContext(blank),{messages:[],omittedTurns:0});
  assert.deepEqual(f.repo.get(f.prior),before);assert.deepEqual(f.repo.snapshot().projects,projects);
  const durable=parseConversationDocument(f.storage.raw);
  assert.equal(durable.selectedId,f.prior);assert.deepEqual(durable.conversations.map(c=>c.id),[f.prior]);
  const first=await f.repo.begin(id,'program fixture user explicit first message','fixture model','profile','chat');
  assert.deepEqual(first.context,{messages:[],omittedTurns:0});
  await f.repo.finish(id,first.turnId,'completed','fixture answer');
  const reopened=new ConversationRepository(f.storage,()=> 'reopened');reopened.useEtaEmptyConversationPolicy();await reopened.load();
  assert.equal(reopened.get(id)?.projectId,f.project);assert.equal(reopened.selectedId,id);
  assert.equal(reopened.get(id)?.turns[0].reply,'fixture answer');
  assert.equal(reopened.get(f.prior)?.turns[0].reply,'prior answer');
});
test('invalid project, duplicate IDs, invalid binding or clock and a failed atomic write keep original state',async()=>{
  const f=await fixture(),before=f.repo.snapshot(),raw=f.storage.raw;
  for(const project of ['','missing',' '+f.project])await assert.rejects(f.repo.createInLocalProject(project),/项目不存在/);
  await assert.rejects(f.repo.createInLocalProject(f.project,'','model'),/模型标记/);
  for(const badId of [f.project,f.prior,f.run,'','x'.repeat(129)]){
    f.force(badId);await assert.rejects(f.repo.createInLocalProject(f.project),/会话标记/);
  }
  f.force();f.clock(NaN);
  await assert.rejects(f.repo.createInLocalProject(f.project),/会话时间/);
  f.clock(2000);f.storage.failWrite=true;
  await assert.rejects(f.repo.createInLocalProject(f.project),/fixture disk unavailable/);
  assert.deepEqual(f.repo.snapshot(),before);assert.equal(f.storage.raw,raw);
});
test('project compose respects loaded and empty-history policy plus existing conversation limit',async()=>{
  const unready=new ConversationRepository(new Storage(),()=> 'id');
  await assert.rejects(unready.createInLocalProject('project'),/尚未成功载入/);
  await unready.load();
  await assert.rejects(unready.createInLocalProject('project'),/当前聊天流程/);
  const f=await fixture();
  for(let i=1;i<CHAT_LIMITS.conversations;i++)await f.repo.createInLocalProject(f.project);
  const before=f.repo.snapshot(),raw=f.storage.raw;
  await assert.rejects(f.repo.createInLocalProject(f.project),/50 个会话/);
  assert.deepEqual(f.repo.snapshot(),before);assert.equal(f.storage.raw,raw);
});
test('opening a project draft does not erase previously persisted legacy empty records',async()=>{
  const f=await fixture();
  const data=parseConversationDocument(f.storage.raw);
  data.conversations.push({id:'legacy-empty',title:'existing empty fixture',createdAt:1,updatedAt:1,profileId:'',mode:'chat',turns:[]});
  f.storage.raw=JSON.stringify(data);
  const reopened=new ConversationRepository(f.storage,()=> 'new-project-draft');reopened.useEtaEmptyConversationPolicy();await reopened.load();
  const id=await reopened.createInLocalProject(f.project);
  assert.equal(reopened.selectedId,id);
  const persisted=parseConversationDocument(f.storage.raw);
  assert.equal(persisted.conversations.some(c=>c.id===id),false);
  assert.equal(persisted.conversations.find(c=>c.id==='legacy-empty')?.title,'existing empty fixture');
});
