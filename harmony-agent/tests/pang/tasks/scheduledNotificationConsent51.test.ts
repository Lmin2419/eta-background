// ScheduledTaskEditorScreen.kt save path @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import {newTask,ScheduledTasks} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import type {ScheduleHost} from '../../../entry/src/main/ets/core/pang/tasks/taskRun';
import * as notifications from '../../../entry/src/main/ets/core/pang/tasks/taskNotificationAccess';
import * as wifi from '../../../entry/src/main/ets/core/pang/tasks/wifiSchedule';
import {scheduleNotice} from '../../../entry/src/main/ets/core/pang/tasks/scheduleNotice';

const source=transpileModule(readFileSync('entry/src/main/ets/platform/ScheduledEnvironment.ets','utf8'),
 {compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
const at=new Date(2026,9,2,9).getTime();
function draft(){return {...newTask(at),profileId:'p',model:'chosen',name:'Report',prompt:'Observe'};}
function fixture(){
 const state={enabled:false,grant:false,denied:false,requests:0,settings:0,raw:'',logs:[] as string[]};
 const manager={
  isNotificationEnabledSync:()=>state.enabled,isNotificationEnabled:async()=>state.enabled,
  requestEnableNotification:async()=>{
    state.requests++;
    if(state.denied)throw {code:1600004};
    state.enabled=state.grant;
  }
 };
 const modules:Record<string,object>={
  '@kit.ArkData':{},'@kit.AbilityKit':{},'@kit.NotificationKit':{notificationManager:manager},
  './SettingsPermissions':{openTaskNotificationSettings:async()=>{state.settings++;}},
  './PrivateNotification':{},'@ohos.batteryInfo':{},'@ohos.wifiManager':{},
  '../core/pang/tasks/wifiSchedule':wifi,'../core/pang/tasks/taskNotificationAccess':notifications
 };
 const target={} as {ScheduledEnvironment:new(ctx:object,chats:object,logs:object)=>ScheduleHost};
 runInNewContext(source,{exports:target,require:(id:string)=>{assert.ok(Object.hasOwn(modules,id),id);return modules[id];},Error});
 const store={read:async()=>state.raw,write:async(raw:string)=>{state.raw=raw;}};
 async function open(){
   const host=new target.ScheduledEnvironment({},{},{record:(_kind:string,event:string)=>state.logs.push(event)});
   const svc=new ScheduledTasks(store,()=>'row',async()=>'',undefined,()=>at,host);
   await svc.load();svc.refreshHealth();return svc;
 }
 return {state,open};
}

test('normal task save checks notification state without launching a system prompt, initial state and restart are passive',async()=>{
 const {state,open}=fixture();let svc=await open();
 assert.equal(state.requests,0);assert.equal(state.settings,0);
 const id=await svc.save(draft());
 assert.equal(state.requests,0);assert.equal(svc.snapshot().notificationsOff,true);assert.equal(svc.snapshot().error,'');
 svc=await open();assert.equal(state.requests,0);
 const saved=svc.snapshot().tasks[0];
 assert.equal(saved.id,id);assert.equal(saved.enabled,true);assert.equal(saved.name,'Report');
 await svc.save({...saved,name:'Updated'});assert.equal(state.requests,0);
 await svc.openNotifications();assert.equal(state.settings,1);
});
test('enabling progress or restoring notification delivery asks once, existing permission does not prompt again',async()=>{
 for(const already of [true,false]){
  const {state,open}=fixture();state.enabled=already;state.grant=true;
  const svc=await open();
  await svc.save({...draft(),delivery:'silent'});
  assert.equal(state.requests,0);
  await svc.save({...svc.snapshot().tasks[0],delivery:'always'});
  assert.equal(state.requests,already?0:1);assert.equal(svc.snapshot().notificationsOff,false);
  await svc.save({...svc.snapshot().tasks[0],progress:true});
  assert.equal(state.requests,already?0:1);
  assert.equal(svc.snapshot().error,'');
 }
});
test('explicit progress request denied by result or exception leaves a saved enabled task and restart never prompts',async()=>{
 for(const denied of [true,false]){
   const {state,open}=fixture();state.denied=denied;
   let svc=await open();const id=await svc.save({...draft(),progress:true});
   assert.equal(state.requests,1);assert.equal(scheduleNotice(svc.snapshot().error),'permission');
   assert.equal(svc.snapshot().tasks[0].id,id);assert.ok(!state.logs.includes('scheduled.save'));
   svc=await open();
   assert.equal(state.requests,1);assert.equal(svc.snapshot().notificationsOff,true);
   assert.equal(svc.snapshot().tasks[0].enabled,true);assert.equal(svc.snapshot().tasks[0].progress,true);
   state.enabled=true;svc.refreshHealth();assert.equal(svc.snapshot().notificationsOff,false);
 }
});

test('a later settings grant clears the refusal without touching the saved notification choice',async()=>{
 const {state,open}=fixture();const svc=await open();
 await svc.save({...draft(),progress:true});assert.equal(state.requests,1);
 assert.equal(scheduleNotice(svc.snapshot().error),'permission');
 state.enabled=true;svc.refreshHealth();
 assert.equal(svc.snapshot().error,'');assert.equal(svc.snapshot().notificationsOff,false);
 assert.equal(svc.snapshot().tasks[0].progress,true);assert.equal(state.requests,1);
});
