// Ported schedule calculation and task chain checks from agent/scheduler/ @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {parseCron,parseTime,parseDateTime,dateLabel,defaultSchedule,checkChain,nextRun,shouldRun} from '../../../entry/src/main/ets/core/pang/tasks/schedule';
import {ScheduledTasks,newTask,AlarmPort,textTaskRunner} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';

const at=parseDateTime('2026-10-02 09:00'),minute=60000;
const plan=defaultSchedule(at);
function memory(){return {value:'',fail:false,async read(){return this.value;},async write(v:string){if(this.fail)throw Error('disk');this.value=v;}};}
function draft(){return {...newTask(at),name:'Local task',prompt:'hello',model:'fixture',profileId:'test'};}
test('one shot, weekdays and explicit ISO weekly days strictly advance in local wall time',()=>{
 assert.equal(dateLabel(at),'2026-10-02 09:00');
 assert.equal(nextRun({...plan,kind:'once',once:at},at),null);
 assert.equal(nextRun({...plan,kind:'once',once:at+minute},at),at+minute);
 assert.equal(dateLabel(nextRun(plan,at)!),'2026-10-03 09:00');
 assert.equal(dateLabel(nextRun({...plan,kind:'weekdays'},at)!),'2026-10-05 09:00');
 assert.equal(dateLabel(nextRun({...plan,kind:'weekly',days:[7]},at)!),'2026-10-04 09:00');
 assert.throws(()=>parseDateTime('2025-02-29 09:00'));assert.throws(()=>parseTime('24:01'));
 assert.throws(()=>nextRun({...plan,kind:'weekly',days:[]},at));
});
test('five cron fields, Sunday aliases, OR semantics and impossible dates',()=>{
 for(const cron of ['0 9 * * 7','0 9 * * 0','0 9 30 * 0'])assert.equal(dateLabel(nextRun({...plan,kind:'cron',cron},at)!),'2026-10-04 09:00');
 assert.equal(dateLabel(nextRun({...plan,kind:'cron',cron:'*/15 9-17 * 10 1,3,5'},at)!),'2026-10-02 09:15');
 assert.equal(nextRun({...plan,kind:'cron',cron:'0 9 31 2 *'},at),null);
 for(const cron of ['* *','*/0 * * * *','60 9 * * *','0 9 * * 5-1','0 9 * * 8'])assert.throws(()=>parseCron(cron));
});
test('overnight quiet hours, interval skip and missed window',()=>{
 const s={...plan,quiet:true},last=parseDateTime('2026-10-02 22:30');
 assert.equal(dateLabel(nextRun({...s,kind:'interval'},last)!),'2026-10-03 07:30');
 assert.throws(()=>nextRun({...s,kind:'interval',interval:4},last));
 assert.equal(nextRun({...s,hour:2},last),null);
 assert.equal(shouldRun(s,last,last+31*minute),false);
 assert.equal(shouldRun({...s,catchUp:false},at,at+2*minute),true);
 assert.equal(shouldRun({...s,catchUp:false},at,at+3*minute),false);
 assert.equal(shouldRun(s,at,at+180*minute),true);assert.equal(shouldRun(s,at,at+181*minute),false);
});
test('rejects self links, missing tasks, cycles and chains above five including predecessors',()=>{
 const rows=['a','b','c','d','e'].map((id,i,ids)=>({id,then:ids[i+1]||''}));
 checkChain(rows);
 for(const then of ['a','e','missing'])assert.throws(()=>checkChain([...rows.slice(0,-1),{id:'e',then}]));
 assert.throws(()=>checkChain([{id:'first',then:'a'},...rows]));
});
test('durable before dispatch, catch up once after reopen, failed write rolls back system alarm, disable cancels it',async()=>{
 const store=memory(),alarms=new Set<number>();let seq=0,now=at,calls=0;
 const alarm:AlarmPort={async publish(){alarms.add(++seq);return seq;},async cancel(id){alarms.delete(id);}};
 const open=()=>new ScheduledTasks(store,()=>String(++seq),async t=>{
  calls++;assert.ok(store.value.includes('"running"'));return 'saved '+t.prompt;
 },alarm,()=>now);
 let svc=open();await svc.load();
 const id=await svc.save({...draft(),schedule:{...plan,kind:'interval',interval:5},remind:true});
 const before=store.value;store.fail=true;await assert.rejects(svc.save({...svc.snapshot().tasks[0],name:'changed'}));store.fail=false;
 assert.equal(store.value,before);assert.deepEqual([...alarms],[2]);alarms.clear();
 svc=open();now+=20*minute;await svc.load();await svc.checkDue();assert.equal(calls,0);
 svc.foreground(true);
 try{await Promise.all([svc.checkDue(),svc.checkDue()]);assert.equal(calls,1);assert.equal(alarms.size,1);}
 finally{svc.foreground(false);}
 svc=open();await svc.load();const result=svc.snapshot().tasks[0];assert.equal(result.history[0].summary,'saved hello');assert.equal(result.next,now+5*minute);
 await svc.save({...result,enabled:false});assert.equal(alarms.size,0);await svc.remove(id);
 svc=open();await svc.load();assert.deepEqual(svc.snapshot().tasks,[]);
});
test('manual run leaves schedule unchanged, hands off only success, aborts on background and pauses at five failures',async()=>{
 let seq=0,fail=false,block=false;
 const handoffs:string[]=[];
 const svc=new ScheduledTasks(memory(),()=>String(++seq),async(t,previous)=>{
   if(fail)throw Error('synthetic secret');if(block)return new Promise<string>(()=>{});
   handoffs.push(previous);return t.name;
 },undefined,()=>at);
 await svc.load();svc.foreground(true);
 try{
   const next=await svc.save({...draft(),name:'follow'}),first=await svc.save({...draft(),name:'first',then:next});
   const initial=svc.snapshot().tasks[1].next;await svc.run(first);
   assert.deepEqual(handoffs,['','first']);assert.equal(svc.snapshot().tasks[1].next,initial);
   block=true;const inflight=svc.run(first);await new Promise(resolve=>setTimeout(resolve,5));
   svc.foreground(false);await inflight;assert.equal(svc.snapshot().tasks[1].history[0].status,'stopped');
   svc.foreground(true);block=false;fail=true;
   for(let i=0;i<5;i++)await svc.run(first);
   assert.equal(svc.snapshot().tasks[1].enabled,false);assert.ok(!JSON.stringify(svc.snapshot()).includes('synthetic secret'));
   assert.deepEqual(handoffs,['','first']);
 }finally{svc.foreground(false);}
});
test('with the real chat adapter scheduled work sends text without tool definitions and masks secrets',async()=>{
 const repo=new ProfileRepository(memory(),{async get(){return '';},async put(){},async remove(){}},()=> 'test');
 await repo.save({id:'',baseUrl:'https://example.invalid',name:'Example',model:'fixture',models:['fixture'],streaming:false,allowInsecureHttp:false,screenshots:false},'secret-fixture',false);
 const svc=new ScheduledTasks(memory(),()=> 'plan',textTaskRunner(repo,()=>({cancel(){},async post(url,h,body){
  const wire=JSON.parse(body);assert.equal(wire.tools,undefined);assert.equal(wire.messages.at(-1).content,'hello');
  return JSON.stringify({choices:[{message:{role:'assistant',content:'result secret-fixture'},finish_reason:'stop'}]});
 }})),undefined,()=>at);
 await svc.load();svc.foreground(true);
 try{
  const id=await svc.save(draft());await svc.run(id);
  assert.match(svc.snapshot().tasks[0].history[0].summary,/result/);
  assert.ok(!JSON.stringify(svc.snapshot()).includes('secret-fixture'));
 }finally{svc.foreground(false);}
});
test('home controller opens all three scheduled pages and refuses deleted detail ids',async()=>{
 const c=previewController();await c.initialize();assert.equal(c.openLinePage('ScheduledTasks'),true);
 assert.equal(c.openLinePage('ScheduledTaskEditor'),true);c.back();
 const id=await c.ports.scheduled!.save({...draft(),enabled:false});assert.equal(c.openLinePage('ScheduledTaskDetail',id),true);
 assert.equal(c.openLinePage('ScheduledTaskEditor',id),true);c.back();c.back();await c.ports.scheduled!.remove(id);
 assert.equal(c.openLinePage('ScheduledTaskDetail',id),false);c.foreground(false);
});

