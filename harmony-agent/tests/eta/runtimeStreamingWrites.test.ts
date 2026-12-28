// Runtime checks for ConversationDao.kt / ChunkedTextDao.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync,rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { ConversationRepository, ConversationDocument } from '../../entry/src/main/ets/core/conversations';
import { RuntimeConversations } from '../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { CHUNK_CHARS } from '../../entry/src/main/ets/core/eta/storage/chunkedText';
import type { SqlRow, SqlValue } from '../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { SqliteConversationConnection } from './support/sqliteConversationConnection';

import { DraftRepository } from '../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../entry/src/main/ets/core/foundation/controller';

class MeasuredSql extends SqliteConversationConnection {
  bodyReads=0;
  chunks:number[]=[];
  bytes=0;
  deletes=0;
  queryCommitted(sql:string,args:SqlValue[]):SqlRow[]{
    this.bodyReads++;
    return this.native.prepare(sql).all(...args).map(row=>({...row})) as SqlRow[];
  }
  async execute(sql:string,args:SqlValue[]=[]):Promise<void>{
    if(args[0]==='conversation_messages'&&args[2]==='content'){
      if(sql.startsWith('INSERT INTO agent_text_chunks')){
        this.chunks.push(Number(args[3]));
        this.bytes+=Buffer.byteLength(String(args[4]));
      }else if(sql.startsWith('DELETE FROM agent_text_chunks'))this.deletes++;
    }
    await super.execute(sql,args);
  }
  reset(){this.bodyReads=0;this.chunks=[];this.bytes=0;this.deletes=0;this.executions.length=0;}
}
const unexpected=async():Promise<never>=>{throw Error('legacy fallback');};
async function open(sql:MeasuredSql):Promise<ConversationRepository>{
  const db=new RuntimeConversations(sql);
  const repo=new ConversationRepository({read:unexpected,write:unexpected,readDocument:()=>db.open(unexpected),
    writeChanges:(before,after)=>db.save(before,after,unexpected)},()=> 'unused',()=>5000);
  await repo.load();
  return repo;
}
async function seed(path:string,count:number):Promise<void>{
  const sql=new SqliteConversationConnection(path);
  try{
    sql.native.exec('PRAGMA journal_mode=WAL; CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
    const doc:ConversationDocument={version:1,selectedId:'c0',conversations:Array.from({length:count},(_,i)=>({
      id:'c'+i,title:'话题 '+i,createdAt:i,updatedAt:i,mode:'chat',profileId:'p',
      turns:Array.from({length:i===0&&count>1?2000:1},(_,j)=>({
        id:'t'+j,request:'问题 '+j,reply:j===12?'长'.repeat(100000):'文'.repeat(1000)+j,modelLabel:'demo',
        mode:'chat',status:'completed',startedAt:j,endedAt:j+1,steps:[],notice:''
      }))
    }))};
    await new RuntimeConversations(sql).open(async()=>JSON.stringify(doc));
  }finally{sql.close();}
}

test('500 conversations and 2000 turns stay paged while appending to a 100k reply',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-stream-write-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  await seed(path,500);
  const sql=new MeasuredSql(path);
  let reply='回'.repeat(100000);
  try{
    const repo=await open(sql);
    assert.equal(repo.list().length,500);
    assert.equal(repo.get('c0')!.turns.length,2000);
    assert.equal(sql.bodyReads,0);
    const {context}=await repo.begin('c0','下一问','demo','p','chat','active','',[],32000);
    assert.ok(context.omittedTurns>1900);
    assert.ok(context.messages.length>50);
    const initialReads=sql.bodyReads;
    assert.equal(initialReads,2);
    await repo.progress('c0','active',reply);
    sql.reset();
    const start=performance.now();
    for(let i=0;i<50;i++){
      reply+='续';
      await repo.progress('c0','active',reply);
    }
    const elapsed=performance.now()-start;
    t.diagnostic('SQLite 50 appends: context reads='+initialReads+' stream reads='+sql.bodyReads+
      ' inserts='+sql.chunks.length+' deletes='+sql.deletes+' UTF8 bound bytes='+sql.bytes+
      ' total ms='+elapsed.toFixed(1));
    assert.equal(sql.bodyReads,0);
    assert.deepEqual(sql.chunks,Array.from({length:50},()=>6));
    assert.equal(sql.deletes,0);
    assert.equal(sql.bytes,258225);
    assert.equal(sql.executions.filter(q=>q.startsWith('INSERT INTO pang_turns')).length,0);
    await repo.finish('c0','active','completed',reply);
  }finally{sql.close();}
  const after=new MeasuredSql(path);
  try{
    const repo=await open(after);
    assert.equal(after.bodyReads,0);
    const turns=repo.get('c0')!.turns;
    assert.equal(turns.length,2001);
    assert.equal(turns[12].reply,'长'.repeat(100000));
    assert.equal(turns.at(-1)!.status,'completed');
    assert.equal(turns.at(-1)!.reply,reply);
    assert.equal(repo.list().length,500);
  }finally{after.close();}
});

