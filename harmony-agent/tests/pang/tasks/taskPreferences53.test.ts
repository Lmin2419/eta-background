// First-use data, pane persistence and task notification health @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import {ScheduledTasks} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import type {ScheduleHost} from '../../../entry/src/main/ets/core/pang/tasks/taskRun';
import type {DesktopIntroStore} from '../../../entry/src/main/ets/core/foundation/controller';

test('asynchronous preferences preserve desktop and schedule tips independently across launches',async()=>{
  const prefs=new Map<string,boolean>(),flushes:string[]=[];
  const store={get:async(k:string)=>prefs.get(k)??false,put:async(k:string,value:boolean)=>{prefs.set(k,value);},
    flush:async()=>{flushes.push('flushed');}};
  const ark={preferences:{getPreferences:async(_:object,{name}:{name:string})=>{
    assert.equal(name,'pang-first-use');return store;
  }}};
  const platform=(name:string)=>{
    const source=transpileModule(readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8'),
      {compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
    const target={} as {DesktopIntro:new(ctx:object)=>DesktopIntroStore,ScheduledEnvironment:new(ctx:object)=>ScheduleHost};
    runInNewContext(source,{exports:target,require:(id:string)=>id==='@kit.ArkData'?ark:{}});
    return target;
  };
  const desktop=platform('DesktopIntro').DesktopIntro,schedule=platform('ScheduledEnvironment').ScheduledEnvironment;
  for(const first of [true,false]){
    const desk=new desktop({}),tasks=new schedule({});
    await desk.prepare!();await tasks.prepareIntro!();
    assert.equal(desk.seen(),!first);assert.equal(tasks.firstVisit!(),first);
    if(first)await desk.markSeen();
    assert.equal(tasks.firstVisit!(),false);
    assert.equal(desk.seen(),true);
    assert.deepEqual([...prefs.keys()].sort(),['desktop','schedule']);
    assert.equal(flushes.length,2);
  }
});

test('a delayed health read cannot erase newer permission state or an error, and retry recovers',async()=>{
  let resolve:(enabled:boolean)=>void=()=>{};
  const host:ScheduleHost={checkNotifications:()=>new Promise<boolean>(done=>{resolve=done;})};
  const svc=new ScheduledTasks({read:async()=>'',write:async()=>{}},()=>'id',async()=>'',undefined,Date.now,host);
  await svc.load();
  const earlier=svc.checkHealth();
  host.checkNotifications=async()=>false;await svc.checkHealth();resolve(true);await earlier;
  assert.equal(svc.snapshot().notificationsOff,true);
  host.checkNotifications=async()=>{throw Error('denied');};await svc.checkHealth();
  assert.equal(svc.snapshot().error,'NOTIFICATION_CHECK');
  host.checkNotifications=async()=>true;await svc.checkHealth();
  assert.equal(svc.snapshot().notificationsOff,false);assert.equal(svc.snapshot().error,'');
});