test('ScheduledTaskRepository admits more than 50 tasks and reopens the latest 100 runs per task',async()=>{
 const store=memory();let ids=0,runs=0;
 const open=()=>new ScheduledTasks(store,()=>String(++ids),async()=>String(++runs),undefined,()=>at);
 let svc=open();await svc.load();
 for(let n=0;n<55;n++)await svc.save({...draft(),name:'task '+n,enabled:false});
 const last=svc.snapshot().tasks[54].id;
 svc.foreground(true);
 try{
  for(let n=0;n<101;n++)await svc.run(last);
 }finally{svc.foreground(false);}
 svc=open();await svc.load();
 const saved=svc.snapshot();
 assert.equal(saved.loaded,true);assert.equal(saved.tasks.length,55);
 assert.equal(saved.tasks[0].history.length,0);
 assert.equal(saved.tasks[54].history.length,100);
 assert.equal(saved.tasks[54].history[0].summary,'101');
 assert.equal(saved.tasks[54].history.at(-1)?.summary,'2');
 await svc.toggle(last,true);
 assert.ok(svc.snapshot().tasks[54].next!>at);
 await svc.remove(saved.tasks[0].id);
 const again=open();await again.load();assert.equal(again.snapshot().tasks.length,54);
 assert.equal(again.snapshot().tasks.at(-1)?.history.length,100);
 await assert.rejects(again.save({...draft(),prompt:'x'.repeat(8001)}));
 await assert.rejects(again.save({...draft(),name:'x'.repeat(81)}));
});

