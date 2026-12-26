import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository, ConversationDocument, parseConversationDocument, conversationContext } from '../../entry/src/main/ets/core/conversations';
import { localProjectConversationMeta, localProjectConversations, localProjectSummaries } from '../../entry/src/main/ets/core/eta/presentation/localProjects';

async function fixture(){
  let raw='';let fail=false;let count=0;let time=1;
  const storage={read:async()=>raw,write:async(value:string)=>{if(fail)throw Error('fixture write failure');raw=value;}};
  const repo=new ConversationRepository(storage,()=>String(++count),()=>++time);
  repo.useEtaEmptyConversationPolicy();await repo.load();
  async function history(text:string){const id=await repo.create();const turn=await repo.begin(id,text,'fixture','','chat');await repo.finish(id,turn.turnId,'completed','answer');return id;}
  return {repo,history,storage,raw:()=>raw,fail:(value:boolean)=>{fail=value;}};
}
test('app-local project create, rename, move between and out, restart; selected history and context unchanged',async()=>{
  const f=await fixture(),a=await f.history('First synthetic chat'),b=await f.history('Second synthetic chat');
  const first=f.repo.get(a)!;const second=f.repo.get(b)!;const originalContext=conversationContext(first);
  const work=await f.repo.createLocalProject('  Workshop  '),study=await f.repo.createLocalProject('Study');
  assert.equal(localProjectSummaries(f.repo.snapshot(),'WORK')[0].id,work);
  await f.repo.renameLocalProject(study,'Reading');
  await f.repo.moveLocalConversation(a,work);await f.repo.moveLocalConversation(b,study);
  assert.equal(f.repo.selectedId,b);
  assert.deepEqual(localProjectConversations(f.repo.snapshot(),work).map(row=>[row.id,row.projectId]),[[b,study],[a,work]]);
  assert.deepEqual({...f.repo.get(a),projectId:undefined},{...first,projectId:undefined});
  assert.deepEqual({...f.repo.get(b),projectId:undefined},{...second,projectId:undefined});
  assert.deepEqual(conversationContext(f.repo.get(a)!),originalContext);
  const restored=new ConversationRepository(f.storage,()=> 'new');restored.useEtaEmptyConversationPolicy();await restored.load();
  assert.equal(restored.get(a)?.projectId,work);assert.equal(restored.get(b)?.projectId,study);
  assert.equal(localProjectSummaries(restored.snapshot(),'Reading')[0].conversationCount,1);
  await restored.moveLocalConversation(a,study);
  assert.equal(localProjectSummaries(restored.snapshot(),'Reading')[0].conversationCount,2);
  await restored.moveLocalConversation(a,null);
  assert.equal(restored.get(a)?.projectId,undefined);assert.equal(restored.get(a)?.title,first.title);
  assert.equal(restored.snapshot().conversations.length,2);assert.deepEqual(conversationContext(restored.get(a)!),originalContext);
});
test('optional project metadata roundtrips actual split-row encoding, old v1 document remains unchanged',async()=>{
  const f=await fixture(),a=await f.history('Legacy fixture');
  const before=parseConversationDocument(f.raw());
  const oldMeta=JSON.parse(localProjectConversationMeta(before));
  assert.deepEqual(oldMeta,{version:1,selectedId:a});assert.equal(before.projects,undefined);
  const project=await f.repo.createLocalProject('New local project');
  const emptyProject=await f.repo.createLocalProject('Empty project persists');
  await f.repo.moveLocalConversation(a,project);
  const canonical=parseConversationDocument(f.raw());
  const meta=JSON.parse(localProjectConversationMeta(canonical));
  const rows=canonical.conversations.map(row=>JSON.parse(JSON.stringify(row)));
  const rebuilt=parseConversationDocument(JSON.stringify({...meta,conversations:rows}));
  assert.deepEqual(rebuilt,canonical);assert.ok(rebuilt.projects?.some(p=>p.id===emptyProject));
  assert.equal(rebuilt.version,1);assert.equal(rebuilt.selectedId,a);
  assert.deepEqual(rebuilt.conversations[0].turns,before.conversations[0].turns);
  const invalids:unknown[]=[{...canonical,projects:[]},{...canonical,projects:[{id:project,name:'Fixture',createdAt:0,updatedAt:0,remote:'unknown'}]}];
  for (const invalid of invalids) assert.throws(()=>parseConversationDocument(JSON.stringify(invalid)));
});
test('failed project creation, rename and moves publish no state, reject running/empty/missing sources',async()=>{
  const f=await fixture(),a=await f.history('Fixture');
  const p=await f.repo.createLocalProject('Fixture project');
  const before=f.repo.snapshot(),raw=f.raw();
  f.fail(true);
  await assert.rejects(()=>f.repo.createLocalProject('Failed project'));
  await assert.rejects(()=>f.repo.renameLocalProject(p,'Failed rename'));
  await assert.rejects(()=>f.repo.moveLocalConversation(a,p));
  assert.deepEqual(f.repo.snapshot(),before);assert.equal(f.raw(),raw);
  f.fail(false);
  await assert.rejects(()=>f.repo.moveLocalConversation(a,'missing'));
  const empty=await f.repo.create();await assert.rejects(()=>f.repo.moveLocalConversation(empty,p));
  const running=await f.repo.begin(a,'Another fixture','model','','chat');
  await assert.rejects(()=>f.repo.moveLocalConversation(a,p));
  await f.repo.finish(a,running.turnId,'completed','answer');
  await f.repo.moveLocalConversation(a,p);assert.equal(f.repo.get(a)?.projectId,p);
});
