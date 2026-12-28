import test from 'node:test';
import assert from 'node:assert/strict';
import { PersonalReminders,PersonalReminder,ReminderError,reminderTools } from '../../../entry/src/main/ets/core/pang/tasks/personalReminders';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { chatToolNames } from '../../../entry/src/main/ets/core/foundation/chatTools';
import { parseDateTime } from '../../../entry/src/main/ets/core/pang/tasks/schedule';
function fixture(){
  let visible=true,approved=true,now=parseDateTime('2027-01-02 09:00'),id=0;
  const rows=new Map<number,PersonalReminder>(),prompts:string[]=[];
  const port={async list(){return [...rows.values()];},async create(when:number,title:string){rows.set(++id,{id,title,when});return id;},async cancel(id:number){rows.delete(id);}};
  const open=()=>new PersonalReminders(port,()=>now);
  const service=open(),tools=reminderTools(service,async label=>{prompts.push(label);return approved;},()=>visible,[]);
  const execute=(name:string,args:Record<string,unknown>)=>tools.device.execute(name,args,new RunControl());
  return {open,service,rows,prompts,execute,show:(v:boolean)=>{visible=v;},allow:(v:boolean)=>{approved=v;},advance:()=>{now+=2*3600000;}};
}
const ask={title:'Meeting',when:'2027-01-02 10:00'};
test('a system reminder survives reopening, expires by time and can only cancel the matching PANG reminder',async()=>{
  const f=fixture(),item=await f.service.create(ask.title,ask.when);
  assert.deepEqual(await f.open().list(),[item]);
  await assert.rejects(f.open().cancel({...item,title:'other'}));assert.equal(f.rows.size,1);
  await f.open().cancel(item);assert.deepEqual(await f.service.list(),[]);
  await f.service.create(ask.title,ask.when);f.advance();assert.deepEqual(await f.open().list(),[]);
  await assert.rejects(f.service.create(ask.title,ask.when));
  await assert.rejects(f.service.create('','2028-01-02 10:00'));
});
test('chat reminder create, list, cancel each require visible confirmed action and respect per-tool switches',async()=>{
  const f=fixture();
  f.show(false);assert.equal((await f.execute('set_reminder',ask)).ok,false);assert.equal(f.prompts.length,0);
  f.show(true);f.allow(false);assert.equal((await f.execute('set_reminder',ask)).ok,false);assert.equal(f.rows.size,0);
  f.allow(true);const created=await f.execute('set_reminder',ask);assert.equal(created.ok,true);
  assert.deepEqual(created.data,{...ask,id:1});
  assert.deepEqual((await f.execute('list_reminders',{})).data?.reminders,[created.data]);
  f.allow(false);assert.equal((await f.execute('list_reminders',{})).data,undefined);
  assert.equal((await f.execute('cancel_reminder',{id:1})).ok,false);assert.equal(f.rows.size,1);
  f.allow(true);assert.equal((await f.execute('cancel_reminder',{id:1})).ok,true);assert.equal(f.rows.size,0);
  const partial=reminderTools(f.service,async()=>true,()=>true,['set_reminder']);
  assert.deepEqual(chatToolNames(partial.definitions),['list_reminders','cancel_reminder']);
  assert.equal((await partial.device.execute('set_reminder',ask,new RunControl())).ok,false);
  const cancelled=new RunControl();
  const changed=reminderTools(f.service,async()=>{cancelled.stop();return true;},()=>true,[]);
  await assert.rejects(changed.device.execute('set_reminder',ask,cancelled));assert.equal(f.rows.size,0);
});

test('a reminder longer than 120 characters survives both the settings and the approved chat paths intact',async()=>{
  const f=fixture(),long='预约 📌 次日办结 '.repeat(100)+'end';
  const first=await f.service.create(long,ask.when);
  assert.equal(first.title,long);
  assert.deepEqual(await f.open().list(),[first]);
  await f.open().cancel(first);
  const second=await f.execute('set_reminder',{...ask,title:long});
  assert.deepEqual(second.data,{...ask,id:2,title:long});
  assert.equal((await f.open().list())[0].title,long);
  assert.equal((await f.execute('cancel_reminder',{id:2})).ok,true);
  assert.deepEqual(await f.open().list(),[]);
});
test('input errors identify the invalid field and confirmation rechecks time before publishing',async()=>{
  const f=fixture();
  for(const [title,when,reason] of [['',ask.when,'title'],['first\nsecond',ask.when,'title'],
    ['title','invalid','time'],['title','2027-02-29 10:00','time'],['title','2027-01-02 09:00','past']]){
    await assert.rejects(f.service.create(title,when),e=>e instanceof ReminderError&&e.reason===reason);
  }
  const ready=f.service.prepare(ask.title,ask.when);
  f.advance();
  await assert.rejects(f.service.create(ready.title,ask.when),e=>e instanceof ReminderError&&e.reason==='past');
  assert.equal(f.rows.size,0);
});
test('a reminder title retains its exact case and a case-only mismatch cannot cancel it',async()=>{
  const f=fixture();
  const row=await f.service.create('F11 check notes',ask.when);
  assert.equal((await f.open().list())[0].title,'F11 check notes');
  await assert.rejects(f.open().cancel({...row,title:'f11 check notes'}));
  assert.deepEqual(await f.open().list(),[row]);
  await f.open().cancel(row);
  assert.deepEqual(await f.open().list(),[]);
});
