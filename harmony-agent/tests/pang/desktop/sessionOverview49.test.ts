import assert from 'node:assert/strict';
import test from 'node:test';
import {DeskPeer} from './deskPeer';
import {desktopOverview} from '../../../entry/src/main/ets/core/pang/desktop/desktopControls';

test('the compact overview requires a model catalog and session controls from the host',()=>{
  assert.equal(desktopOverview(0,['goal','jobs','permissions']),false);
  assert.equal(desktopOverview(2,['plan','context-breakdown']),false);
  for(const action of ['permissions','goal','jobs'])assert.equal(desktopOverview(1,[action]),true);
});

test('a failed refresh cannot leave a previously advertised permission actionable',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.reply=r=>r.op==='permissions.catalog'?{options:[{value:'read-only'}]}:undefined;
  const client=await peer.open(['permissions']);
  await client.permissions();
  assert.equal(client.snapshot().controls.permissions.length,1);
  peer.reply=r=>r.op==='permissions.catalog'?null:undefined;
  await client.permissions();
  assert.equal(client.snapshot().controls.permissions.length,0);
  assert.equal(await client.permission('read-only'),false);
  assert.equal(peer.all('permissions.set').length,0);
});
