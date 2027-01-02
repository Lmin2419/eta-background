// Runtime regressions for ConversationDao.kt / AgentConversationStore.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { SqliteConversationConnection } from './support/sqliteConversationConnection';
import { RuntimeConversations, readBackupPayloads } from '../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { SqlValue, SqlRow } from '../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { ConversationRepository, ConversationStorage, ConversationDocument, Conversation, ChatTurn,
  conversationContext } from '../../entry/src/main/ets/core/conversations';
import { messagePage } from '../../entry/src/main/ets/core/eta/conversationDrawer';
import { AgentConversationStore } from '../../entry/src/main/ets/core/eta/storage/agentConversationStore';
import { DraftRepository } from '../../entry/src/main/ets/core/drafts';
import { normalizeSharedContent } from '../../entry/src/main/ets/core/pang/shell/incomingShare';
import { ProfileRepository } from '../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../entry/src/main/ets/core/foundation/controller';
import { fitChatHistory } from '../../entry/src/main/ets/core/contextBudget';

class RuntimeSql extends SqliteConversationConnection {
  damage = false;
  kill = false;
  pages = 0;
  async execute(sql:string, args:SqlValue[]=[]):Promise<void>{
    await super.execute(sql,args);
    if(this.kill&&sql.startsWith('INSERT INTO pang_turns')) {
      // Close a real file connection mid-transaction, without COMMIT or ROLLBACK.
      this.close();
      throw Error('process interrupted');
    }
  }
  async query(sql:string,args:SqlValue[]=[]):Promise<SqlRow[]>{
    const rows=await super.query(sql,args);
    if(sql.includes('FROM conversation_messages ORDER BY conversationId,sortIndex')){
      assert.match(sql,/LIMIT \? OFFSET \?/);assert.ok(rows.length<=128);this.pages++;
      if(this.damage&&rows.length)rows[0].content='损坏的消息';
    }
    return rows;
  }
}

