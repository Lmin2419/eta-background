import assert from 'node:assert/strict';
import test from 'node:test';
import {DeskPeer} from './deskPeer';
import {deskJob,sameJobRun,terminalJob,terminalClosed,activeJob,jobResult,appendJobLog} from '../../../entry/src/main/ets/core/pang/desktop/desktopControls';

test('only explicitly typed terminal jobs use terminal output states',()=>{
  const log=deskJob({id:'a',kind:'terminal',label:'build',startedAt:50});
  assert.equal(terminalJob(log),true);
  assert.equal(terminalJob(deskJob({id:'b',kind:'pty'})),true);
  assert.equal(terminalJob(deskJob({id:'c',kind:'tool',label:'terminal'})),false);
  assert.equal(sameJobRun(log,{...log,startedAt:70}),false);
  assert.equal(sameJobRun(log,{...log,id:'b'}),false);
  assert.equal(sameJobRun(log,{...log,status:'completed'}),true);
});
test('a recycled job id never receives the prior run log or cursor',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const old={id:'log',kind:'terminal',label:'build',startedAt:12,status:'running'};
  const next={...old,startedAt:35,status:'completed',exitCode:0};
  peer.snapshot.jobs=[old];
  peer.reply=r=>r.op==='jobs.output'?{text:'different run',gap:false,next:7,job:next}:
    r.op==='jobs.list'?{jobs:[next]}:undefined;
  const client=await peer.open(['jobs']);
  assert.equal(await client.jobOutput('log',19),null);
  await client.jobs();
  assert.equal(client.snapshot().controls.jobs[0].startedAt,35);
  assert.deepEqual(await client.jobOutput('log'),{text:'different run',gap:false,next:7,running:false});
  assert.equal(peer.all('jobs.output').at(-1)?.from,undefined);
  assert.equal(peer.all('jobs.kill').length,0);
});

test('a closed terminal requires an explicit exit, not a missing log, ordinary failure or disconnection',()=>{
 const session=deskJob({id:'term',kind:'terminal',status:'completed',exitCode:0});
 assert.ok(terminalClosed(session));
 assert.ok(terminalClosed({...session,kind:'pty',status:'exited',exit:undefined}));
 assert.equal(terminalClosed({...session,status:'running'}),false);
 assert.equal(terminalClosed({...session,status:'stopping'}),false);
 assert.equal(terminalClosed({...session,status:'failed',exit:undefined}),false);
 assert.equal(terminalClosed({...session,kind:'report'}),false);
});

test('live badges and status rings follow the plugin while stopping and after a nonzero exit',()=>{
 const process=deskJob({id:'log',status:'stopping'});
 assert.equal(activeJob(process),true);
 assert.equal(jobResult(process),'running');
 assert.equal(jobResult({...process,status:'killed'}),'paused');
 assert.equal(jobResult({...process,status:'completed'}),'done');
 assert.equal(jobResult({...process,status:'completed',exit:1}),'failed');
 assert.equal(activeJob({...process,status:'failed'}),false);
});

test('display the same 96 KiB tail as Android with sticky gaps, without slicing emoji in half',()=>{
 const old={text:'trace',gap:false},page={text:'\nfinished',next:19,running:false,gap:true};
 const current=appendJobLog(old,page);
 assert.deepEqual(current,{text:'trace\nfinished',gap:true});
 const tail='v'.repeat(96*1024-1);
 assert.deepEqual(appendJobLog({text:'🙂',gap:false},{...page,gap:false,text:tail}),{text:tail,gap:true});
 assert.deepEqual(appendJobLog(current,{...page,gap:false,text:'!'}),{text:'trace\nfinished!',gap:true});
});