test('a split emoji, reasoning append and commit rollback preserve both prefixes and the turn metadata',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-stream-unicode-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  await seed(path,1);
  const sql=new MeasuredSql(path);
  const reply='汉'.repeat(CHUNK_CHARS-1)+'😀'+'文'.repeat(CHUNK_CHARS-2);
  const reasoning='想'.repeat(CHUNK_CHARS*2+19);
  const next=reply+'🪁'+'尾'.repeat(CHUNK_CHARS+1);
  try{
    const repo=await open(sql);
    await repo.begin('c0','继续','demo','p','chat','active','',[],32000);
    await repo.progress('c0','active',reply,reasoning);
    const chunks=()=>sql.query("SELECT ownerId,chunkIndex,content FROM agent_text_chunks WHERE field='content' ORDER BY ownerId,chunkIndex");
    const before=await chunks();
    assert.equal(before.length,5);
    sql.failCommit=true;
    await assert.rejects(repo.progress('c0','active',next,reasoning+'续'),/Injected commit failure/);
    sql.failCommit=false;
    assert.deepEqual(await chunks(),before);
    assert.equal(repo.get('c0')!.turns.at(-1)!.reply,reply);
    assert.equal(repo.get('c0')!.turns.at(-1)!.reasoning,reasoning);
    sql.reset();
    await repo.progress('c0','active',next,reasoning+'续');
    // Only the thinking tail and two new answer chunks are written.
    assert.deepEqual(sql.chunks,[2,2,3]);
    assert.equal(sql.deletes,0);
    for(const part of await chunks()){
      assert.ok(String(part.content).length<=CHUNK_CHARS);
      assert.doesNotMatch(String(part.content),/[\uD800-\uDBFF]$|^[\uDC00-\uDFFF]/);
    }
    await repo.annotate('c0','active',{contextNote:'保留注释',usage:{input:10,output:21,total:31}});
    await repo.finish('c0','active','completed',next);
  }finally{sql.close();}
  const after=new MeasuredSql(path);
  try{
    const repo=await open(after);
    const saved=repo.get('c0')!.turns.at(-1)!;
    assert.equal(saved.reply,next);
    assert.equal(saved.reasoning,reasoning+'续');
    assert.equal(saved.contextNote,'保留注释');
    assert.equal(saved.usage?.total,31);
    assert.equal(saved.status,'completed');
  }finally{after.close();}
});

test('missing chunk, same-size replacement and shortening use the full value and leave no stale content',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-stream-correction-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  await seed(path,1);
  const sql=new MeasuredSql(path);
  const reply='原'.repeat(CHUNK_CHARS*3+41);
  const changed='改'+reply;
  const short='最终内容';
  try{
    const repo=await open(sql);
    await repo.begin('c0','继续','demo','p','chat','active','',[],32000);
    await repo.progress('c0','active',reply);
    const key=JSON.stringify(['c0','active','assistant']);
    const content=async()=>(await sql.query("SELECT content FROM agent_text_chunks WHERE ownerId=? AND field='content' ORDER BY chunkIndex",[key]))
      .map(row=>String(row.content)).join('');
    await sql.execute("DELETE FROM agent_text_chunks WHERE ownerId=? AND field='content' AND chunkIndex=1",[key]);
    sql.reset();
    await repo.progress('c0','active',reply+'续');
    assert.deepEqual(sql.chunks,[0,1,2,3]);
    assert.equal(await content(),reply+'续');
    for(const correction of [changed,reply+'新结尾']){
      sql.reset();
      await repo.progress('c0','active',correction);
      assert.deepEqual(sql.chunks,[0,1,2,3]);
      assert.equal(sql.executions.filter(q=>q.startsWith('INSERT INTO pang_turns')).length,1);
      assert.equal(await content(),correction);
    }
    await repo.finish('c0','active','completed',short);
    assert.equal(await content(),'');
    assert.equal((await sql.query('SELECT content FROM conversation_messages WHERE id=?',[key]))[0].content,short);
  }finally{sql.close();}
  const after=new MeasuredSql(path);
  try{assert.equal((await open(after)).get('c0')!.turns.at(-1)!.reply,short);}
  finally{after.close();}
});