function turn(i:number):ChatTurn {
  return {id:'t'+i,mode:'chat',status:'completed',request:'问题 '+i,reply:'回复 '+i,steps:[],notice:'',
    modelLabel:'m',startedAt:i,endedAt:i+1};
}
function chat(i:number,count=1):Conversation {
  return {id:'c'+i,mode:'chat',title:'聊天 '+i,profileId:'p',createdAt:i,updatedAt:i,
    turns:Array.from({length:count},(_,j)=>turn(j))};
}
function fixture(sql:RuntimeSql,initial:ConversationDocument={version:1,selectedId:'c0',conversations:[chat(0)]}){
  sql.native.exec('CREATE TABLE IF NOT EXISTS documents(id TEXT PRIMARY KEY, payload TEXT NOT NULL); CREATE TABLE IF NOT EXISTS conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
  const db=new RuntimeConversations(sql);
  const legacy={raw:JSON.stringify(initial),reads:0,writes:0};
  const read=async()=>{legacy.reads++;return legacy.raw;};
  const write=async(raw:string)=>{legacy.writes++;legacy.raw=raw;};
  const storage:ConversationStorage={read,write,readDocument:()=>db.open(read),
    writeChanges:(before,after)=>db.save(before,after,write),
    searchMessages:(q,codes,check)=>db.search(q,codes,check)};
  let seq=0;
  const repo=new ConversationRepository(storage,()=> 'created-'+(++seq),()=>4000);
  return {db,legacy,repo};
}

test('500 chats and 2000 turns survive paging, search, an incremental reply and reopen',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  const conversations=Array.from({length:500},(_,i)=>chat(i,i===0?2000:1));
  for(const item of conversations[0].turns)item.reply='文'.repeat(1050)+item.id;
  conversations[1].title='标题'.repeat(10000);
  conversations[0].turns[77].request='x'.repeat(16382)+'跨块搜索';
  conversations[0].turns[100].supplements=[{id:'extra',text:'补充'}];
  conversations[0].turns[100].reasoning='过程';
  conversations[0].turns[100].steps=[{id:'s',tool:'time_now',status:'completed',startedAt:100,endedAt:101,detail:'响应'}];
  conversations[0].turns[101].steps=[{id:'s',tool:'web_search',status:'completed',startedAt:101,detail:'细节'.repeat(12000)}];
  conversations[0].turns[101].notice='回答'.repeat(2000);
  conversations[0].turns[101].contextNote='摘要'.repeat(5000);
  const data:ConversationDocument={version:1,selectedId:'c0',conversations};
  const {repo,legacy,db}=fixture(sql,data);
  assert.ok(legacy.raw.length>2_000_000);
  await repo.load();
  assert.equal(repo.list().length,500);assert.equal(repo.get('c0')?.turns.length,2000);
  assert.ok(sql.pages>=39);assert.equal(legacy.writes,0);assert.equal(legacy.raw,JSON.stringify(data));
  assert.deepEqual(await repo.searchMessages('跨块搜索',[],()=>{}),new Set(['c0']));
  const scratch={read:async()=>'',write:async()=>{}};
  const profiles=new ProfileRepository(scratch,{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'p');
  const controller=new FoundationController({chats:repo,profiles,drafts:new DraftRepository(scratch),
    load:async()=>{},uuid:()=> 'test',transport:()=>{throw Error('history has no network dependency');}});
  await controller.initialize();
  const initial=controller.snapshot().chat;
  assert.equal(initial.rows.length,128);assert.equal(initial.rows[0].id,'t1872');
  controller.pageHistory('c0',true);
  assert.equal(controller.snapshot().chat.rows[0].id,'t1744');
  controller.pageHistory('c0',false);
  assert.equal(controller.snapshot().chat.rows[0].id,'t1872');
  assert.equal(repo.get('c0')?.turns.length,2000);
  const ui=await db.recent('c0');
  assert.equal(ui.messages.length,128);assert.ok(ui.hasEarlierMessages);
  const earlier=await db.earlier('c0',ui.startIndex);
  assert.equal(earlier.startIndex,ui.startIndex-128);
  assert.equal(messagePage(ui.messages,128,30).messages.length,30);
  assert.ok(AgentConversationStore.shouldReleaseEarlierMessages(500));
  sql.executions.length=0;
  const request='请'.repeat(9000),reply='答'.repeat(50000);
  const run=await repo.begin('c0',request,'m','p','chat','next','',[],128000);
  assert.ok(run.context.messages.length>40);
  assert.equal(sql.executions.filter(s=>s.startsWith('INSERT INTO conversation_messages')).length,1);
  await repo.progress('c0',run.turnId,reply,reply);
  await repo.finish('c0',run.turnId,'completed',reply);
  assert.ok(sql.executions.filter(s=>s.startsWith('INSERT INTO conversation_messages')).length<12);
  assert.equal(sql.executions.filter(s=>s.startsWith('INSERT INTO conversation_messages')).length,3);
  assert.equal(sql.executions.filter(s=>s.startsWith('DELETE FROM conversation_messages')).length,0);
  const reopened=fixture(sql);
  await reopened.repo.load();
  assert.equal(reopened.legacy.reads,0);
  assert.equal(reopened.repo.get('c1')?.title,'标题'.repeat(10000));
  const loaded=reopened.repo.get('c0')!;
  assert.equal(loaded.turns.length,2001);
  assert.equal(loaded.turns[100].steps[0].detail,'响应');
  assert.equal(loaded.turns[101].steps[0].detail,'细节'.repeat(12000));
  assert.equal(loaded.turns[101].notice,'回答'.repeat(2000));
  assert.equal(loaded.turns[101].contextNote,'摘要'.repeat(5000));
  assert.equal(loaded.turns[100].supplements![0].text,'补充');
  assert.equal(loaded.turns.at(-1)?.request,request);
  assert.equal(loaded.turns.at(-1)?.reply,reply);
  assert.equal(loaded.turns.at(-1)?.reasoning,reply);
});

test('failed verification keeps 0.9 readable and writable, the next launch retries exactly once',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  sql.damage=true;
  const first=fixture(sql);
  await first.repo.load();
  assert.equal(first.repo.get('c0')?.turns[0].request,'问题 0');
  assert.equal((await sql.query('SELECT * FROM documents')).length,0);
  assert.equal((await sql.query('SELECT * FROM conversation_messages')).length,0);
  await first.repo.rename('c0','保留旧库写入');
  assert.equal(first.legacy.writes,1);
  sql.damage=false;
  const retry=fixture(sql,JSON.parse(first.legacy.raw));await retry.repo.load();
  assert.equal(retry.repo.get('c0')?.title,'保留旧库写入');
  await retry.repo.rename('c0','已切换');assert.equal(retry.legacy.writes,0);
  const again=fixture(sql);await again.repo.load();
  assert.equal(again.legacy.reads,0);assert.equal(again.repo.get('c0')?.title,'已切换');
});

test('connection lost in the middle of a checkpoint preserves the previous partial and user turn',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-chats-'));t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const path=join(dir,'assistant.db'),sql=new RuntimeSql(path),first=fixture(sql);
  await first.repo.load();
  await first.repo.begin('c0','可恢复','m','p','chat','interrupted');
  await first.repo.progress('c0','interrupted','已保存');
  sql.kill=true;
  await assert.rejects(first.repo.progress('c0','interrupted','未提交'));
  const next=new RuntimeSql(path);t.after(()=>next.close());
  const restart=fixture(next);
  assert.equal(await restart.repo.load(),1);
  const turns=restart.repo.get('c0')!.turns;
  assert.equal(turns.length,2);assert.equal(turns[0].reply,'回复 0');
  assert.equal(turns[1].request,'可恢复');assert.equal(turns[1].reply,'已保存');
  assert.equal(turns[1].status,'interrupted');
  assert.equal(await fixture(next).repo.load(),0);
});

test('verified backup and all previous Eta tables participate in the outer transaction',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  const f=fixture(sql);
  await f.repo.load();
  const replacement:ConversationDocument={version:1,selectedId:'c2',conversations:[chat(2,9)]};
  await sql.begin();
  await f.db.replaceInTransaction(replacement);
  await sql.rollback();
  const reverted=fixture(sql);await reverted.repo.load();
  assert.equal(reverted.repo.selectedId,'c0');
  await sql.begin();
  await f.db.replaceInTransaction(replacement);
  await sql.commit();
  assert.equal((await sql.query('SELECT id FROM backup_previous_eta_conversations'))[0].id,'c0');
  const restored=fixture(sql);await restored.repo.load();
  assert.equal(restored.repo.selectedId,'c2');
  assert.equal(restored.repo.get('c2')?.turns.length,9);
});

