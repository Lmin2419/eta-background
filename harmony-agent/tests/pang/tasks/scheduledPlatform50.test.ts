import test from 'node:test';
import assert from 'node:assert/strict';
import { newTask,ScheduledTasks } from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import { historyNotice,scheduleNotice } from '../../../entry/src/main/ets/core/pang/tasks/scheduleNotice';
import { notificationAccess,notificationFailure,permissionNotice } from '../../../entry/src/main/ets/core/pang/tasks/taskNotificationAccess';
import { PersonalReminders,ReminderError } from '../../../entry/src/main/ets/core/pang/tasks/personalReminders';

const at=new Date(2026,9,2,9).getTime();
function memory(){return {value:'',async read(){return this.value;},async write(v:string){this.value=v;}};}
function draft(){return {...newTask(at),profileId:'p',model:'chosen',name:'Report',prompt:'Observe'};}

test('First visit failure shows a single hint, failed notification status can be rechecked without asking for access',async()=>{
 let checks=0,requests=0,first=0;
 const logs:string[]=[];
 const svc=new ScheduledTasks(memory(),()=>'id',async()=>'',undefined,()=>at,{
   log:s=>logs.push(s),
   firstVisit(){first++;throw Error('private storage');},
   notificationsEnabled(){if(++checks===1)throw Error('private service');return true;},
   permission:async()=>{requests++;return true;}
 });
 await svc.load();svc.foreground(true);
 try{
   assert.equal(scheduleNotice(svc.snapshot().error),'notification_check');
   assert.equal(svc.firstVisit(),true);assert.equal(svc.firstVisit(),false);assert.equal(first,1);
   svc.refreshHealth();assert.equal(svc.snapshot().error,'');assert.equal(svc.snapshot().notificationsOff,false);
   assert.equal(requests,0);assert.deepEqual(logs,['scheduled.notification.check','scheduled.visit.read']);
 }finally{svc.foreground(false);}
});
test('A rejected permission and an unavailable notification service keep the task, report different notices and never interrupt a requested run',async()=>{
 for(const code of [1600004,1600003]){
   const store=memory(),logs:string[]=[];let runs=0;
   const open=()=>new ScheduledTasks(store,()=>'id',async(task,prior,control,abort,report)=>{runs++;report.summary='summary';return 'output';},undefined,()=>at,{
     log:s=>logs.push(s),permission:()=>{throw {code};},notify:()=>{throw {code,message:'private'};}
   });
   let svc=open();await svc.load();svc.foreground(true);
   try{
     const id=await svc.save({...draft(),progress:true,delivery:'always'});
     const issue=code===1600004?'permission':'notification_service';
     assert.equal(scheduleNotice(svc.snapshot().error),issue);
     await svc.run(id);
     assert.equal(runs,1);assert.equal(scheduleNotice(svc.snapshot().error),issue);
     assert.equal(svc.snapshot().tasks[0].history[0].status,'completed');
     assert.ok(logs.includes('scheduled.notification.progress'));
     assert.ok(logs.includes('scheduled.notification.result'));
     svc.foreground(false);svc=open();await svc.load();
     assert.equal(svc.snapshot().tasks[0].history[0].output,'output');
     assert.equal(svc.snapshot().tasks[0].history[0].summary,'summary');
     assert.doesNotMatch(store.value+logs.join(' '),/private/);
   }finally{svc.foreground(false);}
 }
});
test('Unknown battery state skips automatic work, distinguishes missing status from unplugged after restart and allows manual work',async()=>{
 const store=memory();let calls=0,checks=0;
 const open=()=>new ScheduledTasks(store,()=>'id',async()=>String(++calls),undefined,()=>at,{
   charging(){if(++checks===1)throw Error('private service');return false;}
 });
 let svc=open();await svc.load();svc.foreground(true);
 try{
   const id=await svc.save({...draft(),schedule:{...draft().schedule,kind:'wifi',ssid:'office',cooldown:15,charging:true}});
   await svc.wifiConnected('office');assert.equal(calls,0);
   svc.foreground(false);svc=open();await svc.load();svc.foreground(true);
   assert.equal(historyNotice(svc.snapshot().tasks[0].history[0]),'charge_unknown');
   await svc.wifiConnected('office');assert.equal(historyNotice(svc.snapshot().tasks[0].history[0]),'charging');
   await svc.run(id);assert.equal(checks,2);assert.equal(calls,1);
 }finally{svc.foreground(false);}
});

test('System reminders only ask on a user action, recheck after the prompt, and reject missing service results',async()=>{
 let count=0,granted=false;
 const check=async()=>granted,ask=async()=>{count++;};
 assert.equal(await notificationAccess(false,check,ask),false);assert.equal(count,0);
 assert.equal(await notificationAccess(true,check,ask),false);assert.equal(count,1);
 assert.equal(await notificationAccess(true,check,async()=>{count++;granted=true;}),true);assert.equal(count,2);
 assert.equal(await notificationAccess(true,check,ask),true);assert.equal(count,2);
 await assert.rejects(notificationAccess(true,async()=>undefined as unknown as boolean,ask),/NOTIFICATION_SERVICE/);
 await assert.rejects(notificationAccess(true,async()=>{throw {code:1600003};},ask),e=>notificationFailure(e)==='NOTIFICATION_SERVICE');
 assert.equal(notificationFailure({code:1600004}),permissionNotice);
 assert.equal(count,2);
 const reminders=new PersonalReminders({list:async()=>[],create:async()=>-1,cancel:async()=>{}},()=>at);
 await assert.rejects(reminders.create('meeting','2027-01-02 10:00'),e=>e instanceof ReminderError&&e.reason==='rejected');
 assert.deepEqual(await reminders.list(),[]);
});

test('Editing a disabled plan never asks for notifications, including after reopening and changing delivery',async()=>{
 const store=memory();
 let prompts=0;
 const open=()=>new ScheduledTasks(store,()=>'id',async()=>'',undefined,()=>at,{
   permission:async()=>{prompts++;return true;}
 });
 let svc=open();await svc.load();
 const id=await svc.save({...draft(),enabled:false});
 assert.equal(prompts,0);
 svc=open();await svc.load();
 const saved=svc.snapshot().tasks[0];
 assert.equal(saved.enabled,false);
 await svc.save({...saved,progress:true,delivery:'on_change'});
 assert.equal(prompts,0);
 await svc.toggle(id,true);
 assert.equal(prompts,1);
 await svc.toggle(id,false);
 assert.equal(prompts,1);
});
test('A broken reminder reply is never shown as an empty list and duplicate identifiers cannot cancel a different item',async()=>{
 const good={id:1,when:at+60000,title:'Water'};
 let cancelled=0;
 let data=[good];
 const service=new PersonalReminders({list:async()=>data,create:async()=>1,cancel:async()=>{cancelled++;}},()=>at);
 for(const invalid of [null as unknown as typeof data,[{...good,id:-1}],[{...good,when:NaN}],[{...good,title:' '}],[good,good]]){
   data=invalid;
   await assert.rejects(service.list(),(error:unknown)=>error instanceof ReminderError&&error.reason==='service');
   await assert.rejects(service.cancel(good));
 }
 assert.equal(cancelled,0);
 data=[];assert.deepEqual(await service.list(),[]);
 data=[good];assert.deepEqual(await service.list(),[good]);
 await service.cancel(good);assert.equal(cancelled,1);
});
