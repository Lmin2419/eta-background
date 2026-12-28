import test from 'node:test';
import assert from 'node:assert/strict';
import { emptyShellState } from '../../../entry/src/main/ets/core/foundation/controller';
import { capsuleAction,inlineFailureId,unavailableLocalTaskView } from '../../../entry/src/main/ets/core/tasks/localTaskView';
import { noticeMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';

function failed(){
  const shell=emptyShellState();
  shell.ready=true;
  shell.chat.id='c';
  shell.chat.rows=[{id:'r',request:'question',reply:'partial',resultStatus:'failed',notice:'test',reasoning:'',active:false,model:'',status:'failed'}];
  shell.chat.messages=[noticeMessage('r-notice','RuntimeFailed','test')];
  return shell;
}
test('a partial reply moves its existing retry action to the exact terminal failure notice',()=>{
  const shell=failed();
  const action=capsuleAction(shell,unavailableLocalTaskView());
  assert.equal(action.kind,'retry');
  assert.equal(action.inlineFailure,true);
  assert.equal(inlineFailureId(shell.chat),'r');
  shell.chat.rows[0].reply='';
  assert.equal(capsuleAction(shell,unavailableLocalTaskView()).kind,'failed');
  shell.chat.failedRetryNoticeIds=['r-notice'];
  assert.equal(capsuleAction(shell,unavailableLocalTaskView()).kind,'retry');
});
test('do not relocate to a stale, absent or unrelated notice or an active conversation',()=>{
  const shell=failed();
  shell.chat.messages=[];
  assert.equal(capsuleAction(shell,unavailableLocalTaskView()).inlineFailure,false);
  shell.chat.messages=[noticeMessage('other-notice','RuntimeFailed','test')];
  assert.equal(inlineFailureId(shell.chat),'');
  shell.chat.messages=[noticeMessage('r-notice','Stopped','test')];
  assert.equal(inlineFailureId(shell.chat),'');
  shell.chat.messages=[noticeMessage('r-notice','RuntimeFailed','test')];
  shell.chat.rows[0].active=true;
  assert.equal(inlineFailureId(shell.chat),'');
  shell.chat.rows[0].active=false;
  shell.chat.active=true;
  assert.equal(capsuleAction(shell,unavailableLocalTaskView()).kind,'idle');
});
