// ScheduledTaskDetailScreen.kt @ bc970716. Use the production memo action,
// scheduler and serialized document. Only the toast and disk failure are simulated.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {runInNewContext} from 'node:vm';
import {ScriptTarget,transpileModule} from 'typescript';
import {newTask,ScheduledTask,ScheduledTasks} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import {scheduleNotice} from '../../../entry/src/main/ets/core/pang/tasks/scheduleNotice';

const source=readFileSync('entry/src/main/ets/ui/pang/tasks/ScheduledPages.ets','utf8');
const start=source.indexOf('  private async clearMemo('),end=source.indexOf('  private confirmMemo(',start);
assert.ok(start>=0&&end>start);
const script=transpileModule('class Detail {'+source.slice(start,end)+'} new Detail()',
  {compilerOptions:{target:ScriptTarget.ES2022}}).outputText;

test('the detail form retains the memo on write failure, clears the stale warning on retry and reopens the committed state',async()=>{
  const task:ScheduledTask={...newTask(),name:'Review',id:'plan',prompt:'Check',model:'example',profileId:'preview',
    enabled:false,next:null,failures:0,history:[],memo:'next item'};
  let saved=JSON.stringify([task]),writes=0;
  const storage={read:async()=>saved,write:async(value:string)=>{if(++writes===1)throw Error('private path');saved=value;}};
  const open=async()=>{const schedule=new ScheduledTasks(storage,()=> 'unused',async()=>{throw Error('unexpected run');});
    await schedule.load();return schedule;};
  const service=await open(),toasts:string[]=[];
  const detail=Object.assign(runInNewContext(script,{Error,schedulerWarning:scheduleNotice,$r:(id:string)=>id}),{
    controller:{ports:{scheduled:service}},argument:'plan',busy:false,error:'',toast:(message:string)=>toasts.push(message)
  });
  await detail.clearMemo();
  assert.equal(detail.error,'save');assert.equal(detail.busy,false);assert.deepEqual(toasts,[]);
  assert.equal(service.snapshot().tasks[0].memo,'next item');
  assert.equal((await open()).snapshot().tasks[0].memo,'next item');
  const retry=detail.clearMemo();
  await detail.clearMemo();await retry;
  assert.equal(writes,2);assert.equal(detail.busy,false);
  assert.equal(detail.error,'');
  assert.deepEqual(toasts,['app.string.scheduled_toast_memo_cleared']);
  assert.equal((await open()).snapshot().tasks[0].memo,'');
});