test('the model window determines history, long drafts and provider lists survive restart',async()=>{
  const c=chat(0,300);
  assert.equal(conversationContext(c,100_000).messages.length,600);
  assert.ok(conversationContext(c,500).omittedTurns>0);
  const prior=conversationContext(c,null).messages;
  const goal={role:'user' as const,content:'当前',currentGoal:true};
  const messages=[{role:'system' as const,content:'系统'},...prior,goal];
  assert.equal(fitChatHistory(messages).messages.length,602);
  assert.equal(fitChatHistory(messages,100,20).messages.at(-1),goal);
  let raw='';
  const storage={read:async()=>raw,write:async(value:string)=>{raw=value;}};
  const drafts=new DraftRepository(storage);
  for(let i=0;i<90;i++)drafts.setMessage('d'+i,'稿'.repeat(24000));
  await drafts.flush();
  const restored=new DraftRepository(storage);await restored.load();
  assert.equal(restored.message('d0').text.length,24000);
  assert.equal(restored.message('d89').text.length,24000);
});

test('legacy whole-document clients keep their contract while the Eta repository admits large messages and project histories',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  const {repo}=fixture(sql);
  repo.useEtaEmptyConversationPolicy();await repo.load();
  const project=await repo.createLocalProject('本地');
  for(let i=0;i<51;i++){
    const id=await repo.createInLocalProject(project);
    const run=await repo.begin(id,'q'+i,'m','p','chat');
    await repo.finish(id,run.turnId,'completed','a'+i);
  }
  const text='甲'.repeat(8001),id=repo.selectedId;
  assert.equal(normalizeSharedContent([{text}],'self',repo.textImportLimits.request).text,text);
  await repo.begin(id,text,'m','p','chat','large');
  await repo.finish(id,'large','completed','乙'.repeat(32001));
  assert.equal(repo.list().length,52);
  const restart=fixture(sql).repo;
  await restart.load();
  assert.equal(restart.list().length,52);
  assert.equal(restart.get(id)?.projectId,project);
  assert.equal(restart.get(id)?.turns[1].request,text);
  assert.equal(restart.get(id)?.turns[1].reply.length,32001);
  let raw='',seq=0;
  const legacy=new ConversationRepository({read:async()=>raw,write:async value=>{raw=value;}},()=>String(++seq));
  legacy.useEtaEmptyConversationPolicy();await legacy.load();
  const oldProject=await legacy.createLocalProject('旧格式');
  for(let i=0;i<50;i++)await legacy.createInLocalProject(oldProject);
  await assert.rejects(legacy.createInLocalProject(oldProject),/50 个会话/);
  await assert.rejects(legacy.begin(legacy.selectedId,text,'m','p','chat'),/8000/);
  assert.throws(()=>normalizeSharedContent([{text}],'self'));
});

test('a fresh transaction lease still cleans up messages, chunks and sidecars, including on backup replacement',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  const {repo,db}=fixture(sql);
  await repo.load();
  await repo.begin('c0','新'.repeat(32000),'m','p','chat','next');
  await repo.finish('c0','next','completed','好'.repeat(32000));
  await sql.execute('PRAGMA foreign_keys=OFF');
  await repo.truncateFrom('c0','next');
  assert.equal((await sql.query('SELECT id FROM pang_turns')).length,1);
  assert.equal((await sql.query('SELECT * FROM agent_text_chunks')).length,0);
  await sql.execute("INSERT INTO conversation_context_checkpoints VALUES('c0','[]','[]')");
  await sql.begin();
  await db.replaceInTransaction({version:1,selectedId:'c2',conversations:[chat(2)]});
  await sql.commit();
  assert.equal((await sql.query('SELECT id FROM pang_turns')).length,1);
  assert.equal((await sql.query('SELECT id FROM pang_chat_headers')).length,1);
  assert.equal((await sql.query('SELECT * FROM conversation_context_checkpoints')).length,0);
  assert.equal((await sql.query('SELECT * FROM conversation_messages')).length,2);
  const restart=fixture(sql).repo;
  await restart.load();
  assert.equal(restart.get('c2')?.turns[0].reply,'回复 0');
  assert.equal(restart.get('c0'),undefined);
});

test('the transaction verifies empty and long draft documents without requesting oversized RDB cells',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  fixture(sql);
  const raw='甲'.repeat(16383)+'🚀'.repeat(40000);
  await sql.execute("INSERT INTO documents VALUES('drafts',?),('blank',''),('exact',?)",[raw,'甲'.repeat(16384)]);
  const rows=await readBackupPayloads(sql,'SELECT id,payload FROM documents');
  assert.equal(rows.get('drafts'),raw);
  assert.equal(rows.get('blank'),'');
  assert.equal(rows.get('exact'),'甲'.repeat(16384));
});

test('a migrated empty history stays durable across an ordinary reply and transient drafts stay private',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  const {repo}=fixture(sql,{version:1,selectedId:'c0',conversations:[chat(0,0)]});
  repo.useEtaEmptyConversationPolicy();
  await repo.load();
  const id=await repo.create();
  await repo.begin(id,'第一条','m','p','chat','q1');
  await repo.finish(id,'q1','completed','回应');
  const draft=await repo.create();
  const restart=fixture(sql).repo;
  await restart.load();
  assert.equal(restart.selectedId,id);
  assert.equal(restart.get(id)?.turns[0].reply,'回应');
  assert.equal(restart.get('c0')?.turns.length,0);
  assert.equal(restart.get(draft),undefined);
});

