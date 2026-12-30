import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { historyNotice, scheduleNotice } from '../../../entry/src/main/ets/core/pang/tasks/scheduleNotice';
import { defaultSchedule, nextRun, parseCron, parseDateTime, parseTime, checkChain } from '../../../entry/src/main/ets/core/pang/tasks/schedule';
import type { TaskRecord } from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';

test('invalid schedules map to the right field and unknown errors cannot expose platform messages',()=>{
  const now=new Date(2028,0,1,9).getTime(),plan=defaultSchedule(now);
  const issue=(fn:()=>unknown,wanted:string):void=>{
    assert.throws(fn,(e:unknown)=>e instanceof Error&&scheduleNotice(e.message)===wanted);
  };
  issue(()=>parseTime('24:60'),'time');
  issue(()=>parseDateTime('2028-02-30 23:00'),'date');
  issue(()=>parseCron('* *'),'cron_fields');
  issue(()=>parseCron('61 * * * *'),'cron_range');
  issue(()=>parseCron('bad * * * *'),'cron');
  issue(()=>nextRun({...plan,kind:'weekly',days:[]},now),'day');
  issue(()=>nextRun({...plan,kind:'interval',interval:1},now),'interval');
  issue(()=>checkChain([{id:'first',then:'first'}]),'cycle');
  issue(()=>checkChain([{id:'first',then:'missing'}]),'missing_link');
  assert.equal(scheduleNotice('private platform error'),'save');
  assert.equal(scheduleNotice('请先在系统设置中允许 PANG 发送通知'),'permission');
});

test('legacy system summaries localize without interpreting completed model text as an error',()=>{
  const task:TaskRecord={summary:'运行超时',status:'failed',at:0,source:'manual'};
  assert.equal(historyNotice(task),'run_timeout');
  assert.equal(historyNotice({...task,summary:'private failure'}),'run_error');
  assert.equal(historyNotice({...task,status:'completed'}),null);
  assert.equal(historyNotice({...task,status:'completed',output:'上次运行被中断，未重复执行'}),null);
  assert.equal(historyNotice({...task,status:'stopped',summary:'上次运行被中断，未重复执行'}),'run_interrupted');
  assert.equal(historyNotice({...task,status:'stopped'}),'run_stopped');
  assert.equal(historyNotice({...task,status:'skipped'}),'run_skipped');
});

test('all task notice resources exist in each supported language',()=>{
  const resources=(locale:string):Map<string,string>=>{
    const file='entry/src/main/resources/'+locale+'/element/pang_task_notices.json';
    const entries=JSON.parse(readFileSync(file,'utf8')).string as {name:string;value:string}[];
    return new Map(entries.map(entry=>[entry.name,entry.value]));
  };
  const base=resources('base'),en=resources('en_US'),hant=resources('zh_Hant');
  const ui=readFileSync('entry/src/main/ets/ui/pang/tasks/TaskNotices.ets','utf8');
  const names=new Set(Array.from(ui.matchAll(/app\.string\.(pang_task_issue_\w+)/g),m=>m[1]));
  assert.deepEqual(names,new Set(base.keys()));
  assert.deepEqual(names,new Set(en.keys()));
  assert.deepEqual(names,new Set(hant.keys()));
  for(const code of names){
    assert.ok(base.get(code)&&en.get(code)&&hant.get(code));
    assert.doesNotMatch(en.get(code)!,/\p{Script=Han}/u);
  }
});

test('both legacy interrupted stops and newly reconciled failures show the restart notice',()=>{
 for(const status of ['failed','stopped'] as const){
   assert.equal(historyNotice({at:1,source:'timer',status,summary:'上次运行被中断，未重复执行'}),'run_interrupted');
 }
});
