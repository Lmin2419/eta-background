// FinishedUnseen.kt and HomeBackgroundTasks.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { setImmediate as flush } from 'node:timers/promises';
import { DeskPeer } from '../desktop/deskPeer';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { homeWorkbenchRows } from '../../../entry/src/main/ets/core/pang/chat/homeEmptyState';

test('only a completed background reply remains unseen after the banner, until the user returns to that conversation',async()=>{
  const c=previewController();await c.initialize();
  const first=c.snapshot().chat.id;
  c.draft('shown');await c.send();await c.runtime.idle();
  await c.newConversation();
  const second=c.snapshot().chat.id;
  c.draft('other');await c.send();await c.newConversation();await c.runtime.idle();await c.flush();
  const rows=homeWorkbenchRows(c.snapshot()).recent;
  assert.equal(rows.find(row=>row.id===first)?.unseen,undefined);
  assert.equal(rows.find(row=>row.id===second)?.unseen,'Done');
  assert.equal(c.historyNotice(false,false),'Done');
  c.drawer(true);
  assert.equal(c.historyNotice(false,false),'Done');
  c.searchConversations('not-a-match');
  assert.equal(c.historyNotice(false,false),'Done');
  c.searchConversations('');
  await c.selectConversation(first);
  assert.equal(c.historyNotice(false,false),'Done');
  await c.selectConversation(second);
  assert.equal(c.historyNotice(false,false),undefined);
  await c.newConversation();
  assert.ok(homeWorkbenchRows(c.snapshot()).recent.every(row=>!row.unseen));
});
test('a failed background reply outranks unread results, but a pending desktop question takes precedence',async()=>{
  const c=previewController();await c.initialize();
  let resume!:()=>void;
  const released=new Promise<void>(resolve=>{resume=resolve;});
  const transport=c.ports.transport;
  c.ports.transport=()=>{
    const source=transport();
    return {cancel:()=>source.cancel(),async post(...args:Parameters<typeof source.post>){
      await released;return source.post(...args);
    },async stream(...args:Parameters<NonNullable<typeof source.stream>>){
      await released;return source.stream!(...args);
    }};
  };
  const id=c.snapshot().chat.id;
  c.draft('quota-prefix-51');await c.send();await c.newConversation();resume();await c.runtime.idle();await c.flush();
  assert.equal(homeWorkbenchRows(c.snapshot()).recent.find(r=>r.id===id)?.unseen,'Failed');
  assert.equal(c.historyNotice(true,true),'Attention');
  assert.equal(c.historyNotice(true,false),'Failed');
  assert.equal(c.historyNotice(false,false),'Failed');
  await c.selectConversation(id);
  assert.equal(c.historyNotice(true,false),'Done');
  assert.equal(c.historyNotice(false,false),undefined);
  c.draft('stop-48');await c.send();c.stop();await c.newConversation();await c.runtime.idle();
  assert.equal(c.historyNotice(false,false),undefined);
});
test('listening to the history dot cannot restore desktop credentials, connect, or acknowledge a session',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const changes:boolean[][]=[];
  const stop=peer.client.observeHistoryStatus((unread,pending)=>changes.push([unread,pending]));
  await flush();assert.deepEqual(peer.requests,[]);assert.deepEqual(changes,[[false,false]]);
  await peer.open();peer.client.foreground(false);await flush();
  const count=peer.requests.length;
  peer.push({t:'reading',items:[{sessionId:'desk',unread:true,completedTurn:7}]});await flush();
  assert.deepEqual(changes.at(-1),[true,false]);
  assert.equal(peer.requests.length,count);
  peer.push({t:'reading',items:[{sessionId:'desk',unread:false,completedTurn:7}]});await flush();
  assert.deepEqual(changes.at(-1),[false,false]);
  stop();const n=changes.length;
  peer.push({t:'reading',items:[{sessionId:'desk',unread:true,completedTurn:8}]});await flush();
  assert.equal(changes.length,n);
});
test('unread markers have process lifetime, forget deleted turns and do not retain response text',async()=>{
  const {FinishedUnseen}=await import('../../../entry/src/main/ets/core/pang/chat/finishedUnseen');
  const marks=new FinishedUnseen();
  const local={target:'chat',id:'turn',failed:true,desktop:false,title:'private reply'};
  assert.equal(marks.record(local,'chat'),false);
  assert.equal(marks.record({...local,desktop:true},'other'),false);
  assert.equal(marks.record(local,'other'),true);
  assert.equal(marks.level('chat'),'Failed');
  assert.equal(marks.summary('chat',false,false),undefined);
  assert.equal(marks.summary('other',false,false),'Failed');
  assert.equal(new FinishedUnseen().summary('other',false,false),undefined);
  const lookups:string[]=[];
  const present=(id:string,turn:string):boolean=>{lookups.push(id+'-'+turn);return true;};
  marks.reconcile(11,present);marks.reconcile(11,present);
  assert.deepEqual(lookups,['chat-turn']);
  marks.reconcile(12,()=>false);
  assert.equal(marks.summary('other',false,false),undefined);
  assert.equal(marks.level('chat'),undefined);
});