test('0.9 SQL migration reads each raw chat separately and keeps original tables through a successful reopen',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  const f=fixture(sql);
  const meta=JSON.stringify({version:1,selectedId:'c129'});
  await sql.execute("INSERT INTO documents VALUES('conversation_meta',?)",[meta]);
  for(let i=0;i<130;i++){
    const c=chat(i);
    if(i===129)c.turns[0].reply='😄'.repeat(65537);
    await sql.execute('INSERT INTO conversations VALUES(?,?)',[c.id,JSON.stringify(c)]);
  }
  await f.repo.load();
  assert.equal(f.legacy.reads,0);
  assert.equal(f.repo.selectedId,'c129');
  assert.equal(f.repo.conversationIds().length,130);
  assert.equal(f.repo.hasRun('c129','t0'),true);
  assert.equal(f.repo.hasRunningTurn(),false);
  assert.equal(f.repo.modelBinding('c129')?.profileId,'p');
  assert.equal((await sql.query('SELECT id FROM conversations')).length,130);
  assert.equal((await sql.query("SELECT payload FROM documents WHERE id='conversation_meta'"))[0].payload,meta);
  const next=fixture(sql);
  await next.repo.load();
  assert.equal(next.legacy.reads,0);
  assert.equal(next.repo.get('c129')?.turns[0].reply,'😄'.repeat(65537));
  assert.equal(next.repo.get('c0')?.turns[0].request,'问题 0');
});

test('a 0.9 SQL row that cannot be verified never switches the active table',async t=>{
  const sql=new RuntimeSql();t.after(()=>sql.close());
  const f=fixture(sql);
  await sql.execute("INSERT INTO documents VALUES('conversation_meta',?)",[JSON.stringify({version:1,selectedId:'c0'})]);
  await sql.execute("INSERT INTO conversations VALUES('c0',?)",[JSON.stringify(chat(0))]);
  sql.damage=true;
  await f.repo.load();
  assert.equal(f.legacy.reads,1);
  assert.equal((await sql.query("SELECT id FROM documents WHERE id='pang_eta_active_v1'")).length,0);
  assert.equal((await sql.query('SELECT id FROM conversations')).length,1);
  assert.equal((await sql.query('SELECT id FROM eta_conversations')).length,0);
  sql.damage=false;
  const retry=fixture(sql);await retry.repo.load();
  assert.equal(retry.legacy.reads,0);
  assert.equal((await sql.query("SELECT payload FROM documents WHERE id='pang_eta_active_v1'"))[0].payload,'1');
});

import { spawnSync } from 'node:child_process';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { attachmentAlias, attachmentKey } from '../../entry/src/main/ets/core/pang/media/attachmentKeys';

test('0.9 WAL recovery after process death preserves the old rows, archive, attachments and unfinished turn',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-upgrade-'));
  t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db'),marker=join(root,'inserted');
  const initial=new RuntimeSql(path);
  fixture(initial);
  initial.native.exec('PRAGMA journal_mode=WAL');
  const empty=chat(0,0),archived=chat(1,127),unfinished=chat(2);
  archived.archived=true;
  archived.turns[0].reply='长'.repeat(100000);
  const key=attachmentKey('00000000-0000-4000-8000-000000000001','导入.md');
  const dir=join(root,'chat-attachments',archived.id);
  mkdirSync(dir,{recursive:true});
  writeFileSync(join(dir,attachmentAlias(key)),'attachment contents');
  archived.turns[0].attachments=[key];
  unfinished.turns[0]={...turn(0),status:'running',reply:'上一条已经保存的内容',endedAt:undefined,
    steps:[{id:'lookup',tool:'web_search',status:'running',startedAt:2}]};
  const before=[empty,archived,unfinished].map(c=>({id:c.id,payload:JSON.stringify(c)}));
  const meta=JSON.stringify({version:1,selectedId:unfinished.id});
  await initial.execute("INSERT INTO documents VALUES('conversation_meta',?)",[meta]);
  for(const row of before)await initial.execute('INSERT INTO conversations VALUES(?,?)',[row.id,row.payload]);
  initial.close();
  const worker=fileURLToPath(new URL('./support/migrationCrash48.ts',import.meta.url));
  const crash=spawnSync(process.execPath,['--import','tsx',worker,path,marker],{encoding:'utf8',timeout:30000});
  assert.equal(crash.signal,'SIGKILL',crash.stderr);
  assert.equal(readFileSync(marker,'utf8'),'64');
  const sql=new RuntimeSql(path);
  t.after(()=>sql.close());
  const assertOriginal=async()=>{
    assert.deepEqual(await sql.query('SELECT id,payload FROM conversations ORDER BY rowid'),before);
    assert.equal((await sql.query("SELECT payload FROM documents WHERE id='conversation_meta'"))[0].payload,meta);
  };
  await assertOriginal();
  assert.deepEqual(await sql.query('SELECT id FROM eta_conversations'),[]);
  assert.deepEqual(await sql.query("SELECT id FROM documents WHERE id='pang_eta_active_v1'"),[]);
  const {repo,legacy}=fixture(sql);
  assert.equal(await repo.load(),1);
  assert.equal(legacy.reads,0);
  assert.equal(repo.get(empty.id)?.turns.length,0);
  assert.equal(repo.get(archived.id)?.archived,true);
  assert.equal(repo.get(archived.id)?.turns[0].reply,archived.turns[0].reply);
  const restored=repo.get(archived.id)!.turns[0].attachments![0];
  assert.equal(restored,key);
  assert.equal(readFileSync(join(dir,attachmentAlias(restored)),'utf8'),'attachment contents');
  assert.equal(repo.selectedId,unfinished.id);
  const partial=repo.get(unfinished.id)!.turns[0];
  assert.equal(partial.reply,unfinished.turns[0].reply);
  assert.equal(partial.status,'interrupted');
  assert.equal(partial.steps[0].status,'interrupted');
  const next=fixture(sql);
  assert.equal(await next.repo.load(),0);
  assert.deepEqual(next.repo.snapshot(),repo.snapshot());
  assert.equal((await sql.query('SELECT COUNT(*) AS n FROM pang_turns'))[0].n,128);
  await assertOriginal();
});

