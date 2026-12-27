import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository, CHAT_LIMITS } from '../entry/src/main/ets/core/conversations';
import { previewSelectedConversationJson } from '../entry/src/main/ets/core/import/conversationPreview';
import { selectLocalTextImport } from '../entry/src/main/ets/core/import/localConversationImport';

const preview=previewSelectedConversationJson(JSON.stringify(['First','Second','Third'].map((name,i)=>({uuid:String(i),name,chat_messages:[
  {uuid:'q',sender:'human',text:name+' question'},{uuid:'r',sender:'assistant',text:name+' answer'}
]}))),'claude');
test('selected exact IDs retain source order and report only selected counts',()=>{
  const [a,b,c]=preview.conversations;
  const selected=selectLocalTextImport(preview,[c.candidateId,b.candidateId],CHAT_LIMITS);
  assert.deepEqual(selected.conversations,[b,c]);assert.deepEqual(selected.counts,{conversations:2,messages:4,omitted:0});
  assert.deepEqual(selectLocalTextImport(preview,[a.candidateId],CHAT_LIMITS).conversations,[a]);
  assert.equal(preview.conversations.length,3);
});
test('invalid, empty, ambiguous and stale candidate IDs cannot make an invalid batch eligible',()=>{
  const [a,b]=preview.conversations;
  for(const ids of [[],['not-present'],[a.candidateId,a.candidateId],[a.candidateId,'stale']])
    assert.throws(()=>selectLocalTextImport(preview,ids,CHAT_LIMITS));
  assert.throws(()=>selectLocalTextImport({...preview,conversations:[a,{...b,candidateId:a.candidateId}]},[a.candidateId],CHAT_LIMITS));
  assert.throws(()=>selectLocalTextImport(preview,[a.candidateId],{...CHAT_LIMITS,conversations:1}));
  assert.throws(()=>selectLocalTextImport({...preview,conversations:[a,{...b,title:'x'.repeat(81)}]},[a.candidateId],CHAT_LIMITS));
});
test('cancel cannot write; confirmed subset appends once with existing history and no extra conversation',async()=>{
  let raw='',writes=0,seq=0;
  const repo=new ConversationRepository({read:async()=>raw,write:async value=>{raw=value;writes++;}},()=>String(++seq),()=>1000);
  await repo.load();const old=await repo.create('existing-profile');
  const t=await repo.begin(old,'Retained question','old-model','existing-profile','chat');
  await repo.finish(old,t.turnId,'completed','Retained answer');
  const earlier=repo.get(old);const before=raw,count=writes;
  const selected=selectLocalTextImport(preview,[preview.conversations[1].candidateId],CHAT_LIMITS);
  await assert.rejects(repo.appendImportedText(selected,false));assert.equal(raw,before);
  assert.equal(await repo.appendImportedText(selected,true),1);assert.equal(writes,count+1);
  assert.deepEqual(repo.get(old),earlier);assert.equal(repo.selectedId,old);
  const imported=repo.snapshot().conversations.filter(c=>c.id!==old);
  assert.deepEqual(imported.map(c=>c.title),['Second']);
  assert.equal(imported[0].turns[0].request,'Second question');
  assert.equal(imported[0].turns[0].reply,'Second answer');
});