test('task output survives reopen past 4000 characters while the chained task receives the Android summary',async()=>{
 const store=memory();let seq=0;
 const output='# Answer\n\n```text\ncode block\n```\n'+ 'A'.repeat(5200)+'end';
 const handoffs:string[]=[];
 const open=()=>new ScheduledTasks(store,()=>String(++seq),async(t,previous)=>{
  handoffs.push(previous);return t.name==='first'?output:'received';
 },undefined,()=>at);
 const tasks=open();await tasks.load();tasks.foreground(true);
 try{
  const next=await tasks.save({...draft(),name:'follow'});
  const first=await tasks.save({...draft(),name:'first',then:next});
  await tasks.run(first);
 }finally{tasks.foreground(false);}
 const cold=open();await cold.load();
 const record=cold.snapshot().tasks[1].history[0];
 assert.equal(record.output,output);
 assert.equal(record.summary,'Answer '+ 'A'.repeat(213));
 assert.deepEqual(handoffs,['',record.summary]);
});

test('manual stop does not erase previous failures, and editing a paused task keeps the pause reason until re-enabled',async()=>{
 const store=memory();
 let block=false;
 const open=()=>new ScheduledTasks(store,()=> 'task',async()=>{
   if(block)return new Promise<string>(()=>{});
   throw Error('fixture error');
 },undefined,()=>at);
 const svc=open();await svc.load();svc.foreground(true);
 try{
   const id=await svc.save(draft());
   for(let n=0;n<4;n++)await svc.run(id);
   block=true;
   await svc.run(id,'manual','',1,'',()=>svc.stop());
   assert.equal(svc.snapshot().tasks[0].history[0].status,'stopped');
   assert.equal(svc.snapshot().tasks[0].failures,4);
   block=false;await svc.run(id);
   const paused=svc.snapshot().tasks[0];
   assert.equal(paused.failures,5);assert.equal(paused.enabled,false);
   await svc.save({...paused,name:'renamed'});
   const cold=open();await cold.load();
   assert.equal(cold.snapshot().tasks[0].failures,5);
   assert.equal(cold.snapshot().tasks[0].name,'renamed');
   await cold.toggle(id,true);
   assert.equal(cold.snapshot().tasks[0].failures,0);assert.equal(cold.snapshot().tasks[0].enabled,true);
 }finally{svc.foreground(false);}
});

test('restart reconciles interrupted records as failures once, without replaying them or recounting failures',async()=>{
 const store=memory();let calls=0;
 const open=()=>new ScheduledTasks(store,()=> 'task',async()=>{calls++;return 'x';},undefined,()=>at+3000);
 const seed=open();await seed.load();await seed.save(draft());
 const row=seed.snapshot().tasks[0];
 row.failures=3;
 row.history=[{at,source:'manual',status:'running',summary:''},
   {at:at-200,source:'timer',status:'running',summary:''}];
 store.value=JSON.stringify([row]);
 const cold=open();await cold.load();
 const saved=cold.snapshot().tasks[0];
 assert.equal(saved.failures,3);assert.equal(saved.next,row.next);
 for(const record of saved.history){
   assert.equal(record.status,'failed');
   assert.equal(record.summary,'上次运行被中断，未重复执行');
   assert.equal(record.duration,at+3000-record.at);
 }
 const again=open(),before=store.value;await again.load();
 assert.deepEqual(again.snapshot().tasks,[saved]);assert.equal(store.value,before);assert.equal(calls,0);
});

