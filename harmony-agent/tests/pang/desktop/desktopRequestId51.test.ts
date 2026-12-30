// DesktopBridge.kt and DesktopBridgeClient.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {setImmediate as flush} from 'node:timers/promises';
import type {DesktopPorts} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import {DeskPeer} from './deskPeer';

// DeskPeer supplies an in-memory transport. Replace only its platform ID generator.
const platform=(peer:DeskPeer)=>(peer.client as unknown as {ports:DesktopPorts}).ports;

test('an empty platform request id on first connection leaves a retry instead of an unaddressable request',async t=>{
 const peer=new DeskPeer();t.after(()=>peer.client.stop());
 const unavailable=t.mock.method(platform(peer),'uuid',()=> '  ');
 const client=await peer.open();
 const failed=client.snapshot();
 assert.equal(failed.connecting,false);assert.equal(failed.online,false);
 assert.equal(failed.error,'request');assert.equal(failed.pending,false);
 assert.equal(peer.requests.length,0);
 unavailable.mock.restore();
 client.reconnect();await flush();
 assert.equal(client.snapshot().online,true);assert.equal(client.snapshot().rows[0].id,'desk');
 assert.equal(peer.all('hello').length,1);
});

test('platform denial during list, rename, preset selection or prompt never leaves a spinner or a queued duplicate',async t=>{
 const peer=new DeskPeer();t.after(()=>peer.client.stop());
 peer.snapshot.running=true;
 const client=await peer.open(['titles','presets','queue-by-request']);
 const before=peer.requests.length;
 const unavailable=t.mock.method(platform(peer),'uuid',()=>{throw Error('private platform diagnostic');});
 await client.refreshList();
 assert.equal(client.snapshot().listFailed,true);assert.equal(client.snapshot().refreshing,false);
 assert.equal(client.snapshot().rows[0].title,'test');
 assert.equal(await client.changeSession('desk','rename','New'),false);
 assert.equal(client.snapshot().pending,false);assert.equal(client.snapshot().rows[0].title,'test');
 assert.equal(await client.agentPresets(),null);
 assert.equal(await client.send('example'),false);
 assert.equal(client.snapshot().pending,false);assert.deepEqual(client.snapshot().queue,[]);
 assert.equal(client.snapshot().error,'request');assert.doesNotMatch(JSON.stringify(client.snapshot()),/private platform/);
 assert.equal(peer.requests.length,before);
 unavailable.mock.restore();
 peer.reply=r=>r.op==='sessions.prompt'?{accepted:true}:undefined;
 await client.refreshList();assert.equal(client.snapshot().listFailed,false);assert.equal(client.snapshot().error,'');
 assert.equal(await client.changeSession('desk','rename','New'),true);
 assert.equal(await client.send('example'),true);
 assert.equal(peer.all('sessions.rename').length,1);assert.equal(peer.all('sessions.prompt').length,1);
 assert.equal(client.snapshot().queue.length,1);
});

test('an unavailable frame id after creating a local echo removes the echo and leaves the input retryable',async t=>{
 const peer=new DeskPeer();t.after(()=>peer.client.stop());
 peer.snapshot.running=true;
 const client=await peer.open(['queue-by-request']);
 const unavailable=t.mock.method(platform(peer),'uuid',()=>{throw undefined;});
 unavailable.mock.mockImplementationOnce(()=> 'local');
 assert.equal(await client.send('example'),false);
 assert.equal(client.snapshot().pending,false);assert.deepEqual(client.snapshot().queue,[]);
 assert.equal(peer.all('sessions.prompt').length,0);
});
