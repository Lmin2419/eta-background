// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/ScheduledTaskRepository.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import test from 'node:test';
import { ScheduledTasks,newTask,ScheduledTask } from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';

const now=Date.UTC(2031,2,10,9,0);
const draft={...newTask(now),name:'Plan',prompt:'preview only',model:'model',profileId:'preview'};
const row:ScheduledTask={...draft,id:'plan',next:now,failures:0,history:[]};

function fixture(){
 let value='',denied=false,failWrite=false,runs=0,writes=0,permissions=0,wifiReads=0;
 const log:string[]=[];
 const store={async read(){if(denied)throw Error('private');return value;},
   async write(next:string){if(failWrite)throw Error('private');value=next;writes++;}};
 const open=()=>new ScheduledTasks(store,()=> 'another',async()=>{runs++;return 'answer';},undefined,()=>now,{
   async permission(){permissions++;return true;},
   listen(){wifiReads++;return ()=>{};},
   log:stage=>log.push(stage)
 });
 return {open,log,set:(raw:string)=>{value=raw;},deny:(on:boolean)=>{denied=on;},lock:(on:boolean)=>{failWrite=on;},
   stats:()=>({value,runs,writes,permissions,wifiReads})};
}

test('unreadable or malformed plans never run, request permissions, subscribe to Wi-Fi or overwrite stored tasks',async()=>{
 const data=fixture();
 for(const malformed of [null,{},[null],[row,row],[{...row,enabled:'false'}],[{...row,next:'not a date'}],
  [{...row,model:null}],[{...row,alarm:-1}],[{...row,history:[{at:now,status:'completed'}]}],
  [{...row,schedule:{...row.schedule,kind:'wifi',ssid:'Example',quiet:null},next:null}],
  [{...row,mcpTools:'false'}],[{...row,schedule:{...row.schedule,kind:'weekly',days:[]}}]]){
   const raw=JSON.stringify(malformed);data.set(raw);const tasks=data.open();
   await tasks.load();tasks.foreground(true);
   try{
    await tasks.checkDue();
    assert.equal(tasks.snapshot().loaded,false);assert.deepEqual(tasks.snapshot().tasks,[]);
    await assert.rejects(tasks.save(draft));
    assert.deepEqual(data.stats(),{value:raw,runs:0,writes:0,permissions:0,wifiReads:0});
   }finally{tasks.foreground(false);}
 }
});

test('first open, denied read, failed retry and recovery retain the original list, restoring interrupted runs only after a durable write',async()=>{
 const data=fixture();const tasks=data.open();
 await tasks.load();assert.equal(tasks.snapshot().loaded,true);assert.deepEqual(tasks.snapshot().tasks,[]);
 const record={...row,enabled:false,next:null,history:[{source:'manual',at:now-500,status:'running',summary:''}]};
 const raw=JSON.stringify([record]);data.set(raw);
 data.deny(true);await tasks.load();
 assert.equal(tasks.snapshot().loaded,false);assert.equal(tasks.snapshot().readFailures,1);
 await tasks.load();assert.equal(tasks.snapshot().readFailures,2);
 data.deny(false);data.lock(true);await tasks.load();
 assert.equal(tasks.snapshot().readFailures,3);assert.equal(data.stats().value,raw);
 data.lock(false);await tasks.load();
 assert.equal(tasks.snapshot().loaded,true);assert.equal(tasks.snapshot().error,'');
 assert.equal(tasks.snapshot().tasks[0].history[0].status,'failed');
 const again=data.open();await again.load();assert.deepEqual(tasks.snapshot().tasks,again.snapshot().tasks);
 assert.equal(data.stats().runs,0);assert.equal(data.stats().writes,1);
 assert.ok(data.log.includes('scheduled.load.read'));
 assert.ok(data.log.includes('scheduled.load.reconcile'));
 assert.doesNotMatch(data.log.join(' '),/private|preview only|Example/);
});

test('failed refresh clears stale Wi-Fi subscriptions and blocks writes until a successful reread',async()=>{
 const data=fixture(),tasks=data.open();
 data.set(JSON.stringify([{...row,schedule:{...row.schedule,kind:'wifi',ssid:'Home'},next:null}]));
 await tasks.load();tasks.foreground(true);
 try{
   assert.equal(data.stats().wifiReads,1);
   data.deny(true);await tasks.load();await tasks.wifiConnected('Home');
   assert.deepEqual(tasks.snapshot().tasks,[]);assert.equal(data.stats().runs,0);
   await assert.rejects(tasks.save(draft));assert.equal(data.stats().writes,0);
   data.deny(false);await tasks.load();assert.equal(data.stats().wifiReads,2);
   await tasks.wifiConnected('Home');assert.equal(data.stats().runs,1);
 }finally{tasks.foreground(false);}
});

test('task titles retain the exact typed case through saving and reopening',async()=>{
 const data=fixture(),tasks=data.open();
 await tasks.load();
 await tasks.save({...draft,name:'Daily summary'});
 assert.equal(tasks.snapshot().tasks[0].name,'Daily summary');
 const reopened=data.open();
 await reopened.load();
 assert.equal(reopened.snapshot().tasks[0].name,'Daily summary');
});

test('only the read recovery list is reachable from the home controller until retry restores a valid plan',async()=>{
 const data=fixture();const service=data.open();const c=previewController();
 c.ports.scheduled=service;
 data.set(JSON.stringify([{...row,enabled:false,next:null}]));data.deny(true);
 try{
  await c.initialize();assert.equal(service.snapshot().readFailures,1);
  assert.equal(c.openLinePage('ScheduledTasks'),true);
  assert.equal(c.openLinePage('ScheduledTaskEditor'),false);
  assert.equal(c.openLinePage('ScheduledTaskDetail','plan'),false);
  await service.load();assert.equal(service.snapshot().readFailures,2);
  assert.equal(c.openLinePage('ScheduledTaskEditor','plan'),false);
  data.deny(false);await service.load();
  assert.equal(c.openLinePage('ScheduledTaskDetail','plan'),true);c.back();c.back();
  assert.equal(c.openLinePage('ScheduledTasks'),true);
  assert.equal(c.openLinePage('ScheduledTaskEditor','plan'),true);
  assert.equal(data.stats().writes,0);
 }finally{c.foreground(false);}
});
