// Android reference: DesktopBridge.kt, DesktopReconnect37Test.kt @ bc97071
import assert from 'node:assert/strict';
import test from 'node:test';
import {setImmediate as flush,setTimeout as wait} from 'node:timers/promises';
import {DeskPeer} from './deskPeer';
import {desktopPair} from '../../../entry/src/main/ets/core/pang/desktop/desktopSocket';

test('pair parser does not truncate the token before the platform has stored it',()=>{
  const token='a'.repeat(1500);
  assert.equal(desktopPair('pxp://peer.example?pin='+'A'.repeat(43)+'&token='+token)?.token,token);
});
test('resume follows the last cursor and preserves desktop manual unread until explicit open',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const client=await peer.open();
  assert.equal(client.snapshot().loaded,true);
  assert.equal(peer.all('reading.mark')[0].action,'read');
  client.foreground(false);await flush();
  assert.equal(peer.all('sessions.unfollow').length,1);
  assert.deepEqual(peer.all('client.heartbeat').map(r=>r.intervalMs),[15000,60000]);
  peer.push({t:'reading',items:[{sessionId:'desk',unread:true,completedTurn:7}]});
  assert.equal(client.snapshot().rows[0].unread,true);
  assert.equal(peer.all('reading.mark').length,1);
  peer.snapshot={resumed:true,cursor:4,items:[{k:'assistant',seq:4,blocks:[{type:'text',text:'back'}]}]};
  client.foreground(true);await flush();
  assert.equal(peer.all('sessions.follow')[1].afterSeq,3);
  assert.equal(peer.all('reading.mark')[1].action,'acknowledge');
  assert.equal(peer.all('reading.mark')[1].throughTurn,7);
  assert.deepEqual(client.snapshot().items.map(i=>i.seq),[3,4]);
  peer.hello.reading=[{sessionId:'desk',manual:true,unread:true,completedTurn:7}];
  peer.disconnect();assert.equal(client.online,false);
  await wait(1250);
  assert.equal(client.online,true);
  assert.equal(peer.all('sessions.follow')[2].afterSeq,4);
  assert.equal(client.snapshot().rows[0].unread,true);
  assert.equal(peer.all('reading.mark').length,2);
  client.select('');await client.mark('desk',false);
  assert.equal(client.snapshot().rows[0].unread,false);
  peer.reply=r=>r.op==='reading.mark'?null:undefined;
  await client.mark('desk',true);
  assert.equal(client.snapshot().rows[0].unread,false);
});
test('follow-end renews only the subscription and leaving the session cancels the retry',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const client=await peer.open();
  peer.push({t:'follow-end',sessionId:'desk'});await wait(600);
  assert.equal(peer.all('sessions.follow').length,2);
  assert.equal(peer.all('reading.mark').length,1);
  peer.push({t:'follow-end',sessionId:'desk'});client.select('');await wait(600);
  assert.equal(peer.all('sessions.follow').length,2);
});
