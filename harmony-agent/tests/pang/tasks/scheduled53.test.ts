// ScheduledTaskRunner, ScheduledTaskRepository and ScheduledTaskScheduleCalculator @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {newTask,ScheduledTasks,activeTask,taskProgress,TaskDraft,ScheduledTask} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import {defaultSchedule,nextRun,misfireReason,shouldRun,dateLabel} from '../../../entry/src/main/ets/core/pang/tasks/schedule';
import {historyNotice} from '../../../entry/src/main/ets/core/pang/tasks/scheduleNotice';
const start=new Date(2026,9,2,8).getTime(),min=60000;
function draft(name='Report'):TaskDraft{
  return {...newTask(start),name,prompt:'Weather',model:'test',profileId:'p',
    schedule:{...defaultSchedule(start),kind:'interval',interval:5}};
}
function storage(){
  return {raw:'',failed:false,async read(){return this.raw;},async write(value:string){
    if(this.failed)throw Error('storage unavailable');
    this.raw=value;
  }};
}
function gate(){
  let release:()=>void=()=>{};
  const done=new Promise<void>(resolve=>{release=resolve;});
  return {done,release};
}
test('daily and Cron have distinct spring behavior, and neither replays the second fall hour',()=>{
  const old=process.env.TZ;
  try{
    process.env.TZ='America/New_York';
    const spring=new Date(2026,2,8,0).getTime(),fall=new Date(2026,10,1,0).getTime();
    const daily={...defaultSchedule(spring),hour:2,minute:30,cron:'30 2 * * *'};
    assert.equal(dateLabel(nextRun(daily,spring)!),'2026-03-08 03:30');
    assert.equal(dateLabel(nextRun({...daily,kind:'cron'},spring)!),'2026-03-09 02:30');
    for(const kind of ['daily','cron'] as const){
      const plan={...daily,kind,hour:1,cron:'30 1 * * *'};
      const first=nextRun(plan,fall)!;
      assert.equal(first,Date.parse('2026-11-01T01:30:00-04:00'));
      assert.equal(dateLabel(nextRun(plan,first)!),'2026-11-02 01:30');
      assert.equal(dateLabel(nextRun(plan,first+31*min)!),'2026-11-02 01:30');
    }
  }finally{if(old===undefined)delete process.env.TZ;else process.env.TZ=old;}
});
test('one-shot ignores quiet hours, overlapping recurring task and each late policy are distinct',()=>{
  const quiet={...defaultSchedule(start),quiet:true,start:7*60,end:9*60};
  assert.equal(shouldRun({...quiet,kind:'once'},start,start),true);
  assert.equal(misfireReason(quiet,start,start,true),'SKIP_QUIET');
  assert.equal(misfireReason({...quiet,quiet:false},start,start,true),'SKIP_OVERLAP');
  const plan=defaultSchedule(start);
  assert.equal(misfireReason({...plan,catchUp:false},start,start+120001),'SKIP_POLICY');
  assert.equal(misfireReason(plan,start,start+180*min),'');
  assert.equal(misfireReason(plan,start,start+180*min+1),'SKIP_WINDOW');
});
test('duplicate alarm, overlapping alarm, completion, then restart retain each due time exactly once',async()=>{
  const store=storage(),began=gate(),finish=gate(),deliveries:string[]=[];
  let now=start,calls=0;
  const open=()=>new ScheduledTasks(store,()=>'id',async()=>{
    calls++;began.release();await finish.done;return 'weather';
  },undefined,()=>now,{notify:async(task,running)=>{if(!running)deliveries.push(task.history[0].summary);}});
  const svc=open();await svc.load();await svc.save(draft());svc.foreground(true);
  try{
    now+=9*min;
    const first=svc.checkDue(),duplicate=svc.checkDue();
    await began.done;await duplicate;
    assert.equal(calls,1);
    let task=svc.snapshot().tasks[0];
    assert.equal(task.next,now+5*min);assert.equal(task.history[0].scheduledForAt,start+5*min);
    assert.equal(task.history[0].catchUp,true);
    now+=5*min;
    await svc.run('id','timer','',1,'',undefined,start+5*min);
    assert.equal(svc.snapshot().tasks[0].history.length,1);
    await Promise.all([svc.checkDue(),svc.checkDue()]);
    task=svc.snapshot().tasks[0];
    assert.equal(task.next,now+5*min);assert.equal(task.history.length,2);
    assert.equal(task.history[0].scheduledForAt,now);assert.equal(historyNotice(task.history[0]),'skip_overlap');
    assert.equal(task.history[1].status,'running');
    finish.release();await first;assert.equal(calls,1);assert.deepEqual(deliveries,['weather']);
    const cold=open();await cold.load();task=cold.snapshot().tasks[0];
    assert.equal(task.next,now+5*min);assert.equal(task.history[0].status,'skipped');
    assert.equal(task.history[1].summary,'weather');assert.equal(task.history[1].scheduledForAt,start+5*min);
  }finally{finish.release();svc.foreground(false);}
});
test('two due tasks run independently, user stop, live progress and cleanup belong only to the selected task',async()=>{
  const store=storage(),ready=gate(),finish=gate(),dismissed:string[]=[];
  let now=start,serial=0,calls=0;
  const svc=new ScheduledTasks(store,()=>String(++serial),async(task,_previous,_ctrl,_abort,report)=>{
    report.progress?.('progress '+task.name);
    if(++calls===2)ready.release();
    await finish.done;return task.name;
  },undefined,()=>now,{dismiss:async id=>{dismissed.push(id||'');}});
  await svc.load();
  for(const name of ['A','B'])await svc.save({...draft(name),progress:true});
  svc.foreground(true);
  try{
    now+=5*min;
    const due=svc.checkDue();await ready.done;
    const snap=svc.snapshot();
    assert.equal(taskProgress(snap,'1'),'progress A');assert.equal(taskProgress(snap,'2'),'progress B');
    assert.ok(activeTask(snap,'1')&&activeTask(snap,'2'));
    let stopped=gate();const off=svc.observe(()=>{if(!activeTask(svc.snapshot(),'1'))stopped.release();});
    svc.stop('1');await stopped.done;off();
    assert.equal(activeTask(svc.snapshot(),'2'),true);assert.deepEqual(dismissed,['1']);
    finish.release();await due;assert.equal(svc.running,false);
    assert.deepEqual(dismissed,['1','2']);
    assert.deepEqual(svc.snapshot().tasks.map(row=>row.history[0].status),['stopped','completed']);
  }finally{finish.release();svc.foreground(false);}
});
test('claim save failure retains its original deadline and alarm, an approved retry is durable before dispatch',async()=>{
  const alarms=new Set<number>(),store=storage();let seq=0,calls=0,now=start;
  const svc=new ScheduledTasks(store,()=>'id',async()=>{
    const saved=JSON.parse(store.raw)[0] as ScheduledTask;
    assert.equal(saved.history[0].scheduledForAt,start+5*min);
    assert.equal(saved.next,start+10*min);calls++;return 'saved';
  },{publish:async()=>{alarms.add(++seq);return seq;},cancel:async id=>{alarms.delete(id);}},()=>now);
  await svc.load();await svc.save({...draft(),remind:true});svc.foreground(true);
  try{
    now+=5*min;store.failed=true;
    await assert.rejects(svc.checkDue());assert.equal(calls,0);assert.deepEqual([...alarms],[1]);
    assert.equal(svc.snapshot().tasks[0].next,now);assert.deepEqual(svc.snapshot().tasks[0].history,[]);
    store.failed=false;alarms.delete(1);await svc.checkDue();assert.equal(calls,1);
    assert.deepEqual([...alarms],[3]);
  }finally{svc.foreground(false);}
});
test('a claimed once-only alarm does not reappear after a clock rollback or interrupted execution',async()=>{
  const store=storage();let now=start,calls=0;
  const row={...draft(),id:'once',schedule:{...defaultSchedule(start),kind:'once',once:start+min},next:null,failures:0,
    history:[{status:'running',summary:'',source:'timer',scheduledForAt:start+min,at:start+min}]};
  store.raw=JSON.stringify([row]);
  const svc=new ScheduledTasks(store,()=>'id',async()=>{calls++;return 'never';},undefined,()=>now);
  await svc.load();svc.foreground(true);
  try{
    now+=min;await svc.checkDue();
    const saved=svc.snapshot().tasks[0];
    assert.equal(saved.enabled,false);assert.equal(saved.next,null);assert.equal(calls,0);
    assert.equal(saved.history[0].status,'failed');assert.equal(saved.history[0].scheduledForAt,now);
  }finally{svc.foreground(false);}
});
test('zone change recalculates future calendar plans but retains due, interval and absolute times',async()=>{
  const old=process.env.TZ,store=storage();let seq=0,now=Date.parse('2026-05-09T08:00:00Z');
  const svc=new ScheduledTasks(store,()=>String(++seq),async()=> 'ok',undefined,()=>now);
  try{
    process.env.TZ='UTC';await svc.load();
    await svc.save({...draft(),schedule:defaultSchedule(now)});
    await svc.save(draft());
    await svc.save({...draft(),schedule:{...defaultSchedule(now),kind:'once'}});
    await svc.save({...draft(),schedule:{...defaultSchedule(now),hour:8,minute:1}});
    const original=svc.snapshot().tasks.map(t=>t.next);
    process.env.TZ='America/New_York';now+=min;svc.foreground(true);await svc.checkDue();
    const tasks=svc.snapshot().tasks;
    assert.equal(tasks[0].next,Date.parse('2026-05-09T13:00:00Z'));
    assert.equal(tasks[1].next,original[1]);assert.equal(tasks[2].next,original[2]);
    assert.equal(tasks[3].history[0].scheduledForAt,original[3]);
  }finally{svc.foreground(false);if(old===undefined)delete process.env.TZ;else process.env.TZ=old;}
});
