import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { branchPoint,canRecheck,looksLikeGaveUp } from '../../../entry/src/main/ets/core/pang/chat/replyActions';
import { RuntimeConversations } from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { SqliteConversationConnection } from '../../eta/support/sqliteConversationConnection';
import { mkdtempSync,rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';

async function fixture(){
 let raw='',serial=0;
 const store={read:async()=>raw,write:async(value:string)=>{raw=value;}};
 const repo=new ConversationRepository(store,()=> 'id'+ ++serial);
 await repo.load();const id=await repo.create('profile','chat');
 const key=attachmentKey('01234567-1234-4321-9876-100000000000','one.png');
 await repo.begin(id,'first','model','profile','chat','a','',[key]);
 await repo.finish(id,'a','completed','first reply');
 await repo.begin(id,'second','model','profile','chat','b');
 await repo.finish(id,'b','completed','last reply');
 return {id,key,store,repo};
}
test('a branch copies through the selected final answer with independent identities and enough context for the next turn',async()=>{
 const {repo,id,key,store}=await fixture(),source=repo.get(id)!;
 let copied:string[]=[];
 await repo.branchFrom(id,'a-assistant','branch','branch',repo.contentRevision,async keys=>{copied=keys;});
 assert.deepEqual(copied,[key]);assert.equal(repo.selectedId,'branch');
 assert.deepEqual(repo.get(id),source);assert.equal(repo.get('branch')?.turns.length,1);
 assert.notEqual(repo.get('branch')?.turns[0].id,'a');
 const reopened=new ConversationRepository(store,()=> 'new');await reopened.load();
 assert.equal(reopened.selectedId,'branch');
 const {context}=await reopened.begin('branch','more','model','profile','chat','next');
 assert.deepEqual(context.messages.map(m=>m.content),['first','first reply']);
 assert.equal(reopened.get(id)!.turns.length,2);
});
test('branch failure, open tools, unknown answers, stale sources and compaction over the target preserve the original',async()=>{
 const {repo,id}=await fixture(),before=repo.get(id)!;
 await assert.rejects(repo.branchFrom(id,'a-assistant','branch','branch',repo.contentRevision,async()=>{throw Error('copy failed');}));
 await assert.rejects(repo.branchFrom(id,'a-assistant','branch','branch',repo.contentRevision-1,async()=>{}));
 assert.equal(repo.selectedId,id);assert.deepEqual(repo.get(id),before);assert.equal(repo.get('branch'),undefined);
 assert.equal(branchPoint(before,'a-user'),-1);
 assert.equal(branchPoint({...before,modelCheckpoint:{version:1,snapshot:'',omittedTurns:0,sourceTurnIds:['a','b']}},'a-assistant'),-1);
 before.turns[0].steps.push({tool:'read_file',id:'call',status:'running',startedAt:5});
 assert.equal(branchPoint(before,'b-assistant'),-1);
});
test('recheck requires the latest answer plus a tool failure or unresolved answer, and respects the final 600 and 200 characters',async()=>{
 const {repo,id}=await fixture(),chat=repo.get(id)!;
 assert.equal(looksLikeGaveUp('Failed to run'),true);assert.equal(looksLikeGaveUp('failed but now FIXED'),false);
 assert.equal(looksLikeGaveUp('failed'+'x'.repeat(600)),false);
 assert.equal(looksLikeGaveUp('failed and fixed'+'x'.repeat(200)),true);
 chat.turns[1].reply='失败';
 assert.equal(canRecheck(chat,'b-assistant'),false);
 chat.turns[1].steps.push({tool:'read_file',id:'call',status:'completed',startedAt:5});
 assert.equal(canRecheck(chat,'b-assistant'),true);
 chat.turns[1].reply+='，已解决';assert.equal(canRecheck(chat,'b-assistant'),false);
 chat.turns[1].steps[0].status='failed';assert.equal(canRecheck(chat,'b-assistant'),true);
 assert.equal(canRecheck(chat,'a-assistant'),false);
});

test('SQLite branches, edits and candidate selections reopen independently, including crash recovery during an earlier rewrite',async t=>{
 const folder=mkdtempSync(join(tmpdir(),'pang-answers-'));t.after(()=>rmSync(folder,{recursive:true,force:true}));
 const path=join(folder,'assistant.db'),{repo,id}=await fixture();
 const doc=repo.snapshot();doc.conversations[0].story={characterName:'R',characterId:'r',cardSnapshotJson:'{}',userName:'U',userDescription:''};
 const fallback=async():Promise<never>=>{throw Error('unexpected legacy access');};
 let serial=1,sql=new SqliteConversationConnection(path);
 const connect=()=>{
   const runtime=new RuntimeConversations(sql);
   return new ConversationRepository({read:fallback,write:fallback,readDocument:()=>runtime.open(async()=>JSON.stringify(doc)),
     writeChanges:(before,after)=>runtime.save(before,after,fallback)},()=> 'local'+ ++serial);
 };
 try{
   sql.native.exec('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
   let db=connect();await db.load();
   await db.editStoryText(id,'a-assistant','first reply','edited');
   await db.begin(id,'first','model','profile','chat','redo','a',[],null,true);
   await db.finish(id,'redo','completed','rewritten');
   await db.chooseStoryReply(id,'a','rewritten',1);
   sql.failCommit=true;
   await assert.rejects(db.branchFrom(id,'a-assistant','bad-branch','copy',db.contentRevision,async()=>{}));
   sql.failCommit=false;
   await db.branchFrom(id,'a-assistant','branch','copy',db.contentRevision,async()=>{});
   sql.close();sql=new SqliteConversationConnection(path);db=connect();await db.load();
   assert.equal(db.get('bad-branch'),undefined);assert.equal(db.get('branch')!.turns.length,1);
   assert.deepEqual(db.get('branch')!.turns[0].replyCandidates?.candidates,['first reply','edited','rewritten']);
   await db.chooseStoryReply('branch',db.get('branch')!.turns[0].id,'edited',0);
   await db.select(id);
   assert.equal(db.get(id)!.turns[0].reply,'edited');
   await db.begin(id,'first','model','profile','chat','redo2','a',[],null,true);
   await db.progress(id,'redo2','partial');
   sql.close();sql=new SqliteConversationConnection(path);db=connect();assert.equal(await db.load(),1);
   assert.equal(db.get('branch')!.turns[0].reply,'first reply');assert.equal(db.get(id)!.turns.length,2);
   assert.equal(db.get(id)!.turns[0].reply,'edited');assert.equal(db.get(id)!.turns[0].rewriteInterrupted,true);
   assert.equal(db.get(id)!.turns[1].reply,'last reply');
 }finally{sql.close();}
});
