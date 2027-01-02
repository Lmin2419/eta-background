// Cancellation.kt, DesktopBridgeClient and ScheduledTaskRunner @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {setImmediate as flush} from 'node:timers/promises';
import {DeskPeer} from '../desktop/deskPeer';
import {newTask,ScheduledTasks} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import {probeSpeech} from '../../../entry/src/main/ets/core/speech/systemSpeechProbe';
import type {VoiceDevice} from '../../../entry/src/main/ets/core/speech/voiceSession';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {Subagents} from '../../../entry/src/main/ets/core/pang/tools/subagents';
import {stageAttachmentSelection} from '../../../entry/src/main/ets/core/pang/media/attachmentBatch';
import {ImageStudio,ImagePort,STUDIO_FAILURES} from '../../../entry/src/main/ets/core/pang/media/imageGen';

test('a retired heartbeat cannot disconnect the background connection, but failure on the current loop still drops it',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());t.mock.timers.enable({apis:['setTimeout']});
  const client=await peer.open();let ping=0;
  peer.reply=req=>{
    if(req.op!=='ping')return;
    if(++ping===1)client.foreground(false);
    return null;
  };
  t.mock.timers.tick(15000);await flush();
  assert.equal(ping,1);assert.equal(client.snapshot().online,true);assert.equal(client.snapshot().error,'');
  t.mock.timers.tick(60000);await flush();
  assert.equal(ping,2);assert.equal(client.snapshot().online,false);
});
test('an explicit abort stops the task without starting its successor, notifications or failure counter',async()=>{
  let serial=0,raw='',failure=Error('CANCELLED');
  const logs:string[]=[],calls:string[]=[];
  const svc=new ScheduledTasks({read:async()=>raw,write:async value=>{raw=value;}},()=>String(++serial),
    async task=>{calls.push(task.name);throw failure;},undefined,Date.now,
    {log:event=>logs.push(event),notify:async()=>{logs.push('notified');}});
  await svc.load();svc.foreground(true);
  try{
    const draft={...newTask(),name:'B',prompt:'Test',model:'test',profileId:'p'};
    const then=await svc.save(draft),id=await svc.save({...draft,name:'A',then});
    await svc.run(id);const task=svc.snapshot().tasks[1];
    assert.equal(task.history[0].status,'stopped');assert.equal(task.failures,0);assert.deepEqual(logs,[]);
    assert.deepEqual(calls,['A']);
    failure=Error('connection closed');await svc.run(id);
    assert.equal(svc.snapshot().tasks[1].failures,1);assert.equal(svc.snapshot().tasks[1].history[0].status,'failed');
    assert.deepEqual(logs,['scheduled.request','notified']);assert.deepEqual(calls,['A','A']);
  }finally{svc.foreground(false);}
});
test('cancelling a reminder update releases the editor and preserves the saved plan, while other failures are diagnosed',async()=>{
  let error:Error|undefined,raw='';
  const logs:string[]=[];
  const svc=new ScheduledTasks({read:async()=>raw,write:async value=>{raw=value;}},()=>'id',async()=>'',{
    publish:async()=>{if(error)throw error;return 3;},cancel:async()=>{}
  },Date.now,{log:event=>logs.push(event)});
  await svc.load();const id=await svc.save({...newTask(),name:'A',prompt:'Test',model:'example',profileId:'profile'});
  const old=raw,updated={...svc.snapshot().tasks[0],id,remind:true};
  error=Error('CANCELLED');await assert.rejects(svc.save(updated),e=>e===error);
  assert.equal(raw,old);assert.deepEqual(logs,[]);
  error=Error('service');await assert.rejects(svc.save(updated),e=>e===error);
  assert.equal(raw,old);assert.deepEqual(logs,['scheduled.alarm.publish']);
  error=undefined;await svc.save(updated);assert.equal(svc.snapshot().tasks[0].alarm,3);
});
test('voice probe releases on explicit device abort while still reporting microphone refusal',async()=>{
  let cancel=0,error=Object.assign(Error('interrupted'),{name:'AbortError'});
  const device:VoiceDevice={available:true,cloudAvailable:true,async start(){throw error;},cancel(){cancel++;},
    foreground(){},async speak(){},async finish(){},pause(){},resume(){},stopSpeaking(){}};
  assert.equal(await probeSpeech(device,new RunControl(),()=>{}),undefined);
  error=Object.assign(Error('denied'),{code:201});
  assert.deepEqual(await probeSpeech(device,new RunControl(),()=>{}),{outcome:'refused'});assert.equal(cancel,2);
});
test('child session cancellation propagates separately from unavailable data, and retry can read',async()=>{
  let error:Error|undefined=Error('CANCELLED');
  const children=new Subagents({read:async()=>{if(error)throw error;return '';},write:async()=>{}});
  await assert.rejects(children.load(),e=>e===error);
  await assert.rejects(children.ensureReadable(),e=>e===error);
  error=Error('ordinary error');await assert.rejects(children.ensureReadable(),/SUBAGENTS_UNAVAILABLE/);
  error=undefined;await children.ensureReadable();
});
test('picker cancellation releases temporary storage and stays silent, malformed selection still reports a safe error',async()=>{
  let released=0;
  const run=(cause:Error)=>stageAttachmentSelection(async()=>{throw cause;},async()=>{},async()=>{released++;});
  assert.deepEqual(await run(Error('CANCELLED')),[]);assert.equal(released,1);
  await assert.rejects(run(Error('document unavailable')),/附件读取失败/);assert.equal(released,2);
});
test('cancelled image settings read cannot create an empty saved gallery, and retry recovers',async()=>{
  let cause:Error|undefined=Error('CANCELLED'),writes=0;
  const studio=new ImageStudio({read:async()=>{if(cause)throw cause;return '';},write:async()=>{writes++;}},
    {get:async()=>'',put:async()=>{},remove:async()=>{}},{} as ImagePort,()=>'id');
  await studio.load();assert.equal(studio.snapshot().loaded,false);assert.equal(studio.snapshot().error,'');
  assert.equal(studio.snapshot().loadCancelled,true);
  cause=Error('bad data');await studio.load();assert.equal(studio.snapshot().error,STUDIO_FAILURES.load);
  assert.equal(studio.snapshot().loadCancelled,undefined);
  cause=undefined;await studio.load();assert.equal(studio.snapshot().loaded,true);assert.equal(writes,0);
});
