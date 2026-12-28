import assert from 'node:assert/strict';
import test from 'node:test';
import {setImmediate as flush} from 'node:timers/promises';
import {DeskPeer} from './deskPeer';
import {linkedDesktopPreview} from '../../../entry/src/main/ets/core/pang/desktop/linkedPreview';

test('desktop creation follows the returned session, sends and restores queue state without a new prompt',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  const client=await peer.open(['queue-by-request']);
  peer.reply=r=>r.op==='sessions.create'?{sessionId:'new'}:
    r.op==='sessions.list'?{sessions:[{id:'desk',title:'test'},{id:'new',title:'created'}]}:
    r.op==='sessions.prompt'?{accepted:true}:undefined;
  const id=await client.create('web');
  assert.equal(id,'new');
  assert.equal(peer.all('sessions.create')[0].workspaceId,'web');
  peer.snapshot={sessionId:id,cursor:0,items:[],running:false};
  client.select(id);await flush();
  assert.equal(client.snapshot().loaded,true);
  assert.equal(await client.send('first'),true);
  const item={seq:1,k:'user',text:'first',id:'one'};
  peer.push({t:'snapshot',sessionId:id,cursor:1,items:[item],running:true});
  assert.equal(await client.send('second'),true);
  const prompts=peer.all('sessions.prompt');
  assert.deepEqual(prompts.map(r=>[r.sessionId,r.text,r.mode]),[['new','first','queue'],['new','second','queue']]);
  const row={id:'pending',text:'second',rpcId:prompts[1].requestId};
  peer.push({t:'projection',sessionId:id,queue:[row]});
  assert.deepEqual(client.snapshot().queue.map(q=>q.text),['second']);
  client.select('');
  assert.equal(client.snapshot().queue.length,0);
  peer.snapshot={sessionId:id,cursor:1,items:[item],running:true,queue:[row]};
  client.select(id);await flush();
  assert.deepEqual(client.snapshot().items.map(m=>m.text),['first']);
  assert.deepEqual(client.snapshot().queue.map(q=>q.id),['pending']);
  assert.equal(peer.all('sessions.prompt').length,2);
});

test('desktop preview uses isolated queues and preserves edits, removals and steering on re-entry',async()=>{
  const controller=linkedDesktopPreview();
  await controller.initialize();
  assert.ok(controller.openLinePage('DesktopSessions'));
  const client=controller.ports.desktop!;
  const id=await client.create();
  assert.ok(id);
  assert.ok(controller.openLinePage('DesktopChat',id));
  client.select(id);
  assert.ok(await client.send('first'));
  assert.ok(await client.send('second'));
  const key=client.snapshot().queue[0].id;
  assert.ok(await client.queueAction(key,false));
  assert.equal(await client.queueAction(key,false),false);
  assert.ok(await client.send('edited'));
  assert.ok(await client.queueAction(client.snapshot().queue[0].id,true));
  client.select('s2');
  assert.deepEqual(client.snapshot().queue,[]);
  client.select(id);
  assert.deepEqual(client.snapshot().items.map(m=>m.text),['first']);
  assert.deepEqual(client.snapshot().queue.map(row=>[row.text,row.steering]),[['edited',true]]);
});
