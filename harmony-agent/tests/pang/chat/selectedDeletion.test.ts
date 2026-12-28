import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync,rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { ConversationRepository,ConversationDocument,conversationContext,parseConversationValue } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { conversationMessage,contextSnapshot } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { encodeContextSnapshot,decodeContextSnapshot } from '../../../entry/src/main/ets/core/eta/context/agentContextSession';
import { encodeTranscript,decodeTranscript } from '../../../entry/src/main/ets/core/eta/storage/conversationCodec';
import { RuntimeConversations } from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import type { SqlRow,SqlValue } from '../../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { SqliteConversationConnection } from '../../eta/support/sqliteConversationConnection';
import { selectedMessageDeletion } from '../../../entry/src/main/ets/core/pang/data/selectedMessageDeletion';
import { readAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/streamingRestore';
import { streamAndroidBackup,appendBackupMessages } from '../../../entry/src/main/ets/core/pang/data/androidBackup';

class Storage {raw=''; fail=false; writes=0;async read(){return this.raw;}async write(raw:string){if(this.fail)throw Error('write failure');this.raw=raw;this.writes++;}}
const secret={get:async()=>'',put:async()=>{},remove:async()=>{}};
function example(checkpoint=false):ConversationDocument{
  const turns=[1,2,3].map(i=>({id:'t'+i,request:'q'+i,reply:'a'+i,modelLabel:'demo',mode:'chat' as const,
    status:'completed' as const,startedAt:i,endedAt:i+1,steps:[],notice:''}));
  const chat={id:'active',title:'ordinary',createdAt:1,updatedAt:2,mode:'chat' as const,profileId:'',turns};
  const doc:ConversationDocument={version:1,selectedId:'active',conversations:[chat]};
  if(checkpoint){
    const messages=turns.flatMap(t=>[conversationMessage('user',t.request),conversationMessage('assistant',t.reply)]);
    const snapshot={...contextSnapshot('t3',messages),coveredUserTurns:3,consumedUserTurns:3,consumedTranscriptMessages:6};
    doc.conversations[0].modelCheckpoint={version:1,sourceTurnIds:turns.map(t=>t.id),omittedTurns:0,
      snapshot:encodeContextSnapshot(snapshot),journalJson:encodeTranscript(messages)};
  }
  return doc;
}
async function selected(){
  const id=()=>'example';
  const disk=new Storage();disk.raw=JSON.stringify(example());
  const chats=new ConversationRepository(disk,id);
  const drafts=new DraftRepository(new Storage());
  const profiles=new ProfileRepository(new Storage(),secret,id);
  const controller=new FoundationController({chats,profiles,drafts,uuid:id,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();},
    transport:()=>({post:async()=>{throw Error('no model');},cancel:()=>{}})});
  await controller.initialize();
  controller.draft('draft');
  const current=()=>controller.snapshot().chat;
  const owner=controller.claimMessageSelectionPage();
  const ids=current().messages.map(m=>m.id);
  controller.presentMessageSelectionPage(owner,'active',0,ids);
  assert.ok(controller.startMessageSelection(current().messageSelection.pageToken,'active',ids[2]));
  const view=current().messageSelection;
  assert.ok(controller.toggleMessageSelection(view.pageToken,'active',view.session,ids[1]));
  return {controller,current,chats,disk};
}
test('preserve unselected speakers, later messages and drafts, never bind an orphan reply to a preceding question',async()=>{
  const {controller,current,chats,disk}=await selected();
  const view=current().messageSelection,revision=chats.contentRevision,writes=disk.writes;
  assert.equal(await controller.deleteSelectedMessages(view,revision),'Saved');
  assert.equal(current().messageSelection.active,false);
  assert.equal(current().input,'draft');
  assert.equal(disk.writes,writes+1);
  assert.deepEqual(current().messages.map(m=>m.id),['t1-user','t2-assistant','t3-user','t3-assistant']);
  assert.equal(chats.get('active')!.updatedAt,2);
  await controller.requestMessageMutation('t2-assistant','regenerate');
  await controller.requestMessageMutation('t2-assistant','delete');
  assert.equal(controller.snapshot().mutation,null);
  assert.equal(disk.writes,writes+1);
  const reopened=new ConversationRepository(disk,()=> 'later');
  await reopened.load();
  assert.deepEqual(conversationContext(reopened.get('active')!).messages.map(m=>[m.role,m.content]),
    [['user','q1'],['assistant','a2'],['user','q3'],['assistant','a3']]);
  await controller.flush();
});
test('stable confirmation rejects stale ids, page or store change, a failed save retains the selection for retry',async()=>{
  const {controller,current,chats,disk}=await selected();
  const view=current().messageSelection,revision=chats.contentRevision,before=disk.raw;
  assert.equal(await controller.deleteSelectedMessages({...view,selectedIds:['t3-user']},revision),'Changed');
  assert.equal(await controller.deleteSelectedMessages({...view,pageToken:view.pageToken+1},revision),'Changed');
  assert.equal(await controller.deleteSelectedMessages(view,revision-1),'Changed');
  disk.fail=true;
  assert.equal(await controller.deleteSelectedMessages(view,revision),'WriteFailed');
  assert.deepEqual(current().messageSelection.selectedIds,view.selectedIds);
  assert.equal(chats.contentRevision,revision);
  assert.equal(disk.raw,before);
  disk.fail=false;
  const saving=controller.deleteSelectedMessages(view,revision);
  assert.equal(controller.toggleMessageSelection(view.pageToken,'active',view.session,'t3-user'),false);
  assert.equal(controller.openSelectedLongImage(view.pageToken,'active',view.session),false);
  assert.equal(controller.back(),true);
  controller.cancelMessageSelection('active',view.session);
  assert.deepEqual(current().messageSelection.selectedIds,view.selectedIds);
  assert.deepEqual(await Promise.all([saving,controller.deleteSelectedMessages(view,revision)]),['Saved','Changed']);
  await controller.flush();
});
test('compaction, role chat, duplicates, stale bodies, reasoning and unmatched journal rows refuse the whole deletion',()=>{
  for(const fault of ['summary','archive','compact','duplicate','reasoning','missing','role','stale','running']){
    const c=example(true).conversations[0],cp=c.modelCheckpoint!;
    const rows=decodeTranscript(cp.journalJson!);
    if(fault==='summary')rows[5].contextSummary=true;
    if(fault==='archive')rows[5].compactionArchiveId='archive';
    if(fault==='compact')cp.omittedTurns=1;
    if(fault==='duplicate')rows[3].messageId=rows[5].messageId='t2-assistant';
    if(fault==='reasoning')rows[3].reasoningContent='thinking';
    if(fault==='missing')rows.pop();
    if(fault==='role')c.story={} as NonNullable<typeof c.story>;
    if(fault==='stale')rows[3].content='changed';
    if(fault==='running')c.turns[2].status='running';
    cp.journalJson=encodeTranscript(rows);
    const before=JSON.stringify(c);
    assert.equal(selectedMessageDeletion(c,['t1-user','t2-assistant']),null,fault);
    assert.equal(JSON.stringify(c),before);
  }
  const c=example().conversations[0];
  assert.equal(selectedMessageDeletion({...c,id:'archive-import'},['t1-user']),null);
  assert.equal(selectedMessageDeletion(c,[]),null);
  assert.equal(selectedMessageDeletion(c,['t1-assistant','t1-assistant']),null);
  assert.equal(selectedMessageDeletion(c,['t1-assistant','fake-user']),null);
  assert.equal(selectedMessageDeletion(c,['t1-assistant','t1-user'])!.turns[0],c.turns[1]);
  c.turns[0].deletedUser=true;
  assert.throws(()=>parseConversationValue({version:1,selectedId:c.id,conversations:[c]}));
});
test('SQLite rolls back both speakers and journal, reopens a partial deletion and exports only the surviving Android rows',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-delete-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  const fallback=async():Promise<never>=>{throw Error('unexpected legacy access');};
  let sql=new SqliteConversationConnection(path);
  try{
    sql.native.exec('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
    const runtime=new RuntimeConversations(sql);
    const chats=new ConversationRepository({read:fallback,write:fallback,readDocument:()=>runtime.open(async()=>JSON.stringify(example(true))),
      writeChanges:(before,after)=>runtime.save(before,after,fallback)},()=> 'example');
    await chats.load();
    const erase=()=>chats.deleteSelectedMessages('active',['t1-assistant','t2-user'],chats.contentRevision,()=>true);
    sql.failCommit=true;assert.equal(await erase(),'WriteFailed');
    sql.failCommit=false;
    const unchanged=(await new RuntimeConversations(sql).open(fallback)).conversations[0];
    assert.equal(unchanged.turns[0].reply,'a1');
    assert.equal(decodeTranscript(unchanged.modelCheckpoint!.journalJson!).length,6);
    assert.equal(await erase(),'Saved');
    sql.close();sql=new SqliteConversationConnection(path);
    const saved=await new RuntimeConversations(sql).open(fallback);
    const c=saved.conversations[0],cp=c.modelCheckpoint!;
    assert.equal(c.turns[0].deletedAssistant,true);assert.equal(c.turns[1].deletedUser,true);
    assert.equal(c.turns[0].reply,'');assert.equal(c.turns[1].request,'');
    const snapshot=decodeContextSnapshot(cp.snapshot)!;
    assert.equal(snapshot.consumedUserTurns,2);assert.equal(snapshot.coveredUserTurns,2);
    assert.equal(snapshot.consumedTranscriptMessages,4);
    const expected=['q1','a2','q3','a3'];
    assert.deepEqual(snapshot.messages.map(m=>m.content),expected);
    assert.deepEqual(decodeTranscript(cp.journalJson!).map(m=>m.content),expected);
    assert.deepEqual(conversationContext(c).messages.map(m=>m.content),expected);
    let raw='';
    await streamAndroidBackup({write:async part=>{raw+=part;}},saved,{profiles:[],selectedId:''},'',[],secret,1);
    const backup=JSON.parse(raw);
    assert.deepEqual(backup.messages.map((m:{content:string})=>m.content),expected);
    assert.deepEqual(decodeTranscript(backup.contextCheckpoints[0].journalJson).map(m=>m.content),expected);
    const bytes=new TextEncoder().encode(raw),decoder=new TextDecoder('utf-8',{fatal:true}),journal:string[]=[];
    const plan=await readAndroidBackup({
      source:{length:bytes.length,read:async(at,count)=>bytes.slice(at,at+count)},uuid:()=> 'restored',
      crypto:{derive:fallback,segment:fallback,random:fallback},decode:(chunk,stream)=>decoder.decode(chunk,{stream}),
      journal:{put:async part=>journal.push(part)-1,get:async slot=>journal[slot],close:async()=>{}},
      files:{stage:fallback,publish:async()=>{},installed:()=>{},discard:async()=>{}}
    },'');
    assert.deepEqual(plan.skipped,[]);
    const restored=plan.chats.conversations[0];
    assert.deepEqual(restored.turns.map(t=>[t.request,t.reply]),[['q1',''],['','a2'],['q3','a3']]);
    assert.equal(restored.modelCheckpoint?.omittedTurns,0);
    assert.deepEqual(decodeTranscript(restored.modelCheckpoint!.journalJson!).map(m=>m.content),expected);
    assert.deepEqual(conversationContext(restored).messages.map(m=>m.content),expected);
    const turns=appendBackupMessages(backup.messages,1);
    assert.deepEqual(turns.map(t=>[t.request,t.reply]),[['q1',''],['','a2'],['q3','a3']]);
    assert.deepEqual(conversationContext({...c,turns,modelCheckpoint:undefined}).messages.map(m=>m.content),expected);
  }finally{sql.close();}
});
test('the drawer shows a surviving 100-code-point reply without hydrating long bodies, and Markdown omits the speaker that was deleted',async t=>{
  const root=mkdtempSync(join(tmpdir(),'pang-orphan-'));t.after(()=>rmSync(root,{recursive:true,force:true}));
  const path=join(root,'assistant.db');
  const fallback=async():Promise<never>=>{throw Error('unexpected legacy access');};
  class ColdConnection extends SqliteConversationConnection {
    reads:string[]=[];
    queryCommitted(sql:string,args:SqlValue[]){
      this.reads.push(sql);
      return this.native.prepare(sql).all(...args).map(row=>({...row})) as SqlRow[];
    }
  }
  const source=example(),turn=source.conversations[0].turns[2];
  const prefix='原'.repeat(99)+'🌙';
  turn.reply=prefix+'保留'.repeat(200000);
  let sql=new ColdConnection(path);
  function repository(){
    const runtime=new RuntimeConversations(sql);
    return new ConversationRepository({read:fallback,write:fallback,readDocument:()=>runtime.open(async()=>JSON.stringify(source)),
      writeChanges:(before,after)=>runtime.save(before,after,fallback)},()=> 'example');
  }
  try{
    sql.native.exec('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
    const chats=repository();
    await chats.load();
    assert.equal(await chats.deleteSelectedMessages('active',['t1-assistant','t3-user'],chats.contentRevision,()=>true),'Saved');
    assert.equal(chats.list()[0].preview,prefix);
    sql.close();sql=new ColdConnection(path);
    const reopened=repository();await reopened.load();
    assert.deepEqual(sql.reads,[]);
    assert.equal(reopened.list()[0].preview,prefix);
    assert.equal(reopened.list()[0].preview,prefix);
    assert.equal(sql.reads.length,1);
    assert.match(sql.reads[0],/substr\(k.content,1,100\)/);
    const output=reopened.exportMarkdown('active');
    assert.equal(output.match(/## 用户/g)?.length,2);
    assert.equal(output.match(/## 助手/g)?.length,2);
    assert.doesNotMatch(output,/没有完整回复|q3|a1/);
    assert.ok(output.includes(turn.reply));
  }finally{sql.close();}
});
