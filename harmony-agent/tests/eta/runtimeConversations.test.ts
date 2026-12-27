// Runtime regressions for ConversationDao.kt / AgentConversationStore.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { SqliteConversationConnection } from './support/sqliteConversationConnection';
import { RuntimeConversations } from '../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { SqlValue, SqlRow } from '../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { ConversationRepository, ConversationStorage, ConversationDocument, Conversation, ChatTurn,
  conversationContext } from '../../entry/src/main/ets/core/conversations';
import { messagePage } from '../../entry/src/main/ets/core/eta/conversationDrawer';
import { AgentConversationStore } from '../../entry/src/main/ets/core/eta/storage/agentConversationStore';
import { DraftRepository } from '../../entry/src/main/ets/core/drafts';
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
