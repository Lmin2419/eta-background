// PANG adapter for ConversationDao.kt and AgentConversationStore.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync,rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import type { ChatTurn, ConversationDocument } from '../../entry/src/main/ets/core/conversations';
import { RuntimeConversations } from '../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import type { SqlRow, SqlValue } from '../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { SqliteConversationConnection } from './support/sqliteConversationConnection';

class ColdConnection extends SqliteConversationConnection {
  bodyReads=0;
  bounds:number[]=[];
  queryCommitted(sql:string,args:SqlValue[]):SqlRow[]{
    this.bodyReads++;
    return this.native.prepare(sql).all(...args).map(row=>({...row})) as SqlRow[];
  }
  async query(sql:string,args:SqlValue[]=[]):Promise<SqlRow[]>{
    if(sql.startsWith('SELECT id,sortIndex FROM conversation_messages'))this.bounds.push(args.length-1);
    return super.query(sql,args);
  }
}
const turn=(i:number):ChatTurn=>({id:'t'+i,request:'问 '+i,reply:'答 '+i,modelLabel:'demo',mode:'chat',
  status:'completed',startedAt:i,endedAt:i+1,steps:[],notice:''});
const fallback=async():Promise<never>=>{throw Error('unexpected legacy access');};
async function seed(path:string):Promise<void>{
  const sql=new SqliteConversationConnection(path);
  try{
    sql.native.exec('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
    const turns=Array.from({length:321},(_,i)=>turn(i));
    turns[10].reply='deleted answer'.repeat(5000);
    turns[201].reply='正文'.repeat(50000);
    turns[201].reasoning='保留'.repeat(17000);
    turns[201].steps=[{id:'step',tool:'time_now',status:'completed',startedAt:1,endedAt:2,detail:'资料'.repeat(9500)}];
    turns[201].attachments=['attached.txt'];
    const doc:ConversationDocument={version:1,selectedId:'active',conversations:[{
      id:'active',title:'保留',createdAt:1,updatedAt:2,mode:'chat',profileId:'',turns
    },{id:'other',title:'其他',createdAt:1,updatedAt:2,mode:'chat',profileId:'',turns:[turn(0)]}]};
    await new RuntimeConversations(sql).open(async()=>JSON.stringify(doc));
  }finally{sql.close();}
}
async function checkOrder(sql:ColdConnection){
  const rows=await sql.query("SELECT sortIndex FROM conversation_messages WHERE conversationId='active' ORDER BY sortIndex");
  assert.deepEqual(rows.map(r=>r.sortIndex),Array.from({length:rows.length},(_,i)=>i));
}
async function reopen(path:string):Promise<ConversationDocument>{
  const sql=new SqliteConversationConnection(path);
  try{return await new RuntimeConversations(sql).open(fallback);}
  finally{sql.close();}
}

test('deleting earlier messages, editing a middle reply and inserting a turn preserve untouched lazy pages and chunks through rollback and reopen',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-edit-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  await seed(path);
  const original=await reopen(path);
  const sql=new ColdConnection(path);
  try{
    const db=new RuntimeConversations(sql),before=await db.open(fallback);
    assert.equal(sql.bodyReads,0);
    const [first,other]=before.conversations;
    const turns=first.turns.slice(1);
    turns[9]={...turns[9],reply:''};
    turns.splice(33,1,turn(350),turn(351));
    turns.splice(240,2);
    const after={...before,conversations:[{...first,turns},other]};
    const read=sql.bodyReads;
    sql.failCommit=true;
    await assert.rejects(db.save(before,after,fallback),/Injected commit failure/);
    sql.failCommit=false;
    await checkOrder(sql);
    assert.deepEqual(await reopen(path),original);
    sql.executions.length=0;
    await db.save(before,after,fallback);
    assert.equal(sql.bodyReads,read);
    assert.equal(sql.executions.filter(s=>s.startsWith('INSERT INTO conversation_messages')).length,5);
    await checkOrder(sql);
    assert.equal((await sql.query("SELECT COUNT(*) AS n FROM agent_text_chunks WHERE ownerId=?",
      [JSON.stringify(['active','t10','assistant'])]))[0].n,0);
    const loaded=await reopen(path);
    const expected=original.conversations[0].turns.slice(1);
    expected[9]={...expected[9],reply:''};
    expected.splice(33,1,turn(350),turn(351));
    expected.splice(240,2);
    assert.deepEqual(loaded.conversations[0].turns,expected);
    assert.deepEqual(loaded.conversations[1],original.conversations[1]);
    assert.equal(loaded.selectedId,'active');
    assert.equal(turns.find(row=>row.id==='t201')!.reply,'正文'.repeat(50000));
  }finally{sql.close();}
});

test('alternating removal across 321 turns locates anchors in pages and retains only the original odd-index turns without any body fetch',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-ranges-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  await seed(path);
  const sql=new ColdConnection(path);
  try{
    const db=new RuntimeConversations(sql),before=await db.open(fallback);
    const [first,other]=before.conversations;
    const next=first.turns.filter((_,i)=>i%2===1);
    const after={...before,conversations:[{...first,turns:next},other]};
    sql.executions.length=0;
    await db.save(before,after,fallback);
    assert.equal(sql.bodyReads,0);
    assert.deepEqual(sql.bounds,[128,128,64]);
    assert.equal(sql.executions.filter(s=>s.startsWith('INSERT INTO conversation_messages')).length,0);
    await checkOrder(sql);
    const loaded=await reopen(path);
    assert.deepEqual(loaded.conversations[0].turns.map(t=>t.id),next.map(t=>t.id));
    assert.equal(loaded.conversations[0].turns[100].steps[0].detail,'资料'.repeat(9500));
    assert.equal(loaded.conversations[0].turns[100].reasoning,'保留'.repeat(17000));
    assert.equal(loaded.conversations[0].turns[100].reply,'正文'.repeat(50000));
    assert.deepEqual(loaded.conversations[0].turns[100].attachments,['attached.txt']);
    assert.equal(loaded.conversations[1].turns[0].request,'问 0');
  }finally{sql.close();}
});