class PagedSql extends RuntimeSql {
  bodyPages:string[][]=[];
  chunkReads=0;
  queryCommitted(sql:string,args:SqlValue[]):SqlRow[]{
    if(sql.includes('FROM conversation_messages')){
      assert.ok(args.length>0&&args.length<=128);
      this.bodyPages.push(args.map(String));
    }else if(sql.includes('FROM agent_text_chunks'))this.chunkReads++;
    else assert.fail('unexpected synchronous query');
    return this.native.prepare(sql).all(...args).map(row=>({...row})) as SqlRow[];
  }
}

test('runtime cold open indexes 500 chats and pages 2000 turns on demand, with a 100k answer',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-pages-'));
  t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  const seed=new RuntimeSql(path);
  const conversations=Array.from({length:500},(_,i)=>chat(i,i===0?2000:1));
  const history=conversations[0].turns;
  for(const turn of history)turn.reply='甲'.repeat(1000)+turn.id;
  history[12].reply='长'.repeat(99996)+'跨段命中';
  history[12].reasoning='☀️'.repeat(10001);
  history[1999].request='😀'.repeat(10000);
  conversations[1].turns[0].request='@eta:chunks:v1:1:6';
  conversations[2].turns[0].reply='@eta:chunks:v1:1:6';
  const initial=fixture(seed,{version:1,selectedId:'c0',conversations});
  await initial.repo.load();
  assert.equal(initial.legacy.writes,0);
  seed.close();
  const sql=new PagedSql(path);
  t.after(()=>sql.close());
  const started=performance.now();
  const {repo}=fixture(sql);
  await repo.load();
  assert.equal(sql.pages,0);
  assert.equal(repo.list().length,500);
  assert.equal(repo.list().find(row=>row.id==='c0')!.preview,'😀'.repeat(50));
  assert.equal(repo.list().find(row=>row.id==='c1')!.preview,'@eta:chunks:v1:1:6');
  assert.equal(repo.get('c0')!.turns.length,2000);
  assert.deepEqual(sql.bodyPages,[] as string[][]);
  assert.equal(sql.chunkReads,0);
  const indexed=performance.now();
  const scratch={read:async()=>'',write:async()=>{}};
  const profiles=new ProfileRepository(scratch,{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'p');
  const controller=new FoundationController({chats:repo,profiles,drafts:new DraftRepository(scratch),
    load:async()=>{},uuid:()=> 'test',transport:()=>{throw Error('history has no network dependency');}});
  await controller.initialize();
  const first=controller.snapshot().chat;
  assert.equal(first.rows[0].id,'t1872');
  assert.equal(first.rows.at(-1)!.request,history[1999].request);
  assert.ok(sql.bodyPages.length>0&&sql.bodyPages.length<=3);
  assert.ok(sql.bodyPages.every(page=>page.every(id=>JSON.parse(id)[0]==='c0')));
  assert.equal(sql.chunkReads,1);
  const opened=performance.now();
  assert.equal(controller.snapshot().chat.rows.at(-1)!.request,history[1999].request);
  assert.equal(sql.chunkReads,1);
  controller.pageHistory('c0',true);
  assert.equal(controller.snapshot().chat.rows[0].id,'t1744');
  const paged=performance.now();
  const projectedReads=sql.bodyPages.length;
  assert.equal(controller.snapshot().chat.rows[0].id,'t1744');
  assert.equal(sql.bodyPages.length,projectedReads);
  await repo.select('c1');
  assert.equal(controller.snapshot().chat.rows[0].request,'@eta:chunks:v1:1:6');
  const switched=performance.now();
  assert.deepEqual(await repo.searchMessages('跨段命中',[],()=>{}),new Set(['c0']));
  const searched=performance.now();
  const elapsed=(start:number,end:number)=>(end-start).toFixed(1);
  t.diagnostic('SQLite ms: index='+elapsed(started,indexed)+' open including controller='+elapsed(started,opened)+
    ' earlier='+elapsed(opened,paged)+' select='+elapsed(paged,switched)+' search='+elapsed(switched,searched));
  const source=repo.get('c0')!;
  assert.equal(source.turns[12].reply,history[12].reply);
  assert.equal(source.turns[12].reasoning,history[12].reasoning);
  source.turns[12].reply='uncommitted';
  assert.equal(repo.get('c0')!.turns[12].reply,history[12].reply);
  assert.equal(repo.get('c2')!.turns[0].reply,'@eta:chunks:v1:1:6');
  const lastPageReads=sql.bodyPages.length;
  assert.equal(repo.get('c0')!.turns.at(-1)!.request,history[1999].request);
  assert.ok(sql.bodyPages.length>lastPageReads,'earlier page released after the three-page cache window');
  const exported=JSON.parse(JSON.stringify(repo.snapshot())) as ConversationDocument;
  assert.equal(exported.conversations[0].turns[12].reply,history[12].reply);
  assert.equal(exported.conversations[0].turns[12].reasoning,history[12].reasoning);
  assert.equal(exported.conversations[0].turns[1999].request,history[1999].request);
  await repo.truncateFrom('c0','t17');
  assert.equal(repo.get('c0')!.turns.length,17);
  assert.equal(repo.get('c0')!.turns[12].reply,history[12].reply);
  const next=fixture(sql).repo;
  await next.load();
  assert.deepEqual(next.snapshot(),repo.snapshot());
});

