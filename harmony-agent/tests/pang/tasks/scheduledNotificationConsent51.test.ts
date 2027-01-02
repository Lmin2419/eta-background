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
function fixture(wifiManager:object={}){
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
  './PrivateNotification':{},'@ohos.batteryInfo':{},'@ohos.wifiManager':{default:wifiManager},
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

test('the Wi-Fi adapter stays idle on startup, reads only on demand and never persists a queried name', async()=>{
 for(const [answer,error] of [[{},'disabled'],[undefined,'disabled'],[{ssid:'<unknown ssid>'},'disabled'],
                              [{code:201},'denied'],[{code:801},'unsupported'],[{code:2501000},'failed'],
                              [{ssid:'"Sample network"'},'']] as const){
  const calls:string[]=[];
  const {state,open}=fixture({
   isWifiActive:()=>{calls.push('enabled');return true;},
   getLinkedInfo:async()=>{calls.push('read');if(answer&&'code' in answer)throw answer;return answer;},
   on:()=>calls.push('subscribe')
  });
  const svc=await open();svc.foreground(true);
  try{
   await svc.save(draft());
   assert.deepEqual(calls,[]);
   if(error){
    await assert.rejects(svc.currentWifi(),(cause:Error)=>cause.message===wifi.wifiNotice(error));
    assert.ok(state.logs.includes('scheduled.wifi.read.'+error));
   }else assert.equal(await svc.currentWifi(),'Sample network');
   assert.deepEqual(calls,['enabled','read']);
   assert.ok(!state.raw.includes('Sample network')&&!state.logs.join().includes('Sample network'));
  }finally{svc.foreground(false);}
 }
});

test('a rejected subscription cannot read a name through a leftover system callback',async()=>{
 const callbacks:Array<(status:number)=>void>=[];
 let reads=0,closed=0;
 const {state,open}=fixture({
  isWifiActive:()=>true,
  getLinkedInfo:async()=>{reads++;return {ssid:'Unexpected network'};},
  on:(event:string,callback:(status:number)=>void)=>{
   assert.equal(event,'wifiConnectionChange');callbacks.push(callback);
   throw {code:201};
  },
  off:(event:string,callback:(status:number)=>void)=>{
   assert.equal(event,'wifiConnectionChange');assert.equal(callback,callbacks[closed]);closed++;
   throw {code:801};
  }
 });
 const svc=await open();svc.foreground(true);
 try{
  await svc.save({...draft(),schedule:{...draft().schedule,kind:'wifi',ssid:'Example',cooldown:15}});
  assert.ok(callbacks.length>0);
  assert.equal(scheduleNotice(svc.snapshot().error),'wifi_denied');
  for(const callback of callbacks)callback(1);
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(reads,0);assert.equal(closed,callbacks.length);
  assert.ok(state.logs.includes('scheduled.wifi.listen.denied'));
  assert.ok(state.logs.includes('scheduled.wifi.unsubscribe'));
  assert.ok(!state.raw.includes('Unexpected network'));
 }finally{svc.foreground(false);}
});

test('Wi-Fi disconnection, background and a late event after detach discard a pending network read',async()=>{
 let listener!:(status:number)=>void,finish!:(value:{ssid:string})=>void;
 let reads=0,closed=0;
 const {state,open}=fixture({
  isWifiActive:()=>true,
  getLinkedInfo:()=>{reads++;return new Promise(resolve=>{finish=resolve;});},
  on:(_event:string,callback:(status:number)=>void)=>{listener=callback;},
  off:(_event:string,callback:(status:number)=>void)=>{assert.equal(callback,listener);closed++;}
 });
 const svc=await open();svc.foreground(true);
 try{
  await svc.save({...draft(),schedule:{...draft().schedule,kind:'wifi',ssid:'Example',cooldown:15}});
  assert.equal(reads,0);
  listener(0);assert.equal(reads,0);
  listener(1);listener(0);finish({ssid:'Example'});
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(svc.snapshot().tasks[0].history.length,0);
  listener(1);svc.foreground(false);finish({ssid:'Example'});
  listener(1);await new Promise(resolve=>setImmediate(resolve));
  assert.equal(reads,2);assert.equal(closed,1);
  assert.equal(svc.snapshot().tasks[0].history.length,0);
  assert.ok(!state.logs.join().includes('Example'));
 }finally{svc.foreground(false);}
});

test('notification preference ignores old IPC replies, treats empty and failed reads as unknown and stops on exit',async()=>{
 const reader=new notifications.NotificationStatusReader();
 const seen:(boolean|undefined)[]=[];
 const apply=(value:boolean|undefined)=>{seen.push(value);};
 let grant=(_value:boolean)=>{};
 const slow=()=>new Promise<boolean>(resolve=>{grant=resolve;});
 const first=reader.read(slow,apply);
 assert.deepEqual(seen,[]);
 await reader.read(async()=>false,apply);
 grant(true);await first;
 assert.deepEqual(seen,[false]);
 await reader.read(async()=>Promise.reject(Error('permission refused')),apply);
 await reader.read(async()=>undefined as unknown as boolean,apply);
 await reader.read(async()=>true,apply);
 const stale=reader.read(slow,apply);
 reader.close();grant(false);await stale;
 assert.deepEqual(seen,[false,undefined,undefined,true]);
});
