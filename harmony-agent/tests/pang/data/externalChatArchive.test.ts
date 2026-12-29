// Synthetic variants of data/importer/ExternalChatReaderTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { codec,zip } from '../../eta/support/skillFixture';
import { CHAT_LIMITS,ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { externalChatJson,externalChatPages,externalProblem } from '../../../entry/src/main/ets/core/import/externalChatArchive';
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

import { ETA_TEXT_IMPORT } from '../../../entry/src/main/ets/core/conversations';
import { CHAT_ARCHIVE_BYTES, externalArchivePages } from '../../../entry/src/main/ets/core/import/externalChatArchive';
import { EXTERNAL_LIMITS, ExternalChatFrames } from '../../../entry/src/main/ets/core/import/externalChatReader';

test('Android record framing retains quotes, braces and split escapes at every chunk size',()=>{
  const record={...claude,name:'A [title] } " title \\ 😀'};
  const json='\ufeff  '+JSON.stringify([record,chatgpt])+'\n';
  for(const size of [1,2,3,7,16,127,65536]){
    const result:unknown[]=[];
    const reader=new ExternalChatFrames(item=>result.push(item));
    for(let at=0;at<json.length;at+=size)reader.feed(json.slice(at,at+size));
    reader.finish();
    assert.deepEqual(result,[record,chatgpt]);
  }
  for(const raw of ['[{},]','[{"a":1,"a":2}]','[{}]{}','[{"x":[1}]','[{"x":"unterminated','[[]]']){
    const reader=new ExternalChatFrames(()=>{});
    assert.throws(()=>{reader.feed(raw);reader.finish();});
  }
});

test('Android external files and inflated conversation shards accept more than 8 MB with 512 Ki characters per message',async()=>{
  assert.equal(CHAT_ARCHIVE_BYTES,512*1024*1024);
  const body='文'.repeat(512*1024);
  const records=Array.from({length:6},(_,i)=>({uuid:String(i),name:'标题'.repeat(512),chat_messages:[
    {sender:'human',text:'question'},{sender:'assistant',text:body}
  ]}));
  const invalid={...records[0],uuid:'bad',chat_messages:[{sender:'human',text:body+'extra'}]};
  const raw=JSON.stringify([invalid,...records]);
  assert.ok(Buffer.byteLength(raw)>8_000_000);
  const pages=externalChatPages(raw,'claude',ETA_TEXT_IMPORT);
  assert.deepEqual(pages[0].counts,{conversations:6,messages:12,omitted:1});
  assert.equal(pages[0].conversations[5].messages[1].text,body);
  assert.equal(pages[0].conversations[5].title,'标题'.repeat(30));
  const compressed=zip([['conversations.json',raw]],true);
  let parts=0;
  const archived=await externalArchivePages(compressed,{...input,decodeMember(data,consume){
    const decoder=new TextDecoder('utf-8',{fatal:true});
    for(let at=0;at<data.length;at+=65536){
      parts++;
      consume(decoder.decode(data.subarray(at,at+65536),{stream:at+65536<data.length}));
    }
  }},()=>true,'claude',ETA_TEXT_IMPORT);
  assert.ok(parts>120);
  assert.deepEqual(archived,pages);
});

test('limits belong to individual external records, not the sum of valid message counts',()=>{
  const messages=Array.from({length:10000},(_,i)=>({sender:i%2?'assistant':'human',text:'row '+i}));
  const good={uuid:'x'.repeat(256),chat_messages:messages};
  const broken={...good,uuid:'broken',chat_messages:messages.concat(messages[0])};
  const raw=JSON.stringify([good,broken,{...good,uuid:'second'},{...good,uuid:'third'}]);
  const [page]=externalChatPages(raw,'claude',ETA_TEXT_IMPORT);
  assert.deepEqual(page.counts,{conversations:3,messages:30000,omitted:1});
  assert.equal(page.conversations[2].messages[9999].text,'row 9999');
  const many=Array.from({length:1001},(_,n)=>({uuid:String(n),chat_messages:[{sender:'human',text:'Hello'}]}));
  const pages=externalChatPages(JSON.stringify(many),'claude',ETA_TEXT_IMPORT);
  assert.equal(pages.length,21);
  assert.equal(pages[20].conversations[0].candidateId,'preview-1001');
  assert.throws(()=>externalChatPages(JSON.stringify([claude,...Array(20000).fill({})]),'claude',ETA_TEXT_IMPORT));
});

test('oversize or overly nested external chat skips only that record; structural errors reject the file',()=>{
  const raw='[{"padding":"'+'a'.repeat(EXTERNAL_LIMITS.recordChars)+'"},{"deep":'+'['.repeat(50)+'0'+']'.repeat(50)+'},'+JSON.stringify(chatgpt)+']';
  const [page]=externalChatPages(raw,'chatgpt',ETA_TEXT_IMPORT);
  assert.equal(page.conversations.length,1);
  assert.equal(page.conversations[0].messages[1].text,'First\nSecond');
  assert.equal(page.counts.omitted,4);
  assert.throws(()=>externalChatPages(raw.slice(0,-1),'chatgpt',ETA_TEXT_IMPORT));
});

test('automatic format selection uses the Android stable IDs across mixed JSON, ZIP, restart and duplicate imports',async()=>{
  const raw=JSON.stringify([chatgpt,claude,claude,{unknown:'skip'}]);
  const [page]=externalChatPages(raw,'auto',ETA_TEXT_IMPORT);
  assert.equal(page.unreadable,1);
  assert.deepEqual(page.conversations.map(row=>row.externalSource),['chatgpt','claude']);
  const expected=['import-c99458d2-7fa8-306a-8ebc-e10f2f003bcc','import-d06cfe4e-83fe-3bb5-9035-773ed78682b5'];
  assert.deepEqual(page.conversations.map(row=>row.externalId),expected);
  let storage='',writes=0,seq=0,failed=false;
  const open=()=>new ConversationRepository({read:async()=>storage,write:async s=>{
    if(failed)throw Error('WRITE_FAILED');
    writes++;storage=s;
  }},()=>String(++seq),()=>1800000000000);
  const repo=open();await repo.load();
  const prior=storage;
  failed=true;
  await assert.rejects(repo.appendImportedText(page,true),/WRITE_FAILED/);
  assert.equal(storage,prior);
  failed=false;
  const progress:number[]=[];
  assert.equal(await repo.appendImportedText(page,true,n=>progress.push(n)),2);
  assert.deepEqual(progress,[1,2]);
  const second=open();await second.load();
  const before=writes;
  const [archive]=await externalArchivePages(zip([['conversations.json',raw]],true),input,()=>true,'auto',ETA_TEXT_IMPORT);
  assert.equal(await second.appendImportedText(archive,true,n=>progress.push(n)),0);
  assert.deepEqual(progress,[1,2,1,2]);
  assert.equal(writes,before);
  assert.deepEqual(second.snapshot().conversations.map(c=>c.id),expected);
  const spoof={...archive,conversations:[{...archive.conversations[0],externalId:'chosen-existing-id'}]};
  await assert.rejects(second.appendImportedText(spoof,true),/identity/);
  assert.equal(writes,before);
});

test('external failures use bounded reasons for unknown exports, declared limits, invalid JSON and I/O',()=>{
  for(const [value,problem] of [['[]','unknown'],['[{}]','unknown'],['[{','invalid'],['[{"invalid":}]','invalid'],
    [JSON.stringify([{uuid:'q'.repeat(257),chat_messages:[]}]),'limit']] as const){
    assert.throws(()=>externalChatPages(value,'auto',ETA_TEXT_IMPORT),error=>externalProblem(error)===problem);
  }
  assert.equal(externalProblem(new Error('example local filename')),'unreadable');
});

import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

test('external append joins the backup write guard and can be retried without duplicating conversations',async()=>{
  const c=previewController(true);await c.initialize();
  c.navigate('settings');c.openSettingsCategory('About');assert.equal(c.openLinePage('DataBackup'),true);
  const page=externalChatPages(JSON.stringify([chatgpt]),'chatgpt',CHAT_LIMITS)[0];
  const chosen=selectLocalTextImport(page,['preview-1'],CHAT_LIMITS);
  const before=c.ports.chats.snapshot(),drafts=c.ports.drafts,flush=drafts.flush.bind(drafts);
  let progress=0;
  drafts.flush=async()=>{throw Error('write refused');};
  await assert.rejects(c.appendExternalChats(chosen,n=>progress=n),/BACKUP_PERSISTENCE/);
  assert.deepEqual(c.ports.chats.snapshot(),before);assert.equal(progress,0);assert.equal(c.snapshot().busy,false);
  drafts.flush=flush;
  assert.equal(await c.appendExternalChats(chosen,n=>progress=n),1);
  assert.equal(progress,1);assert.equal(c.ports.chats.snapshot().conversations.length,before.conversations.length+1);
});