test('the first 0.9 SQL upgrade and a committed backup release bodies before the next restart',async t=>{
  const sql=new PagedSql();
  t.after(()=>sql.close());
  const {repo,db,legacy}=fixture(sql);
  const old=chat(3,143);
  old.turns[63].reasoning='跨页推理';
  old.turns[63].reply='完整'.repeat(50000);
  old.turns[90].steps=[{id:'call',tool:'web_search',startedAt:90,status:'completed',detail:'说明'}];
  const archived=chat(4,0);
  archived.archived=true;
  await sql.execute("INSERT INTO documents VALUES('conversation_meta',?)",[JSON.stringify({version:1,selectedId:'c3'})]);
  for(const c of [old,archived])await sql.execute('INSERT INTO conversations VALUES(?,?)',[c.id,JSON.stringify(c)]);
  await repo.load();
  assert.equal(legacy.reads,0);
  assert.equal(repo.get('c3')!.turns.length,143);
  assert.equal(repo.get('c4')!.archived,true);
  assert.deepEqual(sql.bodyPages,[] as string[][]);
  assert.equal(repo.get('c3')!.turns[63].reply,old.turns[63].reply);
  assert.ok(sql.bodyPages.length>0);
  assert.equal(sql.chunkReads,1);
  sql.bodyPages.length=0;
  const backup:ConversationDocument={version:1,selectedId:'c8',conversations:[chat(8,120),chat(9,120)]};
  backup.conversations[1].turns[37].reply='恢复'.repeat(50000);
  await sql.begin();
  await db.replaceInTransaction(backup);
  const staged=await db.stagedView(backup);
  await sql.commit();
  repo.acceptDocument(staged);
  assert.equal(repo.list().length,2);
  assert.equal(repo.get('c9')!.turns.length,120);
  assert.equal(repo.snapshot().selectedId,'c8');
  assert.deepEqual(sql.bodyPages,[] as string[][]);
  assert.equal(repo.get('c9')!.turns[37].reply,backup.conversations[1].turns[37].reply);
  assert.equal(sql.bodyPages.length,1);
  assert.equal(sql.chunkReads,2);
  await repo.annotate('c9','t37',{contextNote:'备注'});
  await repo.truncateFrom('c8','t1');
  assert.equal(repo.get('c8')!.turns[0].reply,backup.conversations[0].turns[0].reply);
  const opened=fixture(sql);
  await opened.repo.load();
  assert.equal(opened.repo.get('c9')!.turns[37].contextNote,'备注');
  assert.equal(opened.repo.get('c9')!.turns[37].reply,backup.conversations[1].turns[37].reply);
});

test('streamed SQL migration verifies each conversation before setting the activation marker',async t=>{
  class BadPage extends PagedSql {
    override async query(sql:string,args:SqlValue[]=[]):Promise<SqlRow[]>{
      const rows=await super.query(sql,args);
      if(rows.length&&sql.includes('FROM conversation_messages WHERE conversationId=?')&&sql.includes('ORDER BY sortIndex LIMIT')&&args[0]==='c2')
        rows[0].content='页内容不一致';
      return rows;
    }
  }
  const sql=new BadPage();
  t.after(()=>sql.close());
  const {repo,legacy}=fixture(sql);
  await sql.execute("INSERT INTO documents VALUES('conversation_meta',?)",[JSON.stringify({version:1,selectedId:'c0'})]);
  for(let i=0;i<3;i++)await sql.execute('INSERT INTO conversations VALUES(?,?)',['c'+i,JSON.stringify(chat(i))]);
  await repo.load();
  assert.equal(legacy.reads,1);
  assert.equal((await sql.query("SELECT id FROM documents WHERE id='pang_eta_active_v1'")).length,0);
  assert.equal((await sql.query('SELECT id FROM conversations')).length,3);
  assert.equal((await sql.query('SELECT id FROM eta_conversations')).length,0);
});

