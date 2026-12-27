// Synthetic variants of data/importer/ExternalChatReaderTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { codec,zip } from '../../eta/support/skillFixture';
import { CHAT_LIMITS,ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { externalChatJson,externalChatPages } from '../../../entry/src/main/ets/core/import/externalChatArchive';
import { selectLocalTextImport } from '../../../entry/src/main/ets/core/import/localConversationImport';
const chatgpt={conversation_id:'sample',title:'GPT Export',current_node:'b',create_time:1000,update_time:1001,mapping:{
 root:{message:null},a:{parent:'root',message:{author:{role:'user'},content:{content_type:'multimodal_text',
   parts:[{content_type:'image_asset_pointer',asset_pointer:'ignored image'},'Read this']}}},
 old:{parent:'a',message:{author:{role:'assistant'},content:{content_type:'text',parts:['wrong branch']}}},
 b:{parent:'a',message:{author:{role:'assistant'},content:{content_type:'text',parts:['First','Second']}}}}};
const claude={uuid:'sample',name:'Claude Export',created_at:'2024-01-01T00:00:00Z',chat_messages:[
  {sender:'human',content:[{type:'text',text:'Question'},{type:'image',url:'ignored image'}]},
  {sender:'assistant',content:[],text:'Answer'},{sender:'tool',text:'hidden tool'}]};
const input={decode:(data:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(data),inflateRaw:codec.inflateRaw};
const load=(entries:[string,string][],compressed=true)=>externalChatJson(zip(entries,compressed),input,()=>true);

test('external JSON and numbered ZIP shards import only confirmed text and survive repository reopen',async()=>{
  for(const zipped of [false,true]){
    const raw=zipped?await load([['conversations.json',JSON.stringify([chatgpt])],['nested/conversations-1.json',JSON.stringify([chatgpt,claude])],
      ['conversations_2.json','[]'],['account.json','ignored account'],['assets/image.png','ignored image']]):JSON.stringify([chatgpt,claude]);
    let storage='',seq=0;
    const open=()=>new ConversationRepository({read:async()=>storage,write:async data=>{storage=data;}},()=>String(++seq),()=>1800000000000);
    const repo=open();await repo.load();
    for(const source of ['chatgpt','claude'] as const){
      const pages=externalChatPages(raw,source,CHAT_LIMITS);
      assert.equal(pages.length,1);assert.equal(pages[0].counts.conversations,1);
      const selection=selectLocalTextImport(pages[0],['preview-1'],CHAT_LIMITS);
      const before=storage;
      await assert.rejects(repo.appendImportedText(selection,false));assert.equal(storage,before);
      assert.equal(await repo.appendImportedText(selection,true),1);
    }
    const reopened=open();await reopened.load();
    const rows=reopened.snapshot().conversations;
    assert.deepEqual(rows.map(c=>[c.title,c.turns[0].request,c.turns[0].reply]),
      [['GPT Export','Read this','First\nSecond'],['Claude Export','Question','Answer']]);
    assert.deepEqual(rows.map(row=>[row.createdAt,row.updatedAt]),[[1000000,1001000],[1704067200000,1704067200000]]);
    assert.doesNotMatch(storage,/ignored image|wrong branch|hidden tool|ignored account/);
  }
});
test('unreadable records are counted, large exports paginate without losing order or merging IDs',async()=>{
  const records=Array.from({length:56},(_,n)=>({...claude,uuid:'id-'+n,name:'Chat '+n}));
  const raw=await load([['conversations_0.json',JSON.stringify([{uuid:'bad'},...records,records[0]])]],false);
  const pages=externalChatPages(raw,'claude',CHAT_LIMITS);
  // One malformed and one duplicate chat plus an image block and tool message per record.
  const omitted=2+2*records.length;
  assert.deepEqual(pages.map(p=>p.counts.omitted),[omitted,omitted]);
  assert.deepEqual(pages.map(p=>p.conversations.length),[50,6]);
  assert.equal(pages[1].conversations[0].title,'Chat 50');
  assert.throws(()=>selectLocalTextImport(pages[1],['preview-1'],CHAT_LIMITS));
  assert.throws(()=>externalChatPages('[{"uuid":"bad"}]','claude',CHAT_LIMITS));
});
test('rejects unsafe or duplicate ZIP entries, invalid archives, duplicate JSON keys and cancelled reads',async()=>{
  const valid:[string,string]=['conversations.json',JSON.stringify([chatgpt])];
  for(const path of ['../ignored','a/../b','a:b','/absolute','conversations.json']){
    await assert.rejects(load([valid,[path,'[]']]),e=>e instanceof Error&&!e.message.includes(path));
  }
  await assert.rejects(load([['not-conversations.json','[]']]));
  await assert.rejects(load([['conversations.json','[{"id":"x","id":"y"}]']]));
  await assert.rejects(externalChatJson(zip([valid],true),input,()=>false));
  await assert.rejects(externalChatJson(zip([valid],true).slice(0,-1),input,()=>true));
});
