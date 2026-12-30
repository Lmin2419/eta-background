// HomeBackgroundTasks.kt and DesktopBridge.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {setImmediate as flush} from 'node:timers/promises';
import {DeskPeer} from './deskPeer';

test('a new connection cannot replay the previous host activity while its registry is unavailable',async t=>{
 const peer=new DeskPeer();
 t.after(()=>peer.client.stop());
 let refused=false;
 peer.reply=request=>request.op==='sessions.list'?refused?null:{sessions:[
   {id:'desk',title:'Notes',running:true},{id:'other',title:'Review',subagentsRunning:1}
 ]}:undefined;
 peer.snapshot={...peer.snapshot,running:true,subagentsRunning:1};
 const client=await peer.open();
 assert.deepEqual(client.snapshot().rows.map(row=>row.busy),[true,true]);
 assert.equal(client.snapshot().running,true);
 assert.equal(client.snapshot().subagentsRunning,1);
 client.setDraft('desk','unsubmitted draft');
 const duringRecovery:boolean[]=[];
 const release=client.observe(()=>{
   const state=client.snapshot();
   if(refused&&state.online)duringRecovery.push(state.running||state.subagentsRunning>0||state.rows.some(row=>row.busy));
 });
 t.after(release);
 refused=true;
 peer.snapshot={resumed:true,cursor:3,running:false,items:[]};
 peer.disconnect();
 client.reconnect();
 await flush();
 const restored=client.snapshot();
 assert.equal(restored.online,true);
 assert.equal(restored.listFailed,true);
 assert.deepEqual(restored.rows.map(row=>row.title),['Notes','Review']);
 assert.equal(client.draft('desk'),'unsubmitted draft');
 assert.ok(duringRecovery.length>0);
 assert.deepEqual(duringRecovery.filter(Boolean),[]);
 assert.deepEqual(restored.rows.map(row=>row.busy),[false,false]);
 assert.equal(restored.subagentsRunning,0);
 assert.equal(restored.running,false);
 refused=false;
 await client.refreshList();
 assert.deepEqual(client.snapshot().rows.map(row=>row.busy),[true,true]);
 assert.equal(client.snapshot().listFailed,false);
 peer.push({t:'status',sessionId:'other',running:false,subagentsRunning:0});
 assert.deepEqual(client.snapshot().rows.map(row=>row.busy),[true,false]);
});