test('Android manual rename and role titles preserve complete names across 80 UTF-16 units and chunk boundaries',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-titles-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  const characterName='角'.repeat(79)+'😀保留完整名称';
  const title='名'.repeat(79)+'😀'+'长'.repeat(20000)+'结束';
  const first=new PagedSql(path);
  let id='';
  try{
    const {repo}=fixture(first);
    await repo.load();
    id=await repo.create('p','chat',{characterId:'sample',characterName,cardSnapshotJson:'{}',userName:'用户',userDescription:''});
    assert.equal(repo.get(id)?.title,characterName);
    await repo.rename('c0','  '+title+'  ');
    await assert.rejects(repo.rename('c0','  '),/不能为空/);
    assert.equal(repo.get('c0')?.title,title);
    assert.equal(repo.get('c0')?.manualTitle,true);
  }finally{first.close();}
  const after=new PagedSql(path);
  try{
    const {repo}=fixture(after);
    await repo.load();
    assert.equal(repo.get(id)?.title,characterName);
    assert.equal(repo.get('c0')?.title,title);
    assert.equal(repo.get('c0')?.manualTitle,true);
    assert.equal(repo.list('结束')[0].id,'c0');
    assert.equal(after.bodyPages.length,0);
  }finally{after.close();}
});

for(const point of ['during-write','before-commit','after-commit']){
  test('0.9 paged WAL migration, process death '+point+' and two cold opens',async t=>{
    const root=mkdtempSync(join(tmpdir(),'pang-paged-upgrade-'));
    t.after(()=>rmSync(root,{recursive:true,force:true}));
    const path=join(root,'assistant.db'),report=join(root,'death.json');
    const chats=Array.from({length:130},(_,i)=>chat(i,0));
    const archived=chat(65,129),unfinished=chat(129);
    archived.archived=true;
    const key=attachmentKey('00000000-0000-4000-8000-000000000007','会议纪要.md');
    const dir=join(root,'chat-attachments',archived.id);
    mkdirSync(dir,{recursive:true});
    const file=join(dir,attachmentAlias(key)),contents=Buffer.from('章节一\n记录📝');
    writeFileSync(file,contents);
    archived.turns[64].attachments=[key];
    archived.turns[64].reply='长'.repeat(100_000);
    archived.turns[64].reasoning='跨页推理';
    unfinished.turns[0]={...turn(0),status:'running',reply:'未完成的回答',endedAt:undefined,
      steps:[{id:'unfinished',tool:'web_search',status:'running',startedAt:1}]};
    chats[65]=archived;
    chats[129]=unfinished;
    const rows=chats.map(c=>({id:c.id,payload:JSON.stringify(c)}));
    const meta=JSON.stringify({version:1,selectedId:unfinished.id});
    const initial=new PagedSql(path);
    try{
      fixture(initial);
      initial.native.exec('PRAGMA journal_mode=WAL');
      await initial.begin();
      await initial.execute("INSERT INTO documents VALUES('conversation_meta',?)",[meta]);
      for(const row of rows)await initial.execute('INSERT INTO conversations VALUES(?,?)',[row.id,row.payload]);
      await initial.commit();
    }finally{initial.close();}
    const worker=fileURLToPath(new URL('./support/pagedMigrationCrash48.ts',import.meta.url));
    const crash=spawnSync(process.execPath,['--import','tsx',worker,path,report,point],{encoding:'utf8',timeout:30000});
    assert.equal(crash.signal,'SIGKILL',crash.stderr);
    assert.deepEqual(JSON.parse(readFileSync(report,'utf8')),
      {at:point,inserted:point==='during-write'?64:130,activated:point!=='during-write'});
    const original=async(sql:PagedSql)=>{
      assert.deepEqual(await sql.query('SELECT id,payload FROM conversations ORDER BY rowid'),rows);
      assert.deepEqual(await sql.query("SELECT payload FROM documents WHERE id='conversation_meta'"),[{payload:meta}]);
      assert.deepEqual(readFileSync(file),contents);
    };
    const activated=async(sql:PagedSql,committed:boolean)=>{
      assert.deepEqual(await sql.query("SELECT payload FROM documents WHERE id='pang_eta_active_v1'"),committed?[{payload:'1'}]:[]);
      assert.deepEqual(await sql.query('SELECT COUNT(*) AS n FROM eta_conversations'),[{n:committed?130:0}]);
      assert.deepEqual(await sql.query('SELECT COUNT(*) AS n FROM pang_turns'),[{n:committed?130:0}]);
      assert.deepEqual(await sql.query('PRAGMA foreign_key_check'),[]);
    };
    let recovered:ConversationDocument|undefined;
    for(const launch of [1,2]){
      const sql=new PagedSql(path);
      try{
        await original(sql);
        await activated(sql,launch===2||point==='after-commit');
        const {repo,legacy}=fixture(sql);
        assert.equal(await repo.load(),launch===1?1:0);
        assert.equal(legacy.reads,0);
        assert.equal(repo.selectedId,unfinished.id);
        assert.equal(repo.get(chats[128].id)?.turns.length,0);
        assert.equal(repo.get(archived.id)?.archived,true);
        assert.equal(sql.chunkReads,0);
        assert.ok(sql.bodyPages.every(page=>page.every(id=>JSON.parse(id)[0]===unfinished.id)));
        const old=repo.get(archived.id)!.turns;
        assert.equal(old.length,129);
        assert.deepEqual(old[64].attachments,[key]);
        assert.equal(old[64].reply,archived.turns[64].reply);
        assert.equal(old[64].reasoning,archived.turns[64].reasoning);
        assert.ok(sql.chunkReads>0);
        const last=repo.get(unfinished.id)!.turns[0];
        assert.equal(last.reply,unfinished.turns[0].reply);
        assert.equal(last.status,'interrupted');
        assert.equal(last.steps[0].status,'interrupted');
        const current=repo.snapshot();
        if(recovered)assert.deepEqual(current,recovered);
        else recovered=structuredClone(current);
        await activated(sql,true);
        await original(sql);
      }finally{sql.close();}
    }
  });
}

