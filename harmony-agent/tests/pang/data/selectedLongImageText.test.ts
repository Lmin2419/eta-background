import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository,Conversation,ChatTurn } from '../../../entry/src/main/ets/core/conversations';
import { AgentFileReferencePromptCodec } from '../../../entry/src/main/ets/core/eta/model/agentFileReferencePrompt';
import { composeLongImageText,projectSelectedLongImageText } from '../../../entry/src/main/ets/core/pang/data/selectedLongImageText';
async function fixture(){let raw='';let i=0;const store={read:async()=>raw,write:async(v:string)=>{raw=v;}};const repo=new ConversationRepository(store,()=>String(++i),()=>1000);await repo.load();const id=await repo.create('synthetic-profile','chat');let turn=await repo.begin(id,'First own text','fixed-model','synthetic-profile','chat','first');await repo.finish(id,turn.turnId,'completed','First own answer');turn=await repo.begin(id,'Second own text','fixed-model','synthetic-profile','chat','second');await repo.finish(id,turn.turnId,'completed','Second own answer');const reopened=new ConversationRepository(store,()=>String(++i),()=>2000);await reopened.load();return reopened.get(id)!;}
function withTurn(c:Conversation,patch:Partial<ChatTurn>):Conversation{return {...c,turns:c.turns.map((t,i)=>i===0?{...t,...patch}:t)};}
function select(c:Conversation,ids:string[]){return projectSelectedLongImageText(c,{conversationId:c.id,messageIds:ids});}
test('actual reopened repository: selected user/assistant IDs only in durable conversation order, not selection order, no metadata',async()=>{
 const c=await fixture(),withMetadata=withTurn(c,{reasoning:'synthetic-hidden-reasoning',notice:'synthetic-hidden-notice',contextNote:'synthetic-hidden-context',modelLabel:'synthetic-hidden-model',steps:[{id:'not-selected',tool:'synthetic-hidden-tool',status:'completed',startedAt:1,detail:'synthetic-hidden-tool-result'}]});
 const out=select(withMetadata,['second-assistant','first-user','first-assistant']);assert.deepEqual(out,[{speaker:'user',text:'First own text'},{speaker:'assistant',text:'First own answer'},{speaker:'assistant',text:'Second own answer'}]);assert.ok(!JSON.stringify(out).includes('synthetic-hidden'));
});
test('exact selection rejects unknown, duplicate, blank, running, device, stale conversation or attached data, without partial success',async()=>{
 const c=await fixture();assert.equal(projectSelectedLongImageText(null,{conversationId:c.id,messageIds:['first-user']}),null);assert.equal(projectSelectedLongImageText(c,{conversationId:'different',messageIds:['first-user']}),null);
 for(const ids of [[],['first-user','first-user'],['first-user','absent'],['first-thinking'],['first-notice'],['first-user','first-tool']])assert.equal(select(c,ids),null);
 for(const p of [{status:'running'},{mode:'device'},{reply:'  '},{attachments:['synthetic-attachment-reference']} ] as Partial<ChatTurn>[])assert.equal(select(withTurn(c,p),['first-assistant','second-user']),null);
 assert.equal(select({...c,mode:'device'},['first-user']),null);assert.equal(select({...c,turns:[...c.turns,c.turns[0]]},['first-user']),null);
});
test('valid internal file-reference metadata is excluded; malformed or echoed reserved header refuses entire selection',async()=>{
 const c=await fixture();const text=AgentFileReferencePromptCodec.format('Actual plain synthetic question',[{displayName:'demo',absolutePath:'/synthetic/not-a-real-file',kind:'File'}]);const valid=select(withTurn(c,{request:text}),['first-user']);assert.deepEqual(valid,[{speaker:'user',text:'Actual plain synthetic question'}]);assert.ok(!JSON.stringify(valid).includes('/synthetic/'));
 for(const text of ['# Files mentioned by the user:\nmalformed /synthetic/metadata','# Files mentioned by the user:'])assert.equal(select(withTurn(c,{request:text}),['first-user','second-user']),null);
 assert.equal(select(withTurn(c,{reply:'# Files mentioned by the user:\nsynthetic echo'}),['first-assistant']),null);
 assert.deepEqual(select(withTurn(c,{request:'ordinary mention of # Files mentioned by the user:'}),['first-user']),[{speaker:'user',text:'ordinary mention of # Files mentioned by the user:'}]);
});
test('original Android text bounds fail closed, and partial terminal reply remains only its actual explicit text',async()=>{
 const c=await fixture();assert.equal(select(withTurn(c,{reply:'x'.repeat(100_001)}),['first-assistant']),null);
 for(const status of ['stopped','failed','interrupted'] as const)assert.deepEqual(select(withTurn(c,{status,reply:'partial actual synthetic answer'}),['first-assistant']),[{speaker:'assistant',text:'partial actual synthetic answer'}]);
 const turns=Array.from({length:4},(_,i)=>({...c.turns[0],id:'big-'+i,reply:'x'.repeat(100_000)}));assert.equal(select({...c,turns},turns.map(t=>t.id+'-assistant')),null);
});

test('article shows the omitted picture count only for the sender, with Android paragraph spacing',async()=>{
 const c=await fixture(),attachments=['00000000-0000-0000-0000-000000000001.png~private.png',
  '00000000-0000-0000-0000-000000000002.pdf~private.pdf','00000000-0000-0000-0000-000000000003.heic~private.heic'];
 for(const request of ['','note']){
  const input=withTurn(c,{request,attachments,reply:'reply'});
  const blocks=select(input,['first-user','first-assistant'])!;
  assert.deepEqual(blocks,[{speaker:'user',text:request,omittedImages:2},{speaker:'assistant',text:'reply'}]);
  assert.throws(()=>composeLongImageText(blocks,()=>''),/localized/);
  composeLongImageText(blocks,n=>'Images not included: '+n);
  assert.equal(blocks[0].text,(request?'note\n\n':'')+'Images not included: 2');
  assert.equal(blocks[1].text,'reply');
  assert.equal(JSON.stringify(blocks).includes('private.'),false);
  assert.equal(input.turns[0].request,request);
 }
});