test('a successful full restore clears process-only dots even when both ids match, a failed restore leaves them intact',async()=>{
  const {prepareAndroidBackup}=await import('../../../entry/src/main/ets/core/pang/data/androidBackup');
  const c=previewController();await c.initialize();
  const id=c.snapshot().chat.id;
  c.draft('restore-unseen');await c.send();await c.newConversation();await c.runtime.idle();await c.flush();
  const chats=c.ports.chats,turn=chats.get(id)!.turns[0].id;
  assert.equal(c.historyNotice(false,false),'Done');
  const port=c.ports.backup!;
  assert.equal(await port.save(chats.snapshot(),c.ports.profiles.document,'',c.ports.subagents!.snapshot()),true);
  const selected=await port.choose();assert.ok(selected);
  const raw=await port.open!(selected,'');
  assert.doesNotMatch(raw,/finishedUnseen|history-unseen|unseenLevel/i);
  const plan=prepareAndroidBackup(raw,c.ports.uuid);
  const restored=plan.chats.conversations.find(row=>row.id===id)!;
  // A second backup of the same conversation can have the exact original turn id.
  restored.turns[0].id=turn;
  restored.turns[0].reply='restored text';
  c.navigate('settings');c.openSettingsCategory('About');assert.equal(c.openLinePage('DataBackup'),true);
  c.ports.backup={...port,apply:async()=>{throw Error('BACKUP_CHANGED');}};
  await assert.rejects(c.applyAndroidBackup(plan),/BACKUP_CHANGED/);
  assert.equal(c.historyNotice(false,false),'Done');
  assert.notEqual(chats.get(id)!.turns[0].reply,'restored text');
  c.ports.backup=port;await c.applyAndroidBackup(plan);
  assert.ok(chats.hasRun(id,turn));assert.equal(chats.get(id)!.turns[0].reply,'restored text');
  assert.equal(c.snapshot().paneGroups.flatMap(g=>g.items).find(row=>row.id===id)?.unseen,undefined);
  assert.equal(c.historyNotice(false,false),undefined);
  assert.equal(c.historyNotice(true,false),'Done');assert.equal(c.historyNotice(true,true),'Attention');
});
test('history status follows remote needs, read baselines and unpairing without acknowledging the other computer',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());const changes:boolean[][]=[];
  const stop=peer.client.observeHistoryStatus((unread,pending)=>changes.push([unread,pending]));
  t.after(stop);
  await peer.open();peer.client.foreground(false);await flush();
  const count=peer.requests.length;
  peer.push({t:'reading',baseline:true,items:[{sessionId:'other',unread:true,completedTurn:12}]});await flush();
  assert.deepEqual(changes.at(-1),[true,false]);
  peer.push({t:'approval',approval:{id:'review',sessionId:'other',toolName:'test'}});await flush();
  assert.deepEqual(changes.at(-1),[true,true]);
  peer.push({t:'approval-done',approvalId:'review'});await flush();
  assert.deepEqual(changes.at(-1),[true,false]);
  peer.push({t:'reading',baseline:true,items:[]});await flush();
  assert.deepEqual(changes.at(-1),[false,false]);
  peer.push({t:'reading',items:[{sessionId:'other',unread:true,completedTurn:13}]});await flush();
  assert.deepEqual(changes.at(-1),[true,false]);assert.equal(peer.requests.length,count);
  assert.equal(await peer.client.pair(''),true);
  assert.deepEqual(changes.at(-1),[false,false]);
});
test('rebuilding the app over the persisted conversations keeps the completed turn but does not reissue its dot',async()=>{
  const {FoundationController}=await import('../../../entry/src/main/ets/core/foundation/controller');
  const c=previewController();await c.initialize();
  const id=c.snapshot().chat.id;
  c.draft('reopen-unseen');await c.send();await c.newConversation();await c.runtime.idle();await c.flush();
  const turn=c.ports.chats.get(id)!.turns[0];
  assert.equal(c.historyNotice(false,false),'Done');
  const reopened=new FoundationController(c.ports);await reopened.initialize();
  assert.notEqual(reopened.snapshot().chat.id,id);
  assert.equal(reopened.ports.chats.get(id)!.turns[0].id,turn.id);
  assert.equal(reopened.ports.chats.get(id)!.turns[0].reply,turn.reply);
  assert.equal(reopened.historyNotice(false,false),undefined);
  assert.equal(reopened.snapshot().paneGroups.flatMap(g=>g.items).find(row=>row.id===id)?.unseen,undefined);
});
