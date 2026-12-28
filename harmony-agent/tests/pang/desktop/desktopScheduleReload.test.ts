import test from 'node:test';
import assert from 'node:assert/strict';
import {DeskPeer} from './deskPeer';

test('a failed schedule read is retryable, keeps the last list and does not change connection status',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  let failing=true;
  const first={id:'first',title:'sample',kind:'daily',updatedAt:'v1',prompt:'message'};
  peer.reply=request=>request.op==='schedule.list'?failing?null:{items:[first]}:undefined;
  const client=await peer.open(['schedule']);
  assert.equal(client.online,true);
  assert.equal(client.snapshot().scheduleReady,false);
  assert.equal(client.snapshot().scheduleFailed,true);
  assert.equal(client.snapshot().error,'');
  failing=false;
  await client.schedules();
  assert.equal(client.snapshot().scheduleReady,true);
  assert.equal(client.snapshot().scheduleFailed,false);
  assert.equal(client.snapshot().schedules[0]?.id,'first');
  failing=true;
  await client.schedules();
  assert.equal(client.snapshot().scheduleFailed,true);
  assert.equal(client.snapshot().schedules[0]?.id,'first');
  assert.equal(client.snapshot().error,'');
  peer.reply=request=>request.op==='schedule.list'?{items:[]}:undefined;
  await client.schedules();
  assert.equal(client.snapshot().scheduleFailed,false);
  assert.deepEqual(client.snapshot().schedules,[]);
});
