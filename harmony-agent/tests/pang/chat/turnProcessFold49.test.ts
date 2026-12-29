import assert from 'node:assert/strict';
import test from 'node:test';
import {agentMessage,noticeMessage,thinkingMessage,toolActivityMessage,userMessage} from '../../../entry/src/main/ets/core/eta/model/conversation';
import {toTimelineEntries} from '../../../entry/src/main/ets/core/eta/agentChatTimelineEntries';
import {workSummary} from '../../../entry/src/main/ets/core/eta/agentWorkSteps';
import {foldFinishedTurns} from '../../../entry/src/main/ets/core/eta/turnProcessFold';

const first=thinkingMessage('k1','first');
first.elapsedSeconds=18;
const second=thinkingMessage('k2','second');
second.elapsedSeconds=116;
const turn=[userMessage('q','question'),first,toolActivityMessage('read','read_file','Success'),
  toolActivityMessage('edit','edit_file','Success'),agentMessage('middle','progress'),second,
  toolActivityMessage('test','test','Failed'),toolActivityMessage('retry','test','Success'),
  agentMessage('a','final')];

test('compound turn summaries include every work section and restore the exact original entries',()=>{
  const entries=toTimelineEntries(turn);
  const closed=foldFinishedTurns(entries,false,new Set());
  assert.deepEqual(closed.map(row=>row.key),['q','turn-work-k1','a']);
  const row=closed[1];
  assert.ok(row.kind==='work'&&!row.foldedTurn);
  assert.deepEqual(workSummary(row.messages),{thinkingCount:2,toolCount:4,failedCount:1});
  assert.equal(row.messages.reduce((n,m)=>n+(m.kind==='thinking'?m.elapsedSeconds??0:0),0),134);
  const expanded=foldFinishedTurns(entries,false,new Set([row.key]),closed);
  assert.deepEqual(expanded.slice(2),entries.slice(1));
  assert.equal(foldFinishedTurns(entries,false,new Set(),closed)[1],row);
  assert.deepEqual(foldFinishedTurns(entries,false,new Set(),closed,new Set(),'middle'),expanded);
  assert.deepEqual(foldFinishedTurns(toTimelineEntries(turn,closed),false,new Set(),closed),closed);
});

test('a live latest turn, an unfinished turn and a singleton card preserve their direct controls',()=>{
  for(const set of [turn.slice(0,4),[turn[0],first,turn[8]],[turn[0],turn[4],turn[8]]]){
    const list=toTimelineEntries(set);
    assert.deepEqual(foldFinishedTurns(list,false,new Set()),list);
  }
  const list=toTimelineEntries(turn);
  assert.deepEqual(foldFinishedTurns(list,true,new Set()),list);
  const next=toTimelineEntries([...turn,userMessage('q2','next'),thinkingMessage('k3','live',true)]);
  assert.deepEqual(foldFinishedTurns(next,true,new Set()).map(row=>row.key),['q','turn-work-k1','a','q2','work-k3']);
});

test('a workflow boundary keeps its visible progress marker independently of folded details',()=>{
  const workflow=noticeMessage('workflow','Stopped'),step=noticeMessage('step','Stopped');
  step.keepVisible=true;
  const list=toTimelineEntries([workflow,first,step,second,turn[8]]);
  assert.equal(foldFinishedTurns(list,false,new Set()),list);
  const folded=foldFinishedTurns(list,false,new Set(),[],new Set(['workflow']));
  assert.deepEqual(folded.map(row=>row.key),['workflow','turn-work-k1','step','a']);
});
