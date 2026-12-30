// Ported from AgentAppState.kt / ConversationPanePanel.kt. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {SqliteConversationConnection} from '../../eta/support/sqliteConversationConnection';
import {RuntimeConversations} from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import {ConversationRepository,Conversation,ConversationDocument,parseConversationDocument} from '../../../entry/src/main/ets/core/conversations';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';

import { PaneDeleteFeedback } from '../../../entry/src/main/ets/core/pang/chat/conversationManagement';
test('the undo target cannot appear behind a closing delete dialog',()=>{
  for(const first of ['saved','dismissed']){
    let shown=0;
    const sequence=new PaneDeleteFeedback(()=>{shown++;});
    if(first==='saved')sequence.saved();else sequence.dismissed();
    assert.equal(shown,0);
    if(first==='saved')sequence.dismissed();else sequence.saved();
    assert.equal(shown,1);
    sequence.dismissed();sequence.saved();
    assert.equal(shown,1);
  }
});
test('cancel and a failed delete never expose an undo action',()=>{
  let shown=0;
  const sequence=new PaneDeleteFeedback(()=>{shown++;});
  sequence.dismissed();sequence.dismissed();
  assert.equal(shown,0);
});

function item(id:string):Conversation{
  return {id,title:id,mode:'chat',profileId:'p',createdAt:20,updatedAt:20,turns:[{
    id:'turn-'+id,mode:'chat',request:'question '+id,reply:'reply '+id,modelLabel:'model',status:'completed',
    steps:[],notice:'',startedAt:30,endedAt:55}]};
}
function sample():ConversationDocument{return {version:1,selectedId:'a',conversations:[item('a'),item('b'),item('c')]};}
function fixture(sql:SqliteConversationConnection){
  sql.native.exec('CREATE TABLE IF NOT EXISTS documents(id TEXT PRIMARY KEY, payload TEXT NOT NULL); CREATE TABLE IF NOT EXISTS conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
  const db=new RuntimeConversations(sql);
  const read=async()=>JSON.stringify(sample());
  const write=async()=>{throw Error('legacy write');};
  let seq=0;
  return new ConversationRepository({read,write,readDocument:()=>db.open(read),writeChanges:(before,after)=>db.save(before,after,write)},
    ()=>'id-'+ ++seq,()=>4000);
}
test('a single indexed transaction archives available rows and undo cannot affect later archive changes',async()=>{
  const sql=new SqliteConversationConnection();
  try{
    const repo=fixture(sql);await repo.load();
    await repo.changeList(['a','b'],'pin');sql.executions=[];
    const result=await repo.changeList(['a','b','c'],'archive',id=>id==='c');
    assert.equal(result.skipped,1);assert.deepEqual(result.ids,['a','b']);assert.equal(repo.selectedId,'c');
    assert.ok(!repo.get('a')?.pinned);assert.ok(!repo.get('b')?.pinned);
    assert.equal(sql.executions.some(q=>q.startsWith('DELETE FROM conversation_messages')),false);
    const reopened=fixture(sql);await reopened.load();assert.equal(reopened.get('a')!.archivedAt,result.at);
    await reopened.changeList(['b'],'unarchive');
    await reopened.changeList(['b'],'archive');
    const undo=await reopened.changeList(result.ids,'unarchive',undefined,undefined,result.at);
    assert.deepEqual(undo.ids,['a']);assert.equal(reopened.get('b')?.archived,true);
    assert.equal(reopened.get('a')?.archived,undefined);
    sql.failCommit=true;
    await assert.rejects(reopened.trash(['a','b']));assert.equal(reopened.list().length,3);
    sql.failCommit=false;
    const again=fixture(sql);await again.load();assert.equal(again.list().length,3);
  }finally{sql.close();}
});
test('trash is excluded from active history, restored with messages and never purged by stale confirmation',async()=>{
  const sql=new SqliteConversationConnection();
  try{
    const repo=fixture(sql);await repo.load();
    await repo.trash(['a','b','c']);
    assert.deepEqual(repo.list(),[]);assert.equal(repo.selectedId,'');
    assert.deepEqual(repo.snapshot().conversations,[]);assert.equal(repo.snapshot().recentlyDeleted,undefined);
    const restored=fixture(sql);await restored.load();assert.equal(restored.recentlyDeleted().length,3);
    const old=restored.recentlyDeleted();const row=old.find(r=>r.id==='a')!;
    await restored.modifyTrash([row],true);
    assert.equal(restored.get('a')?.turns[0].reply,'reply a');
    assert.equal(restored.selectedId,'a');
    await restored.trash(['a']);
    await restored.modifyTrash(old,false);
    assert.deepEqual(restored.recentlyDeleted().map(r=>r.id),['a']);
    const next=fixture(sql);await next.load();assert.deepEqual(next.recentlyDeleted().map(r=>r.id),['a']);
    await next.modifyTrash(next.recentlyDeleted(),false);
    const empty=fixture(sql);await empty.load();assert.deepEqual(empty.recentlyDeleted(),[]);
  }finally{sql.close();}
});
test('selection is scoped to visible rows, back cancels, and failed storage cannot discard live drafts',async()=>{
  const c=previewController();await c.initialize();
  c.draft('one49');await c.send();await c.runtime.idle();const first=c.snapshot().chat.id;
  await c.newConversation();c.draft('two49');await c.send();await c.runtime.idle();const second=c.snapshot().chat.id;
  c.drawer(true);c.selectPaneRows([first,second,first,'missing'],false);
  assert.deepEqual(c.snapshot().paneSelected,[first,second]);assert.equal(c.back(),true);assert.deepEqual(c.snapshot().paneSelected,[]);
  c.selectPaneRows([first,second],false);
  assert.equal(await c.deletePaneRows([first]),false);
  assert.equal(await c.deletePaneRows([first,second]),true);
  assert.deepEqual(c.snapshot().conversations,[]);assert.equal(c.trashRows().length,2);
  await c.restoreTrash(c.trashRows());assert.equal(c.snapshot().conversations.length,2);
  await c.flush();
  assert.throws(()=>parseConversationDocument(JSON.stringify({...sample(),recentlyDeleted:[item('bad')]})));
});

import { historySections,historyPage } from '../../../entry/src/main/ets/core/pang/chat/conversationPane';
import {PaneDateContext,ConversationDrawerGroup} from '../../../entry/src/main/ets/core/eta/conversationDrawer';

test('project folding survives reopening and does not hide a pin, filtered result, or empty header',async()=>{
  const sql=new SqliteConversationConnection();
  try{
    const repo=fixture(sql);await repo.load();
    const project=await repo.createLocalProject('Release');
    await repo.changeList(['a','b'],'move',undefined,project);
    await repo.changeList(['a'],'pin');await repo.toggleProjectCollapsed(project);
    const opened=fixture(sql);await opened.load();
    assert.equal(opened.projectFor(project)?.collapsed,true);
    const now=Date.UTC(2026,2,4),day=86400000;
    const context:PaneDateContext={now,locale:'en',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'yesterday',recentLabel:'recent',
      formatter:{calendarDate(ms){const date=new Date(ms);return {year:date.getUTCFullYear(),month:date.getUTCMonth()+1,day:date.getUTCDate()};},
        format(){return '';},mediumDate(){return '';}}};
    const rows=opened.list().map(c=>({id:c.id,title:c.title,preview:c.preview,projectId:c.projectId,isPinned:!!c.pinned,
      isActiveRun:false,runStatus:null,timeLabel:'',updatedAtMillis:now}));
    const extra=[1,7,8].map(n=>({...rows[2],id:'day'+n,projectId:undefined,isPinned:false,updatedAtMillis:now-day*n}));
    const groups:ConversationDrawerGroup[]=[{id:'demo',section:'Today',label:'',items:rows.concat(extra)}];
    const source=historySections(groups,'',false,opened.projectChoices(),context);
    const page=historyPage(source,1);
    assert.deepEqual(page.sections.map(section=>section.age||section.project?.name||section.header?.section),
      ['Pinned','Release','today','yesterday','lastWeek','earlier']);
    assert.equal(page.sections[1].count,1);
    assert.deepEqual(page.sections.flatMap(s=>s.items).map(row=>row.id),['a','c','day1','day7','day8']);
    assert.equal(historySections(groups,'query',false,opened.projectChoices(),context).sections[0].items.length,6);
    await opened.toggleProjectCollapsed(project);assert.equal(opened.projectFor(project)?.collapsed,undefined);
    assert.deepEqual(historySections(groups,'',false,opened.projectChoices(),context).sections[1].items.map(c=>c.id),['b']);
  }finally{sql.close();}
});

import {groupNameError} from '../../../entry/src/main/ets/core/eta/presentation/localProjects';
test('group picker accepts twenty Unicode code points, rejects stale moves and keeps commits atomic',async()=>{
  const sql=new SqliteConversationConnection();
  try{
    const repo=fixture(sql);await repo.load();
    const existing=await repo.createLocalProject('Home','guide','file://docs/Projects/Garden');
    await repo.toggleProjectCollapsed(existing);
    assert.equal(groupNameError(repo.projectChoices(),' '),'empty');
    assert.equal(groupNameError(repo.projectChoices(),' HOME '),'duplicate');
    assert.equal(groupNameError(repo.projectChoices(),' HOME ',existing),'');
    assert.equal(groupNameError([],'🪴'.repeat(20)),'');
    assert.equal(groupNameError([],'🪴'.repeat(21)),'long');
    await assert.rejects(repo.savePaneGroup('home',null,['b'],()=>false));
    await assert.rejects(repo.savePaneGroup('Team',null,['a','missing'],()=>false));
    await assert.rejects(repo.savePaneGroup('Team',null,['a','b'],id=>id==='b'));
    sql.failCommit=true;
    await assert.rejects(repo.savePaneGroup('Team',null,['a','b'],()=>false));
    sql.failCommit=false;
    assert.equal(repo.get('a')?.projectId,undefined);assert.equal(repo.projectChoices().length,1);
    await repo.savePaneGroup(' Team ',null,['a','b','b'],()=>false);
    await repo.savePaneGroup('Office',existing,[],()=>false);
    const resumed=fixture(sql);await resumed.load();
    assert.equal(resumed.projectFor(existing)?.name,'Office');
    assert.equal(resumed.projectFor(existing)?.directory,'file://docs/Projects/Garden');
    assert.equal(resumed.projectFor(existing)?.instructions,'guide');assert.equal(resumed.projectFor(existing)?.collapsed,true);
    const team=resumed.projectChoices()[1];assert.equal(team.name,'Team');
    assert.equal(resumed.get('a')?.projectId,team.id);assert.equal(resumed.get('b')?.projectId,team.id);
    assert.equal(resumed.get('c')?.projectId,undefined);
    assert.equal(resumed.groupDeletionTarget(team.id)?.count,2);
  }finally{sql.close();}
});
test('history group menu opens only the chosen project, keeps membership on cancellation, and starts a local draft',async()=>{
  const c=previewController();await c.initialize();
  const chats=c.ports.chats;
  const first=await chats.createLocalProject('First');
  const second=await chats.createLocalProject('Second');
  const target=chats.groupDeletionTarget(first)!;
  assert.equal(await c.removePaneGroup(target),false);
  c.drawer(true);assert.equal(c.openHistory(),true);
  assert.equal(await c.reorderPaneGroup(chats.groupOrderTarget(second)!,-1),true);
  assert.deepEqual(chats.projectChoices().map(p=>p.id),[second,first]);
  c.editPaneGroup(second);assert.equal(c.snapshot().screen,'projects');assert.equal(c.takeProjectEditor(),second);
  assert.equal(c.takeProjectEditor(),'');c.navigate('chat');c.drawer(true);assert.equal(c.openHistory(),true);
  assert.equal(await c.removePaneGroup(target),true);assert.equal(chats.projectFor(first),undefined);
  assert.equal(await c.startPaneGroupChat(second),true);
  assert.equal(c.snapshot().screen,'chat');assert.equal(c.snapshot().localPanel,null);
  assert.equal(chats.get(chats.selectedId)?.projectId,second);
  assert.equal(chats.get(chats.selectedId)?.turns.length,0);
});

test('批量删除前无法读取分身时保留两条对话、选择、草稿，读回后可重试',async()=>{
  const c=previewController();await c.initialize();
  c.draft('first50');await c.send();await c.runtime.idle();
  const first=c.snapshot().chat.id;
  await c.newConversation();c.draft('second50');await c.send();await c.runtime.idle();
  const second=c.snapshot().chat.id;
  c.draft('draft50');await c.flush();
  c.drawer(true);c.selectPaneRows([first,second],false);
  const subagents=c.ports.subagents!;
  const check=subagents.ensureReadable.bind(subagents);
  let denied=true;
  subagents.ensureReadable=async()=>{if(denied)throw Error('SUBAGENTS_UNAVAILABLE');await check();};
  assert.equal(await c.deletePaneRows([first,second]),false);
  assert.equal(c.snapshot().error,'SUBAGENTS_UNAVAILABLE');
  assert.deepEqual(c.snapshot().paneSelected,[first,second]);
  assert.equal(c.trashRows().length,0);
  assert.equal(c.ports.chats.get(first)?.title,'first50');
  assert.equal(c.ports.chats.get(second)?.title,'second50');
  assert.equal(c.ports.drafts.message(second).text,'draft50');
  denied=false;
  assert.equal(await c.deletePaneRows([first,second]),true);
  assert.equal(c.trashRows().length,2);
});

test('group order and removal from a group persist separately, including a rejected commit and stale ordering',async()=>{
  const sql=new SqliteConversationConnection();
  try{
    const opened=async()=>{const chats=fixture(sql);await chats.load();return chats;};
    const chats=await opened();
    await chats.savePaneGroup('red51',null,['a'],()=>false);
    await chats.savePaneGroup('blue51',null,['b'],()=>false);
    const [red,blue]=chats.projectChoices(),prior=chats.groupOrderTarget(blue.id)!;
    await assert.rejects(chats.reorderLocalProject(prior,1),/无法移动/);
    sql.failCommit=true;
    await assert.rejects(chats.reorderLocalProject(prior,-1));
    sql.failCommit=false;
    assert.deepEqual((await opened()).projectChoices().map(g=>g.id),[red.id,blue.id]);
    await chats.reorderLocalProject(prior,-1);
    const sorted=await opened();
    assert.deepEqual(sorted.projectChoices().map(g=>g.id),[blue.id,red.id]);
    await assert.rejects(sorted.reorderLocalProject(prior,-1),/顺序已变化/);
    sql.failCommit=true;
    await assert.rejects(sorted.changeList(['b'],'move',undefined,null));
    sql.failCommit=false;
    const recovered=await opened();
    assert.equal(recovered.get('b')?.projectId,blue.id);
    assert.deepEqual((await recovered.changeList(['b'],'move',undefined,null)).ids,['b']);
    const free=await opened();
    assert.equal(free.get('b')?.projectId,undefined);
    assert.equal(free.get('b')?.turns[0].reply,'reply b');
    assert.equal(free.get('a')?.projectId,red.id);
    assert.equal(free.groupDeletionTarget(blue.id)?.count,0);
    await free.reorderLocalProject(free.groupOrderTarget(blue.id)!,1);
    const final=await opened();
    assert.deepEqual(final.projectChoices().map(g=>g.id),[red.id,blue.id]);
    assert.equal(final.get('b')?.projectId,undefined);
  }finally{sql.close();}
});

test('an attachment effort stays with its model in SQLite, even across a failed change and a later reset',async()=>{
  const sql=new SqliteConversationConnection();
  try{
    const open=async()=>{const chats=fixture(sql);await chats.load();return chats;};
    const chats=await open();
    await chats.setReasoningOverride('a','p','m','medium');
    const saved=await open();
    assert.equal(saved.get('a')?.preferredModel,'m');
    assert.equal(saved.get('a')?.reasoningOverride,'medium');
    sql.failCommit=true;
    await assert.rejects(saved.setReasoningOverride('a','p','m','high'));
    sql.failCommit=false;
    const recovered=await open();
    assert.equal(recovered.get('a')?.reasoningOverride,'medium');
    assert.equal(recovered.get('b')?.reasoningOverride,undefined);
    await assert.rejects(recovered.setReasoningOverride('a','p','stale','high'),/模型已变化/);
    await recovered.setReasoningOverride('a','p','m',null);
    assert.equal((await open()).get('a')?.reasoningOverride,undefined);
  }finally{sql.close();}
});