test('a projected history page survives new streamed commits and releases earlier bodies when collapsed',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-stream-view-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  await seed(path,500);
  const sql=new MeasuredSql(path);
  try{
    const repo=await open(sql);
    const scratch={read:async()=>'',write:async()=>{}};
    const profiles=new ProfileRepository(scratch,{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'p');
    const controller=new FoundationController({chats:repo,profiles,drafts:new DraftRepository(scratch),
      load:async()=>{},uuid:()=> 'test',transport:()=>{throw Error('no network');}});
    await controller.initialize();
    assert.equal(controller.snapshot().chat.rows[0].id,'t1872');
    controller.pageHistory('c0',true);
    assert.equal(controller.snapshot().chat.rows[0].id,'t1744');
    await repo.begin('c0','下一问','demo','p','chat','active','',[],32000);
    const initial=controller.snapshot().chat.rows;
    assert.equal(initial.length,256);
    assert.equal(initial.at(-1)!.id,'active');
    const reply='答'.repeat(100000);
    await repo.progress('c0','active',reply);
    assert.equal(controller.snapshot().chat.rows.at(-1)!.reply,reply);
    sql.reset();
    let elapsed=0;
    for(let i=0;i<12;i++){
      const text=reply+i;
      await repo.progress('c0','active',text);
      const start=performance.now();
      const chat=controller.snapshot().chat;
      elapsed+=performance.now()-start;
      assert.equal(chat.rows.length,256);
      assert.equal(chat.rows[0].reply,'文'.repeat(1000)+'1745');
      assert.equal(chat.rows.at(-1)!.reply,text);
    }
    t.diagnostic('SQLite 12 projected updates: body reads='+sql.bodyReads+' total projection ms='+elapsed.toFixed(1));
    assert.equal(sql.bodyReads,0);
    sql.failCommit=true;
    await assert.rejects(repo.progress('c0','active','未提交'),/Injected commit failure/);
    sql.failCommit=false;
    assert.equal(controller.snapshot().chat.rows.at(-1)!.reply,reply+'11');
    const separate=repo.get('c0',true)!;
    separate.turns[1745].reply='视图外部修改';
    await repo.finish('c0','active','completed',reply+'完成');
    assert.equal(controller.snapshot().chat.rows[0].reply,'文'.repeat(1000)+'1745');
    assert.equal(sql.bodyReads,0);
    assert.equal(controller.snapshot().chat.rows.at(-1)!.reply,reply+'完成');
    controller.pageHistory('c0',false);
    assert.equal(controller.snapshot().chat.rows.length,128);
    sql.reset();
    controller.pageHistory('c0',true);
    assert.equal(controller.snapshot().chat.rows.length,256);
    assert.ok(sql.bodyReads>0);
    await repo.select('c1');
    assert.equal(controller.snapshot().chat.rows.length,1);
    await repo.select('c0');
    assert.equal(controller.snapshot().chat.rows.length,128);
    assert.equal(controller.snapshot().chat.rows.at(-1)!.reply,reply+'完成');
    // Restoring a different conversation with the same IDs must never
    // revive the previous in-memory view.
    const replacement=repo.get('c1')!;
    replacement.id='c0';
    replacement.turns[0].id='active';
    replacement.turns[0].reply='备份中的同名轮次';
    repo.acceptDocument({version:1,selectedId:'c0',conversations:[replacement]});
    const restored=controller.snapshot().chat.rows;
    assert.equal(restored.length,1);
    assert.equal(restored[0].reply,'备份中的同名轮次');
  }finally{sql.close();}
});
