// Exercise the production chat-notification adapter and privacy mask with a local SDK substitute.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import { ChatNotifications,ChatNoticeDriver } from '../../../entry/src/main/ets/core/notices/chatNotifications';
import * as privacy from '../../../entry/src/main/ets/core/notices/privateNotification';
import * as access from '../../../entry/src/main/ets/core/pang/tasks/taskNotificationAccess';
import { TaskLedger } from '../../../entry/src/main/ets/core/runtime';
import type { NoticeView } from '../../../entry/src/main/ets/core/notifications';

const view:NoticeView={id:42,conversationId:'sample',runId:'local',token:'local-example',title:'Chat',text:'preparing',
 terminal:false,actions:[{name:'stop',label:'Stop',input:false}],alert:false,updateOnly:false};
function storage(){
 let raw='';
 return {read:async()=>raw,write:async(next:string)=>{raw=next;}};
}
function fixture(){
 const state={requests:0,enabled:false,active:true,locked:false,app:'example',label:'',title:'Local topic',published:0};
 const log:string[]=[];
 const screenLock={isScreenLocked:async():Promise<unknown>=>state.locked};
 const power={isActive:():unknown=>state.active};
 const manager={
   isNotificationEnabled:async():Promise<unknown>=>state.enabled,
   requestEnableNotification:async()=>{state.requests++;state.enabled=true;},
   getActiveNotifications:async():Promise<unknown>=>[],
   publish:async(card:{content:{normal:{title:string}}})=>{state.published++;state.label=card.content.normal.title;},
   cancel:async()=>{},SlotType:{CONTENT_INFORMATION:1,SERVICE_INFORMATION:2},ContentType:{NOTIFICATION_CONTENT_BASIC_TEXT:1}
 };
 const wantAgent={getWantAgent:async():Promise<unknown>=>({}),OperationType:{START_ABILITY:1},WantAgentFlags:{UPDATE_PRESENT_FLAG:2}};
 const bundleManager={BundleFlag:{GET_BUNDLE_INFO_WITH_APPLICATION:1},getBundleInfoForSelfSync:()=>({name:state.app})};
 const resources={getStringSync:(id:string)=>id};
 const ports:Record<string,unknown>={
   '@kit.NotificationKit':{notificationManager:manager},
   '@kit.AbilityKit':{wantAgent,bundleManager},
   '@kit.BasicServicesKit':{deviceInfo:{sdkApiVersion:26},screenLock,power,systemDateTime:{TimeType:{STARTUP:1},getUptime:()=>1}},
   '../core/notices/privateNotification':privacy,
   '../core/pang/tasks/taskNotificationAccess':access
 };
 function load<T>(file:string):T{
   const src=readFileSync(new URL('../../../entry/src/main/ets/platform/'+file+'.ets',import.meta.url),'utf8');
   const code=transpileModule(src,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
   const target={};
   runInNewContext(code,{exports:target,require:(name:string)=>{assert.ok(Object.hasOwn(ports,name));return ports[name];},
     $r:(id:string)=>({id}),Error,setTimeout});
   return target as T;
 }
 ports['./PrivateNotification']=load('PrivateNotification');
 const mod=load<{ChatNoticeDriver:new(context:()=>object,title:()=>string,allowed:()=>boolean)=>ChatNoticeDriver}>('ChatNoticeDriver');
 const driver=new mod.ChatNoticeDriver(()=>({resourceManager:resources}),()=>state.title,()=>false);
 const ledgerData=storage(),pref=storage();
 let id=0;
 async function reopen(){
   const ledger=new TaskLedger(ledgerData,()=>String(++id).padStart(20,'0'));
   await ledger.load();
   const notices=new ChatNotifications(ledger,pref,driver,()=>{},undefined,stage=>log.push(stage));
   await notices.load();await notices.flush();
   return {ledger,notices};
 }
 return {driver,state,resources,wantAgent,power,screenLock,manager,log,pref,reopen};
}

test('first open stays quiet, explicit denial stays off, late grant survives a new ledger and driver request failures remain distinct',async()=>{
 const f=fixture(),{notices}=await f.reopen();
 assert.equal(notices.enabled,false);assert.equal(f.state.requests,0);assert.equal(f.state.published,0);
 const grant=f.manager.requestEnableNotification;
 f.manager.requestEnableNotification=async()=>{f.state.requests++;throw {code:1600004,message:'private'};};
 await notices.toggle();assert.equal(f.state.requests,1);assert.equal(notices.enabled,false);
 assert.equal(notices.busy,false);assert.equal(notices.failed,true);assert.deepEqual(f.log,['notification.permission.denied']);
 const second=await f.reopen();assert.equal(second.notices.enabled,false);assert.equal(f.state.requests,1);
 f.manager.requestEnableNotification=async()=>{f.state.requests++;throw Error('private');};
 await second.notices.toggle();assert.equal(f.log.at(-1),'notification.permission.request');
 assert.equal(await f.pref.read(),'');assert.equal(second.notices.enabled,false);
 f.manager.requestEnableNotification=grant;
 await second.notices.toggle();assert.equal(second.notices.enabled,true);assert.equal(second.notices.failed,false);
 assert.equal(await f.pref.read(),'1');assert.equal(f.state.requests,3);
 const third=await f.reopen();assert.equal(third.notices.enabled,true);assert.equal(f.state.requests,3);
 assert.equal(await f.driver.request(),true);assert.equal(f.state.requests,3);
 await third.notices.toggle();assert.equal((await f.reopen()).notices.enabled,false);assert.equal(f.state.requests,3);
 assert.doesNotMatch(f.log.join(','),/private/);
});

test('missing permission results never prompt, malformed active lists never mark posted cards as dismissed',async()=>{
 const f=fixture();
 f.manager.isNotificationEnabled=async()=>undefined;
 await assert.rejects(f.driver.request(),{message:'NOTIFICATION_SERVICE'});
 assert.equal(f.state.requests,0);
 f.manager.isNotificationEnabled=async()=>true;
 const {notices,ledger}=await f.reopen();await notices.toggle();
 const progress={id:'run',conversationId:'sample',status:'running' as const,phase:'preparing'};
 notices.observe(progress);await notices.flush();assert.equal(f.state.published,1);
 const card=ledger.list()[0];assert.ok(card.posted);assert.equal(card.dismissed,false);
 for(const value of [undefined,null,[null],[{}],[{id:'5'}],[{id:NaN}]]){
   f.manager.getActiveNotifications=async()=>value;
   await assert.rejects(f.driver.activeIds(),{message:'NOTIFICATION_SERVICE'});
   const reopened=await f.reopen();assert.equal(reopened.notices.failed,true);
   assert.equal(reopened.ledger.list()[0].dismissed,false);
 }
 f.manager.getActiveNotifications=async()=>[{id:card.notificationId}];
 const resumed=await f.reopen();
 assert.equal(resumed.ledger.list()[0].dismissed,false);assert.equal(resumed.notices.failed,false);
 f.manager.getActiveNotifications=async()=>[];
 assert.equal((await f.reopen()).ledger.list()[0].dismissed,true);
});

test('a revoked permission, invalid destination, blank face or missing button cannot publish a broken card',async()=>{
 const f=fixture();
 await assert.rejects(f.driver.publish(view),{message:'disabled'});assert.equal(f.state.requests,0);
 f.state.enabled=true;f.state.app='   ';
 await assert.rejects(f.driver.publish(view),{message:'NOTIFICATION_SERVICE'});
 f.state.app='example';
 const get=f.wantAgent.getWantAgent;f.wantAgent.getWantAgent=async()=>undefined;
 await assert.rejects(f.driver.publish(view),{message:'NOTIFICATION_SERVICE'});
 f.wantAgent.getWantAgent=get;
 f.resources.getStringSync=()=> ' ';
 await assert.rejects(f.driver.publish(view),{message:'NOTIFICATION_SERVICE'});
 f.resources.getStringSync=id=>id.endsWith('action_stop')?'':id;
 await assert.rejects(f.driver.publish(view),{message:'NOTIFICATION_SERVICE'});
 assert.equal(f.state.published,0);
 f.resources.getStringSync=id=>id;f.state.title='  ';
 await f.driver.publish({...view,showOnLockScreen:true});assert.equal(f.state.label,view.title);
 assert.equal(f.state.published,1);
});

test('unknown screen states never trigger a banner and retain a public face, and publish errors surface without raw details',async()=>{
 const f=fixture();f.state.enabled=true;
 assert.equal(await f.driver.canAlert(),true);
 f.screenLock.isScreenLocked=async()=>undefined;
 assert.equal(await f.driver.canAlert(),false);
 await f.driver.publish(view);assert.equal(f.state.label,'app.string.task_public_running');
 f.screenLock.isScreenLocked=async()=>{throw Error('private');};
 assert.equal(await f.driver.canAlert(),false);
 await f.driver.publish(view);assert.equal(f.state.label,'app.string.task_public_running');
 f.screenLock.isScreenLocked=async()=>false;f.power.isActive=()=>undefined;assert.equal(await f.driver.canAlert(),false);
 f.manager.publish=async()=>{throw Error('private');};
 const {notices}=await f.reopen();await notices.toggle();
 notices.observe({id:'run',conversationId:'c',phase:'preparing',status:'running'});await notices.flush();
 assert.equal(notices.failed,true);assert.deepEqual(f.log,['notification.publish']);
});
