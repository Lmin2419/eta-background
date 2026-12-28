// DesktopBridge.kt and DesktopSessionState.kt @ bc97071
import assert from 'node:assert/strict';
import test from 'node:test';
import {DeskPeer} from './deskPeer';
import {desktopQueue,DESK_HANDOFF_MS} from '../../../entry/src/main/ets/core/pang/desktop/desktopQueue';
const queue=[{id:'q',text:'queued'},{id:'s',text:'next step',placement:'steering'}];

test('inbox pushes, missing fields, snapshot and user commit keep just one steering bubble',()=>{
  const initial=desktopQueue([],{t:'snapshot',queue},true,1);
  assert.deepEqual(initial.map(row=>row.steering),[false,true]);
  assert.deepEqual(desktopQueue(initial,{t:'projection',title:'new'},true,2),initial);
  const handoff=desktopQueue(initial,{t:'projection',queue:[]},true,3);
  assert.deepEqual(handoff.map(row=>row.id),['s']);
  assert.deepEqual(desktopQueue(handoff,{t:'item',item:{k:'user',id:'s'}},true,4),[]);
  assert.deepEqual(desktopQueue(handoff,{t:'snapshot',queue:[]},true,4),[]);
  assert.deepEqual(desktopQueue(handoff,{},false,4),[]);
  assert.deepEqual(desktopQueue(handoff,{},true,3+DESK_HANDOFF_MS),[]);
  assert.deepEqual(desktopQueue(handoff,{t:'projection',queue},true,4),initial);
});
test('failed queue actions keep the draft, stale or other session ids never change the inbox',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.snapshot.queue=queue;
  const client=await peer.open(['queue-by-request']);
  peer.reply=r=>r.op==='sessions.queue'?null:undefined;
  assert.equal(await client.queueAction('q',false),false);
  assert.equal(client.snapshot().queue[0].text,'queued');
  assert.equal(await client.queueAction('s',true),false);
  peer.push({t:'projection',sessionId:'other',queue:[]});
  assert.equal(client.snapshot().queue.length,2);
  client.select('');
  assert.equal(client.snapshot().queue.length,0);
  assert.equal(await client.queueAction('q',false),false);
  assert.equal(peer.all('sessions.queue').length,1);
});
test('request id echoes settle exactly once on commit, server rejection and reconnect',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.snapshot.running=true;
  const client=await peer.open(['queue-by-request']);
  peer.reply=r=>r.op==='sessions.prompt'?{accepted:false}:undefined;
  assert.equal(await client.send('refused'),false);
  assert.equal(client.snapshot().queue.length,0);
  peer.reply=r=>r.op==='sessions.prompt'?{accepted:true}:undefined;
  assert.equal(await client.send('accepted'),true);
  const rpcId=peer.all('sessions.prompt')[1].requestId;
  assert.equal(client.snapshot().queue[0].rpcId,rpcId);
  peer.push({t:'projection',sessionId:'desk',queue:[{id:'server',text:'accepted',rpcId}]});
  assert.deepEqual(client.snapshot().queue.map(row=>row.id),['server']);
  peer.push({t:'item',sessionId:'desk',item:{k:'user',id:'server',seq:4,rpcId,text:'accepted'}});
  assert.equal(client.snapshot().queue.length,0);
  peer.push({t:'snapshot',sessionId:'desk',resumed:true,cursor:4,queue:[]});
  assert.deepEqual(client.snapshot().items.map(row=>row.text),['example','accepted']);
});
