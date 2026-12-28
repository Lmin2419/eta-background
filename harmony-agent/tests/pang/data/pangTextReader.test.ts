// Android EtaBackupJsonStreams.kt @ bc970716. Synthetic local exports only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync,rmSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { SqliteConversationConnection } from '../../eta/support/sqliteConversationConnection';
import { ConversationRepository, ETA_TEXT_IMPORT } from '../../../entry/src/main/ets/core/conversations';
import { RuntimeConversations } from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { MAX_BACKUP_BYTES } from '../../../entry/src/main/ets/core/pang/data/backupEncryption';
import { PangTextReader } from '../../../entry/src/main/ets/core/import/pangTextReader';
import { combineTextPages, selectLocalTextImport } from '../../../entry/src/main/ets/core/import/localConversationImport';
import { externalChatPages } from '../../../entry/src/main/ets/core/import/externalChatArchive';

const read=async(raw:string,width=65536)=>{
  const reader=new PangTextReader(),utf8=new TextDecoder('utf8',{fatal:true});
  const bytes=Buffer.from(raw);
  for(let i=0;i<bytes.length;i+=width){
    const part=bytes.subarray(i,i+width);
    await reader.feed(utf8.decode(part,{stream:i+part.length<bytes.length}),part.length);
  }
  return reader.pages();
};
const doc=(n:number,answer:string)=>{
  const conversations=Array.from({length:n},(_,i)=>({id:'c'+i,title:'题'.repeat(81)+i}));
  const messages=conversations.flatMap((c,i)=>[
    {id:'a'+i,conversationId:c.id,type:'assistant',content:i===n-1?answer:'好 '+i,sortIndex:2},
    {id:'t'+i,conversationId:c.id,type:'tool',content:'hidden tool',sortIndex:1},
    {id:'q'+i,conversationId:c.id,type:'user',content:'问😀 '+i,sortIndex:0}]);
  return {format:'eta-backup',schemaVersion:6,messages,providers:[{apiKey:'hidden key'}],conversations};
};

test('PANG text export reads beyond 8 MB, 1,000 chats and 200,000 characters with complete cross-page selection',async()=>{
  const answer='文'.repeat(2_700_000);
  const raw=JSON.stringify(doc(1001,answer));
  assert.ok(Buffer.byteLength(raw)>8_000_000);
  const pages=await read(raw);
  assert.equal(pages.length,21);
  const full=combineTextPages(pages);
  assert.deepEqual(full.counts,{conversations:1001,messages:2002,omitted:1001});
  assert.equal(full.conversations.at(-1)!.messages[1].text,answer);
  const subset=selectLocalTextImport(full,['preview-1001','preview-1'],ETA_TEXT_IMPORT);
  assert.deepEqual(subset.conversations.map(c=>c.messages[0].text),['问😀 0','问😀 1000']);
  assert.equal(subset.conversations[1].messages[1].text,answer);
  assert.doesNotMatch(JSON.stringify(subset),/hidden tool|hidden key/);
});

test('PANG text projection validates the entire document, including links after the visible page',async()=>{
  const good=doc(1,'好');
  assert.deepEqual(await read(JSON.stringify(good),1),await read(JSON.stringify(good)));
  const bad=doc(52,'bad');
  bad.messages.at(-1)!.conversationId='missing';
  for(const input of [JSON.stringify(bad),JSON.stringify({...good,schemaVersion:7}),
      JSON.stringify(good).slice(0,-1),JSON.stringify(good).replace('"format"','"format":"bad","format"'),
      JSON.stringify({...good,messages:good.messages.concat(good.messages[1])}),
      JSON.stringify({...good,messages:[...good.messages,{...good.messages[1],id:'another'}]}),
      JSON.stringify({...good,conversations:good.conversations.concat(good.conversations)}),
      JSON.stringify({...good,conversations:undefined})]){
    await assert.rejects(read(input,7));
  }
  const reader=new PangTextReader();
  await assert.rejects(reader.feed('{}',MAX_BACKUP_BYTES+1));
  const claude=externalChatPages(JSON.stringify(Array.from({length:51},(_,i)=>({uuid:String(i),chat_messages:[{sender:'human',text:'Hello'}]}))),
    'claude',ETA_TEXT_IMPORT);
  const combined=combineTextPages(claude);
  assert.equal(combined.counts.conversations,51);
  assert.equal(selectLocalTextImport(combined,['preview-1','preview-51'],ETA_TEXT_IMPORT).conversations.length,2);
  assert.throws(()=>combineTextPages([]));
  const pang=await read(JSON.stringify(good));
  assert.throws(()=>combineTextPages(claude.concat(pang)));
});

test('select all on a multi-page import writes once, cancellation never writes, and fresh SQLite preserves long titles and replies',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-text-')),path=join(dir,'local.db');
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const answer='字'.repeat(200001),full=combineTextPages(await read(JSON.stringify(doc(51,answer))));
  const selected=selectLocalTextImport(full,full.conversations.map(c=>c.candidateId),ETA_TEXT_IMPORT);
  let ids=0,writes=0;
  const open=()=>{
    const sql=new SqliteConversationConnection(path);
    sql.native.exec('CREATE TABLE IF NOT EXISTS documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE IF NOT EXISTS conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
    const db=new RuntimeConversations(sql);
    const read=async()=>'',write=async()=>{throw Error('unexpected fallback');};
    const repo=new ConversationRepository({read,write,readDocument:()=>db.open(read),
      writeChanges:async(before,after)=>{writes++;await db.save(before,after,write);}},()=>String(++ids));
    return {sql,repo};
  };
  const first=open();
  try{
    await first.repo.load();
    await assert.rejects(first.repo.appendImportedText(selected,false));
    assert.equal(writes,0);
    assert.equal(await first.repo.appendImportedText(selected,true),51);
    assert.equal(writes,1);
  }finally{first.sql.close();}
  const second=open();
  try{
    await second.repo.load();
    const chats=second.repo.snapshot().conversations;
    assert.equal(chats.length,51);
    assert.equal(chats[50].title,'题'.repeat(81)+'50');
    assert.equal(chats[50].turns[0].request,'问😀 50');
    assert.equal(chats[50].turns[0].reply,answer);
    assert.equal(writes,1);
  }finally{second.sql.close();}
});