test('disabled manual failures never create an automatic pause, and only a success clears a recorded pause while disabled',async()=>{
 const store=memory();
 let success=false;
 const open=()=>new ScheduledTasks(store,()=> 'task',async()=>{if(success)return 'answer';throw Error('offline');},undefined,()=>at);
 const first=open();await first.load();first.foreground(true);
 try{
   const id=await first.save({...draft(),enabled:false});
   for(let n=0;n<5;n++)await first.run(id);
   const manual=first.snapshot().tasks[0];
   assert.equal(manual.failures,5);assert.equal(manual.autoPaused,false);
   await first.save({...manual,name:'manual'});
   const cold=open();await cold.load();
   assert.equal(cold.snapshot().tasks[0].autoPaused,false);
   await first.toggle(id,true);
   for(let n=0;n<5;n++)await first.run(id);
   const automatic=first.snapshot().tasks[0];
   assert.equal(automatic.enabled,false);assert.equal(automatic.autoPaused,true);
   await first.save({...automatic,name:'automatic'});
   await first.run(id);
   await cold.load();
   assert.equal(cold.snapshot().tasks[0].autoPaused,true);
   assert.equal(cold.snapshot().tasks[0].failures,6);
   success=true;await first.run(id);await cold.load();
   assert.equal(cold.snapshot().tasks[0].autoPaused,false);
   assert.equal(cold.snapshot().tasks[0].enabled,false);
   assert.equal(cold.snapshot().tasks[0].failures,0);
 }finally{first.foreground(false);}
});

test('legacy five-failure pauses survive reload and malformed pause flags never start timers',async()=>{
 const store=memory(),service=new ScheduledTasks(store,()=> 'task',async()=> 'answer',undefined,()=>at);
 const old={...draft(),id:'old',enabled:false,next:null,history:[],failures:5};
 store.value=JSON.stringify([old]);
 await service.load();assert.equal(service.snapshot().tasks[0].autoPaused,true);
 await service.toggle('old',true);assert.equal(service.snapshot().tasks[0].autoPaused,false);
 store.value=JSON.stringify([{...old,autoPaused:'false'}]);
 await service.load();assert.equal(service.snapshot().loaded,false);
});

test('advanced task options survive an invalid Cron edit and a failed write without starting any job',async()=>{
 const store=memory();let dispatched=0;
 const open=()=>new ScheduledTasks(store,()=>'fixture',async()=>{dispatched++;return '';},undefined,()=>at);
 const initial=open();await initial.load();
 const id=await initial.save({...draft(),name:'late report',prompt:'list updates',timeout:600,webTools:true,mcpTools:true,
   schedule:{...plan,kind:'interval',interval:240,quiet:true,catchUp:false}});
 const persisted=store.value;
 const editor=open();await editor.load();
 const item=editor.snapshot().tasks[0];
 assert.equal(item.id,id);
 await assert.rejects(editor.save({...item,schedule:{...item.schedule,kind:'cron',cron:'0 9 * * 1-5 5 6'}}),/Cron 需要 5 段/);
 assert.equal(store.value,persisted);
 store.fail=true;
 await assert.rejects(editor.save({...item,timeout:120,webTools:false,mcpTools:false}),{message:'任务保存失败'});
 store.fail=false;
 assert.equal(store.value,persisted);
 const cold=open();await cold.load();
 const saved=cold.snapshot().tasks[0];
 assert.deepEqual([saved.name,saved.prompt,saved.timeout,saved.webTools,saved.mcpTools],
   ['late report','list updates',600,true,true]);
 const rule=saved.schedule;
 assert.deepEqual([rule.kind,rule.interval,rule.catchUp,rule.quiet,rule.start,rule.end],
   ['interval',240,false,true,1380,450]);
 assert.equal(dispatched,0);
});
