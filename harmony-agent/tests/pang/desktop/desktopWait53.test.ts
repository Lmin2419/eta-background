// DesktopWaitTest and DesktopDisconnectTest @ 263f2bc56.
import test from 'node:test';
import assert from 'node:assert/strict';
import {setImmediate as flush} from 'node:timers/promises';
import {DeskPeer} from './deskPeer';
import {DesktopRead,DESKTOP_WAIT_MS} from '../../../entry/src/main/ets/core/pang/desktop/desktopRead';

test('read cancellation, an offline page and retry use offsets 1, 2, 2, 2 and never report the cancelled response',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const client=await peer.open(['browse']);
  const second=new DesktopRead();
  peer.reply=req=>{
    if(req.op!=='workspace.read')return;
    const count=peer.all('workspace.read').length;
    if(count===2)second.cancel();
    if(count===3)peer.push({t:'res',id:req.id,ok:false,error:{code:'offline',message:'internal detail'}});
    return {text:count===1?'first':count===4?'second':'ignored',offset:req.offset,lines:1,eof:count===4};
  };
  const first=await client.previewFile('example.txt',1,new DesktopRead());
  assert.equal(first?.next,2);
  assert.equal(await client.previewFile('example.txt',first?.next,second),null);
  assert.equal(second.cancelled,true);assert.equal(second.issue,undefined);
  const third=new DesktopRead();
  assert.equal(await client.previewFile('example.txt',first?.next,third),null);
  assert.equal(third.code,'offline');assert.equal(third.issue?.detail,'internal detail');
  assert.equal(client.snapshot().failure,undefined);
  const next=await client.previewFile('example.txt',first?.next,new DesktopRead());
  assert.equal(first?.text,'first');assert.equal(next?.text,'second');assert.equal(next?.next,0);
  assert.deepEqual(peer.all('workspace.read').map(r=>r.offset),[1,2,2,2]);
});
test('a timed-out query is independent of the link, a subsequent search, and its late response',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  t.mock.timers.enable({apis:['setTimeout']});
  const client=await peer.open(['browse']);
  const pending=new DesktopRead();
  peer.reply=req=>{
    if(req.op!=='workspace.search')return;
    if(req.query==='late')t.mock.timers.tick(20000);
    return {matches:[{path:req.query+'.md',type:'file'}]};
  };
  assert.equal(DESKTOP_WAIT_MS,10000);
  assert.equal(await client.files('','late',pending),null);
  assert.equal(pending.code,'timeout');assert.equal(client.snapshot().online,true);
  assert.equal((await client.files('','now',new DesktopRead()))?.items[0]?.name,'now.md');
  assert.equal(peer.all('workspace.search').length,2);
  assert.equal(client.snapshot().error,'');
});
test('cancel child lookup and stop a log read in background without interrupting the session',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const job={id:'job',kind:'terminal',startedAt:2,status:'running',label:'local sample'};
  peer.snapshot.jobs=[job];
  const client=await peer.open(['jobs']);
  let read=new DesktopRead();
  const events:boolean[]=[];
  const unsub=client.observeForeground(active=>{events.push(active);if(!active)read.cancel();});
  peer.reply=req=>{
    if(req.op==='sessions.subagents'){read.cancel();return {items:[]};}
    if(req.op==='jobs.output'){
      if(req.from===7&&peer.all('jobs.output').length===2)client.foreground(false);
      return {text:'new',next:req.from===7?10:7,job};
    }
    return undefined;
  };
  assert.equal(await client.childrenOfSession(read),null);
  const first=await client.jobOutput('job');
  assert.equal(first?.next,7);
  read=new DesktopRead();
  assert.equal(await client.jobOutput('job',7,read),null);
  assert.equal(await client.jobOutput('job',7),null);
  client.foreground(true);await flush();
  assert.equal((await client.jobOutput('job',7,new DesktopRead()))?.next,10);
  assert.deepEqual(peer.all('jobs.output').map(req=>req.from),[undefined,7,7]);
  unsub();client.foreground(false);
  assert.deepEqual(events,[true,false,true]);
});
test('a lost reply clears live state immediately and reconnect never resends the write',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.snapshot.running=true;
  const client=await peer.open();
  peer.reply=req=>{if(req.op==='sessions.prompt')peer.disconnect();return undefined;};
  assert.equal(await client.send('uncertain'),false);
  assert.equal(client.snapshot().online,false);
  assert.equal(client.snapshot().pending,false);
  assert.equal(client.snapshot().running,false);
  assert.equal(client.snapshot().rows.some(row=>row.busy),false);
  client.reconnect();await flush();
  assert.equal(client.snapshot().online,true);
  assert.equal(peer.all('sessions.prompt').length,1);
});
