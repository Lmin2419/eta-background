// DesktopBridge.setArchived, setPinned and rename @ bc970716.
import assert from 'node:assert/strict';
import test from 'node:test';
import {DeskPeer} from './deskPeer';
import {linkedDesktopPreview} from '../../../entry/src/main/ets/core/pang/desktop/linkedPreview';

test('unsupported, missing, repeated and invalid changes never reach the bridge',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  const client=await peer.open();
  for(const action of ['archive','unarchive','pin','unpin','rename'] as const){
    assert.equal(await client.changeSession('desk',action,'Updated'),false);
    assert.equal(peer.all('sessions.'+action).length,0);
  }
  assert.equal(await client.changeSession('missing','rename','new'),false);
  assert.equal(client.snapshot().rows[0].title,'test');
});

test('a rename updates the list and current chat, and a failure does not pretend success',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  const client=await peer.open(['titles']);
  assert.equal(await client.changeSession('desk','rename',' '),false);
  assert.equal(await client.changeSession('desk','rename',' test '),false);
  assert.equal(peer.all('sessions.rename').length,0);
  assert.equal(await client.changeSession('desk','rename','  Review  '),true);
  assert.equal(peer.all('sessions.rename')[0].title,'Review');
  assert.equal(client.snapshot().rows[0].title,'Review');
  assert.equal(client.snapshot().title,'Review');
  peer.reply=r=>r.op==='sessions.rename'?null:undefined;
  assert.equal(await client.changeSession('desk','rename','Failed'),false);
  assert.equal(client.snapshot().title,'Review');
  assert.equal(client.snapshot().rows[0].title,'Review');
  assert.equal(client.snapshot().error,'request');
});

test('registry replies own both flags, archiving clears pin and pushes keep the same row current',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  const client=await peer.open(['archive','pin']);
  const row=()=>client.snapshot().rows[0];
  peer.reply=r=>r.op==='sessions.pin'?{archived:false,pinned:true}:
    r.op==='sessions.archive'?{archived:true,pinned:false}:
    r.op==='sessions.unarchive'?{archived:false,pinned:false}:undefined;
  assert.equal(await client.changeSession('desk','pin'),true);
  assert.equal(row().pinned,true);
  assert.equal(await client.changeSession('desk','pin'),false);
  assert.equal(await client.changeSession('desk','archive'),true);
  assert.deepEqual([row().archived,row().pinned],[true,false]);
  assert.equal(await client.changeSession('desk','pin'),false);
  assert.equal(peer.all('sessions.pin').length,1);
  assert.equal(await client.changeSession('desk','unarchive'),true);
  assert.deepEqual([row().archived,row().pinned],[false,false]);
  peer.push({t:'session-flags',sessionId:'desk',archived:false,pinned:true});
  assert.equal(row().pinned,true);
  assert.equal(await client.changeSession('desk','unpin'),false);
  assert.equal(row().pinned,true);
});

test('reopening the desktop preview retains edits on only the selected session',async()=>{
  const home=linkedDesktopPreview();await home.initialize();
  assert.ok(home.openLinePage('DesktopSessions'));
  const client=home.ports.desktop!;
  const other=client.snapshot().rows.find(row=>row.id==='s2');
  assert.equal(await client.changeSession('s6','rename','Review'),true);
  assert.equal(await client.changeSession('s6','pin'),true);
  assert.equal(await client.changeSession('s6','archive'),true);
  assert.ok(home.back());
  assert.ok(home.openLinePage('DesktopSessions'));
  const current=client.snapshot().rows.find(row=>row.id==='s6')!;
  assert.deepEqual([current.title,current.archived,current.pinned],['Review',true,false]);
  assert.deepEqual(client.snapshot().rows.find(row=>row.id==='s2'),other);
});