class BackgroundSql extends RuntimeSql {
  readonly backgroundReads=true;
  reads=0;
  corrupt=false;
  delay?:Promise<void>;
  async queryCommitted(sql:string,args:SqlValue[]):Promise<SqlRow[]>{
    this.reads++;
    if(this.delay)await this.delay;
    const rows=await this.query(sql,args);
    if(sql.includes('FROM agent_text_chunks')&&this.corrupt)return rows.slice(1);
    return rows;
  }
}

test('native history waits for complete chunks, preserves the visible tail on failure and ignores late pages',async t=>{
  const sql=new BackgroundSql();t.after(()=>sql.close());
  const chats=[chat(0,385),chat(1)];
  chats[0].turns[130].reply='分页'.repeat(30000);
  chats[1].turns[0].request='另一个对话';
  chats[0].turns[384].retryRounds=[1,2];
  await fixture(sql,{version:1,selectedId:'c0',conversations:chats}).repo.load();
  const {repo}=fixture(sql);
  await repo.load();
  const scratch={read:async()=>'',write:async()=>{}};
  const profiles=new ProfileRepository(scratch,{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'p');
  const controller=new FoundationController({chats:repo,profiles,drafts:new DraftRepository(scratch),
    load:async()=>{},uuid:()=> 'history',transport:()=>{throw Error('unexpected network access');}});
  await controller.initialize();
  const first=controller.snapshot().chat;
  assert.equal(first.rows[0].id,'t257');
  assert.equal(first.earlierTurns,257);
  assert.equal(sql.reads,0);
  let release=()=>{};
  sql.delay=new Promise<void>(resolve=>{release=resolve;});
  const loading=controller.pageHistory('c0',true);
  await controller.pageHistory('c0',true);
  assert.equal(sql.reads,1);
  assert.equal(controller.snapshot().chat.historyLoadState,'Loading');
  assert.deepEqual(controller.snapshot().chat.rows,first.rows);
  sql.corrupt=true;release();await loading;
  assert.equal(controller.snapshot().chat.historyLoadState,'Failed');
  assert.deepEqual(controller.snapshot().chat.rows,first.rows);
  sql.corrupt=false;
  await controller.pageHistory('c0',true);
  const second=controller.snapshot().chat;
  assert.equal(second.historyLoadState,'Idle');
  assert.equal(second.rows[0].id,'t129');
  assert.equal(second.rows[1].reply,chats[0].turns[130].reply);
  assert.deepEqual(second.rows.slice(128),first.rows);
  sql.delay=new Promise<void>(resolve=>{release=resolve;});
  const late=controller.pageHistory('c0',true);
  sql.delay=undefined;
  await repo.select('c1');
  assert.equal(controller.snapshot().chat.rows[0].request,'另一个对话');
  release();await late;
  assert.equal(controller.snapshot().chat.rows.length,1);
  assert.equal(controller.snapshot().chat.historyLoadState,'Idle');
  const full=await repo.readHistory('c0');
  assert.equal(full?.turns.length,385);
  assert.equal(full?.turns[0].reply,chats[0].turns[0].reply);
  assert.equal((await repo.readHistory('c0',1))?.turns[0].id,'t384');
});

test('a branch from the visible tail of a cold conversation preserves all unrendered source bodies',async t=>{
  const sql=new BackgroundSql();t.after(()=>sql.close());
  const source=chat(0,300);
  source.turns[1].request='旧问题'.repeat(12000);
  source.turns[7].reply='最早的回答'.repeat(11000);
  source.turns[19].reasoning='旧的思考';
  source.turns[29].attachments=['first-image'];
  await fixture(sql,{version:1,selectedId:'c0',conversations:[source]}).repo.load();
  const {repo}=fixture(sql);
  await repo.load();
  const target=source.turns[247].id+'-assistant';
  let copied=0;
  sql.corrupt=true;
  await assert.rejects(repo.branchFrom('c0',target,'fork','branch',repo.contentRevision,async()=>{copied++;}),/会话正文不完整/);
  assert.equal(copied,0);
  assert.equal(repo.selectedId,'c0');
  assert.equal(repo.get('fork'),undefined);
  sql.corrupt=false;
  await repo.branchFrom('c0',target,'fork','branch',repo.contentRevision,async()=>{copied++;});
  assert.equal(copied,1);
  const reopened=fixture(sql).repo;
  await reopened.load();
  const fork=await reopened.readHistory('fork');
  assert.equal(fork?.turns.length,248);
  assert.equal(fork?.turns[1].request,source.turns[1].request);
  assert.equal(fork?.turns[7].reply,source.turns[7].reply);
  assert.equal(fork?.turns[19].reasoning,source.turns[19].reasoning);
  assert.equal(fork?.turns[247].reply,source.turns[247].reply);
});
