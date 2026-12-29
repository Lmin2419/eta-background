// DesktopScreensRenderTest.kt / workflowCards + DesktopChatProjector.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {mergeDesktopMessages} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import {workflowExample} from '../../../entry/src/main/ets/core/pang/desktop/desktopWorkflowExample';

test('Android workflow sample reconstructs one row per run across a page and repeated events',()=>{
 const tail=mergeDesktopMessages([],workflowExample.slice(3));
 assert.equal(tail.some(r=>r.workflow?.id==='run'),false);
 const rows=mergeDesktopMessages(tail,workflowExample.slice(0,7));
 const cards=rows.filter(r=>!!r.workflow).map(r=>r.workflow!);
 assert.deepEqual(cards.map(c=>[c.id,c.count,c.state,c.mode]),[
   ['run',3,'running','running'],['done',1,'completed','clean'],['bad',2,'interrupted','abnormal']]);
 assert.deepEqual(cards[0].phases[0].summary,[{state:'running',count:1}]);
 assert.deepEqual(cards[0].phases[0].members.map(m=>m.child),['c9','c8']);
 assert.deepEqual(cards[2].phases[0].summary,[{state:'failed',count:1},{state:'interrupted',count:1}]);
 assert.deepEqual(rows.filter(r=>r.event&&!r.hidden).map(r=>r.seq),[2,7,12]);
});
test('unnamed and absent phases are different, a normal turn end leaves background members running',()=>{
 const frame=(seq:number,op:string,props:Record<string,unknown>={})=>({seq,k:'workflow',runId:'a',op,...props});
 let rows=mergeDesktopMessages([],[
   {seq:1,k:'turn_start',turn:2},frame(2,'agent-start',{member:1,phase:''}),frame(3,'run-start'),
   frame(4,'agent-start',{member:2}),frame(5,'agent-start',{member:2,label:'updated'}),
   frame(6,'agent-end',{member:1,outcome:'cancelled'}),{seq:7,k:'turn_end',turn:2,reason:'completed'}]);
 let run=rows.find(row=>row.workflow)?.workflow!;
 assert.equal(run.count,2);
 assert.deepEqual(run.phases.map(p=>[p.phase,p.members[0].state]),[['','cancelled'],[null,'running']]);
 assert.equal(run.state,'running');assert.equal(run.mode,'abnormal');
 rows=mergeDesktopMessages(rows,[frame(8,'run-end',{stopReason:'error'})]);
 run=rows.find(row=>row.workflow)?.workflow!;
 assert.equal(run.state,'failed');
 assert.equal(run.phases[1].members[0].label,'updated');
});
