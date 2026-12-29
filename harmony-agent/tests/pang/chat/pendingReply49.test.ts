import test from 'node:test';
import assert from 'node:assert/strict';
import {PendingReplyClock,pendingReplyId} from '../../../entry/src/main/ets/core/pang/chat/pendingReply';
import {thinkingMessage,toolActivityMessage} from '../../../entry/src/main/ets/core/eta/model/conversation';
test('pending reply uses the original delay after switching conversations, without double-counting tools or actual reasoning',()=>{
  const timer=new PendingReplyClock();
  assert.equal(timer.delay('a',0),300);assert.equal(timer.delay('b',205),300);
  assert.equal(timer.delay('a',210),90);assert.equal(timer.delay('b',405),100);
  assert.equal(timer.delay('a',20000),0);
  const item=thinkingMessage('id','',true);
  assert.equal(pendingReplyId(true,[item]),'id');
  assert.equal(pendingReplyId(true,[item,toolActivityMessage('tool','web_search','Running')]),'');
  assert.equal(pendingReplyId(false,[item]),'');
  assert.equal(pendingReplyId(true,[thinkingMessage('id','text',true)]),'');
});
