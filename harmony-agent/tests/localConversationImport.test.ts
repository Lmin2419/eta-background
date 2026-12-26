import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository, ConversationStorage, CHAT_LIMITS, parseConversationDocument } from '../entry/src/main/ets/core/conversations';
import { previewSelectedConversationJson } from '../entry/src/main/ets/core/import/conversationPreview';
import { planLocalTextImport } from '../entry/src/main/ets/core/import/localConversationImport';
class Storage implements ConversationStorage {
  raw='';writes=0;fail=false;
  async read(){return this.raw;}
  async write(raw:string){if(this.fail)throw Error('WRITE_FAIL');this.raw=raw;this.writes++;}
}
const claude=(text='synthetic question',reply='synthetic answer')=>previewSelectedConversationJson(JSON.stringify([{uuid:'external-id',name:'Imported sample',chat_messages:[{uuid:'e1',sender:'human',text},{uuid:'e2',sender:'assistant',text:reply}]}]),'claude');
const chatgpt=()=>previewSelectedConversationJson(JSON.stringify([{id:'external-id',title:'Imported ChatGPT sample',current_node:'r',mapping:{root:{id:'root',parent:null,message:null},u:{id:'u',parent:'root',message:{author:{role:'user'},content:{content_type:'text',parts:['q']}}},r:{id:'r',parent:'u',message:{author:{role:'assistant'},content:{content_type:'text',parts:['a']}}}}}]),'chatgpt');
const pang=()=>previewSelectedConversationJson(JSON.stringify({format:'eta-backup',schemaVersion:6,conversations:[{id:'external-id',title:'Imported PANG sample'}],messages:[{id:'u',conversationId:'external-id',sortIndex:0,type:'user',content:'q'},{id:'a',conversationId:'external-id',sortIndex:1,type:'assistant',content:'a'}]}),'pang');
async function setup(){
 const store=new Storage();let seq=0;
 const repo=new ConversationRepository(store,()=> 'new-'+(++seq),()=>1000);
 await repo.load();
 const old=await repo.create('existing-profile');
 const t=await repo.begin(old,'old question','old-model','existing-profile','chat');await repo.finish(old,t.turnId,'completed','old answer');
 return {repo,store,old};
}
test('a real confirmed import appends text-only v1 conversations for all 3 formats, with fresh IDs and old history intact',async()=>{
 const {repo,store,old}=await setup();const existing=repo.get(old),selected=repo.selectedId,initial=store.writes;
 for(const candidate of [claude(),chatgpt(),pang()])assert.equal(await repo.appendImportedText(candidate,true),1);
 assert.equal(store.writes,initial+3);assert.equal(repo.selectedId,selected);assert.deepEqual(repo.get(old),existing);
 const imported=repo.snapshot().conversations.filter(c=>c.id!==old);
 assert.equal(imported.length,3);
 for(const c of imported){
  assert.notEqual(c.id,'external-id');assert.equal(c.profileId,'');assert.equal(c.mode,'chat');assert.equal(c.turns[0].status,'completed');
  assert.deepEqual(c.turns[0].steps,[]);assert.equal(c.turns[0].modelLabel,'');assert.equal(c.turns[0].attachments,undefined);
 }
 const reboot=new ConversationRepository(store,()=> 'restart');assert.equal(await reboot.load(),0);
 assert.equal(JSON.stringify(reboot.get(old)),JSON.stringify(parseConversationDocument(store.raw).conversations[0]));assert.equal(reboot.selectedId,selected);
 assert.equal(reboot.snapshot().conversations.length,4);
});
test('cancel, malformed order, oversized text, active run and failed store write preserve history selection and bytes',async()=>{
 const {repo,store,old}=await setup();const oldRaw=store.raw,before=repo.snapshot(),initial=store.writes;
 await assert.rejects(repo.appendImportedText(claude(),false),/确认/);
 const broken=previewSelectedConversationJson(JSON.stringify([{uuid:'a',name:'bad order',chat_messages:[{uuid:'x',sender:'assistant',text:'no preceding human'}]}]),'claude');
 await assert.rejects(repo.appendImportedText(broken,true),/顺序/);
 await assert.rejects(repo.appendImportedText(claude('x'.repeat(CHAT_LIMITS.request+1)),true),/长度/);
 store.fail=true;await assert.rejects(repo.appendImportedText(claude(),true),/WRITE_FAIL/);store.fail=false;
 assert.equal(store.raw,oldRaw);assert.equal(store.writes,initial);assert.deepEqual(repo.snapshot(),before);
 await repo.begin(old,'new question','old-model','existing-profile','chat');
 const active=store.raw;await assert.rejects(repo.appendImportedText(claude(),true),/停止/);assert.equal(store.raw,active);
});
test('multi-conversation commit is one write; a malformed second conversation fails whole batch',async()=>{
 const {repo,store}=await setup();const a=claude(),b=chatgpt();
 const combined={...a,conversations:[...a.conversations,...b.conversations]};
 const count=store.writes;
 assert.equal(await repo.appendImportedText(combined,true),2);assert.equal(store.writes,count+1);
 const prior=store.raw,before=repo.snapshot();
 const invalid={...combined,conversations:[...combined.conversations,{candidateId:'invalid',title:'z'.repeat(81),messages:a.conversations[0].messages}]};
 await assert.rejects(repo.appendImportedText(invalid,true));assert.equal(store.raw,prior);assert.deepEqual(repo.snapshot(),before);
});
test('trailing unanswered user text is preserved as interrupted, never as runnable task',async()=>{
 const {repo,store,old}=await setup();
 const selected=previewSelectedConversationJson(JSON.stringify([{uuid:'one',name:'Incomplete synthetic',chat_messages:[{uuid:'u',sender:'human',text:'unanswered'}]}]),'claude');
 assert.equal(planLocalTextImport(selected,CHAT_LIMITS)[0].turns[0].missingReply,true);
 await repo.appendImportedText(selected,true);
 const c=repo.snapshot().conversations.find(x=>x.id!==old)!;
 assert.equal(c.turns[0].request,'unanswered');assert.equal(c.turns[0].reply,'');assert.equal(c.turns[0].status,'interrupted');
 const reload=new ConversationRepository(store,()=> 'other');assert.equal(await reload.load(),0);
});
test('previous durable empty history remains; transient selected draft stays selected and is not promoted',async()=>{
 const store=new Storage();store.raw=JSON.stringify({version:1,selectedId:'saved-empty',conversations:[{id:'saved-empty',title:'old empty',createdAt:1,updatedAt:1,profileId:'',mode:'chat',turns:[]}]});
 let seq=0;const repo=new ConversationRepository(store,()=> 'id-'+(++seq),()=>100);
 repo.useEtaEmptyConversationPolicy();await repo.load();
 // Existing normal create policy drops persisted empties, so import without
 // creating another draft must keep this existing v1 row during this append.
 const previous=parseConversationDocument(store.raw).conversations[0];
 await repo.appendImportedText(claude(),true);
 assert.deepEqual(parseConversationDocument(store.raw).conversations[0],previous);assert.equal(repo.selectedId,'saved-empty');
 const emptyStore=new Storage();let other=0;const r=new ConversationRepository(emptyStore,()=> 'draft-'+(++other),()=>100);
 r.useEtaEmptyConversationPolicy();await r.load();const ephemeral=await r.create();
 await r.appendImportedText(claude(),true);
 assert.equal(r.selectedId,ephemeral);assert.ok(!parseConversationDocument(emptyStore.raw).conversations.some(c=>c.id===ephemeral));
});
