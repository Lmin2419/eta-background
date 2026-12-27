import test from 'node:test';
import assert from 'node:assert/strict';
import { CompletedLocalChatRecord, completedLocalChatRecords, localChatRecordKey, localChatRecordRenderKey, resolveCompletedChatSelection } from '../../../entry/src/main/ets/core/pang/tasks/completedChatRecords';

const localRow:CompletedLocalChatRecord={
  conversationId:'own-fixture',runId:'fixture-run',title:'First synthetic title',
  status:'completed',completedAt:2000,durationMs:1000,
};

test('read-only task row key rebuilds for each displayed field but durable identity stays the same',()=>{
  const identity=localChatRecordKey(localRow),key=localChatRecordRenderKey(localRow);
  const variants:CompletedLocalChatRecord[]=[
    {...localRow,title:'Renamed synthetic title'},
    {...localRow,status:'failed'},
    {...localRow,completedAt:null},
    {...localRow,durationMs:null},
  ];
  assert.equal(localChatRecordRenderKey({...localRow}),key);
  for(const variant of variants){
    assert.equal(localChatRecordKey(variant),identity);
    assert.notEqual(localChatRecordRenderKey(variant),key);
  }
  assert.notEqual(localChatRecordRenderKey({...localRow,runId:'another-local-run'}),key);
});

test('updated local synthetic projection rebuilds the stale title but keeps explicit selection identity',()=>{
  const record={
    conversationId:'own-fixture',runId:'fixture-run',title:'First synthetic title',
    mode:'chat',status:'completed',startedAt:1000,endedAt:2000,
  };
  const before=completedLocalChatRecords([record])![0];
  const after=completedLocalChatRecords([{...record,title:'Renamed synthetic title'}])![0];
  assert.equal(localChatRecordKey(before),localChatRecordKey(after));
  assert.notEqual(localChatRecordRenderKey(before),localChatRecordRenderKey(after));
  assert.equal(resolveCompletedChatSelection(before,[after],false),'own-fixture');
  assert.equal(resolveCompletedChatSelection(before,[{...after,status:'failed'}],false),null);
});
