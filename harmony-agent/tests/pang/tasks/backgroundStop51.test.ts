// TasksScreen.kt and ChatHubTab.kt @ bc970716. Only local chat runs.
import test from 'node:test';
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {runningAtHome} from '../../../entry/src/main/ets/core/pang/shell/homeRunning';
import {completedTasksFor} from '../../../entry/src/main/ets/core/pang/tasks/taskHistoryView';

test('confirming a background stop clears the live home row and retains only the partial answer in history',async()=>{
  const app=previewController();
  await app.initialize();
  const source=app.snapshot().chat.id;
  const show=()=>runningAtHome(app,app.snapshot(),false);
  const sending=app.send.bind(app);
  app.draft('running-strip-49');
  const pending=sending();
  try{
    for(let i=0;i<100&&!app.runtime.activity(source)?.reply.includes('Collecting sources');i++){
      await new Promise<void>(done=>setTimeout(done,20));
    }
    await app.newConversation();
    assert.notEqual(app.snapshot().chat.id,source);
    const running=show();
    assert.equal(running.length,1);assert.equal(running[0].detail,'Collecting sources');
    assert.equal(running[0].task.conversationId,source);
    assert.equal(running[0].task.current,false);
    app.navigate('tasks');
    assert.equal(app.runtime.activity(source)?.id,running[0].task.runId);
    app.runtime.stop(source);
    await pending;await app.runtime.idle();
    const records=completedTasksFor(app,app.snapshot());
    assert.equal(records?.find(row=>row.conversationId===source)?.status,'stopped');
    app.back();
    assert.deepEqual(show(),[]);
    await app.selectConversation(source);
    const row=app.snapshot().chat.rows[0];
    assert.equal(row.resultStatus,'stopped');
    assert.equal(row.reply,'Preparing\nCollecting sources');
  }finally{
    app.runtime.stop(source);
    await pending;await app.runtime.idle();
  }
});
