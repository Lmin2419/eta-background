// Android reference: DesktopSessionControls.kt and DesktopSessionState.kt @ bc97071.
import assert from 'node:assert/strict';
import test from 'node:test';
import {DeskPeer} from './deskPeer';
import {emptyControls,projectControls} from '../../../entry/src/main/ets/core/pang/desktop/desktopControls';

test('permission changes require catalog entry and confirmation for full access',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.reply=r=>r.op==='permissions.catalog'?{options:[{value:'read-only'},{value:'danger-full-access'}]}:
    r.op==='permissions.set'?{currentValue:r.preset}:undefined;
  const client=await peer.open(['permissions']);
  assert.equal(await client.permission('read-only'),false);
  await client.permissions();
  assert.equal(await client.permission('unknown'),false);
  assert.equal(await client.permission('danger-full-access'),false);
  assert.equal(peer.all('permissions.set').length,0);
  assert.equal(await client.permission('danger-full-access',true),true);
  assert.equal(client.snapshot().controls.permission,'danger-full-access');
  assert.equal(await client.permission('read-only'),true);
  assert.equal(client.snapshot().controls.permission,'read-only');
});
test('partial push preserves goal and board, pending plan shows the requested state',()=>{
  const state=projectControls(emptyControls(),{plan:{active:false,pending:true},goal:{objective:'test',phase:'active'},
    team:{enabled:true,tasks:[{id:'1',subject:'test',owner:'demo',blockedBy:['2']}]},jobs:[{id:'j1'}]});
  assert.equal(state.plan,true);assert.equal(state.planPending,true);
  const part=projectControls(state,{plan:{active:true,pending:true},jobs:[]});
  assert.equal(part.plan,false);assert.equal(part.goal?.objective,'test');assert.equal(part.jobs.length,0);
  assert.deepEqual(part.tasks[0].blockedBy,['2']);
  assert.equal(projectControls(part,{goal:null}).goal,null);
});
test('jobs use byte cursors and server state, plan refusal and goal updates are reflected',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const job={id:'j1',label:'example',status:'running'};
  peer.snapshot.jobs=[job];
  peer.reply=r=>r.op==='jobs.output'?{text:'测',gap:true,next:9,job}:r.op==='plan.set'?{kind:'error',text:'declined'}:
    r.op==='goal.act'?{goal:{objective:r.objective,phase:'active'}}:r.op==='team.set'?{enabled:true}:undefined;
  const client=await peer.open(['plan','jobs','goal','team']);
  const output=await client.jobOutput('j1');
  assert.equal(output?.gap,true);assert.equal(output?.text,'测');
  await client.jobOutput('j1',output?.next);assert.equal(peer.all('jobs.output')[1].from,9);
  peer.push({t:'jobs',sessionId:'desk',jobs:[{...job,status:'completed'}]});
  await client.killJob('j1');assert.equal(peer.all('jobs.kill').length,0);
  await client.plan(true);assert.equal(client.snapshot().controls.plan,false);
  assert.equal(client.snapshot().controls.planReply,'declined');
  assert.equal(await client.goal('create','  '),false);
  assert.equal(await client.goal('create',' target '),true);
  assert.equal(client.snapshot().controls.goal?.objective,'target');
  await client.team(true);assert.equal(client.snapshot().controls.team,true);
  client.select('');assert.deepEqual(client.snapshot().controls,emptyControls());
});
