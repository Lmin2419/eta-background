// Ported from HomeBackgroundTasks.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { setImmediate as flush } from 'node:timers/promises';
import { DeskPeer } from '../desktop/deskPeer';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { emptyShellState } from '../../../entry/src/main/ets/core/foundation/controller';
import { completionTitle, desktopCompletion, HomeCompletion, showCompletion } from '../../../entry/src/main/ets/core/pang/shell/homeCompletion';

test('local notice observes only new finished turns and ignores currently visible, stopped, and repeated notices',async()=>{
  const c=previewController();await c.initialize();
  const already=c.snapshot().chat.id;
  const repo=c.ports.chats;
  const {turnId}=await repo.begin(already,'old','demo','preview','chat');
  await repo.finish(already,turnId,'completed','old');
  const events:HomeCompletion[]=[];
  const release=c.runtime.observeCompletions(item=>events.push(item));
  assert.equal(events.length,0);
  await c.newConversation();c.draft('fresh');await c.send();await c.runtime.idle();
  assert.equal(events.length,1);const item=events[0];
  assert.equal(item.failed,false);assert.equal(item.target,c.snapshot().chat.id);
  assert.equal(showCompletion(item,c.snapshot(),null),false);
  await c.newConversation();
  assert.equal(showCompletion(item,c.snapshot(),null),true);
  assert.equal(showCompletion(item,c.snapshot(),item),false);
  c.draft('stop-48');await c.send();c.stop();await c.runtime.idle();
  assert.equal(events.length,1);
  release();c.draft('unobserved');await c.send();await c.runtime.idle();
  assert.equal(events.length,1);
});
test('desktop completion subscribes without dialing, sanitizes notification fields and skips cancelled or ongoing child work',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const events:HomeCompletion[]=[];
  const unsubscribe=peer.client.observeCompletions(event=>events.push(event));
  await flush();assert.deepEqual(peer.requests,[]);
  await peer.open();
  const send=(turn:number,reason:string,subagentsRunning=0)=>peer.push(
    {t:'turn',sessionId:'desk',turn,reason,subagentsRunning,text:'private response',message:'private error'});
  send(1,'completed',1);send(2,'aborted');send(3,'cancelled');send(4,'completed');send(5,'error');await flush();
  assert.deepEqual(events.map(event=>event.failed),[false,true]);assert.equal(events[0].title,'test');
  assert.doesNotMatch(JSON.stringify(events),/private/);
  unsubscribe();send(6,'completed');await flush();assert.equal(events.length,2);
  assert.equal(desktopCompletion('desk',4,'completed',0,{title:'agent',subagent:true}),undefined);
  assert.equal(showCompletion(events[0],emptyShellState(),null),false);
  assert.equal(completionTitle('  \n 01234567891234567\nignored'),'01234567891234…');
});
