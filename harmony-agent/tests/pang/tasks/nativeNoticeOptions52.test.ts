// Execute the device notification builders. Inspect the object presented to
// NotificationKit before serialization, which would hide undefined fields.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import * as access from '../../../entry/src/main/ets/core/pang/tasks/taskNotificationAccess';
import * as privacy from '../../../entry/src/main/ets/core/notices/privateNotification';
import type {NoticeView} from '../../../entry/src/main/ets/core/notifications';

interface Card {
  notificationFlags?:{bannerEnabled?:number;lockScreenEnabled?:number};
  updateOnly?:boolean;
  content:{normal:{title:string;text:string}};
}
function fixture(api:number,locked:boolean){
 const cards:Card[]=[];
 const modules:Record<string,object>={
   '@kit.BasicServicesKit':{deviceInfo:{sdkApiVersion:api},power:{isActive:()=>true},
     screenLock:{isScreenLocked:async()=>locked},systemDateTime:{getUptime:()=>1000,TimeType:{STARTUP:1}}},
   '@kit.NotificationKit':{notificationManager:{SlotType:{CONTENT_INFORMATION:1,SERVICE_INFORMATION:2},
     ContentType:{NOTIFICATION_CONTENT_BASIC_TEXT:1},isNotificationEnabled:async()=>true,
     publish:async(card:Card)=>{cards.push(card);},getActiveNotifications:async()=>[{id:1}]}},
   '@kit.AbilityKit':{bundleManager:{BundleFlag:{},getBundleInfoForSelfSync:()=>({name:'example'})},
     wantAgent:{OperationType:{START_ABILITY:1},WantAgentFlags:{UPDATE_PRESENT_FLAG:1},getWantAgent:async()=>({})}},
   '../core/pang/tasks/taskNotificationAccess':access,'../core/notices/privateNotification':privacy,
   '@kit.ArkData':{},'./SettingsPermissions':{},'@ohos.batteryInfo':{},'@ohos.wifiManager':{},'../core/pang/tasks/wifiSchedule':{}
 };
 const context={resourceManager:{getStringSync:(id:string)=>id}};
 function run<T>(name:string):T{
   const code=transpileModule(readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8'),
     {compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
   const exports={};
   runInNewContext(code,{exports,$r:(id:string)=>({id}),require:(id:string)=>{assert.ok(modules[id],id);return modules[id];},
     setTimeout:(resolve:()=>void)=>resolve()});
   return exports as T;
 }
 modules['./PrivateNotification']=run<object>('PrivateNotification');
 const chat=run<{ChatNoticeDriver:new(getContext:()=>object,title:()=>string,mayAlert:()=>boolean)=>{
   publish(view:NoticeView):Promise<void>}}>('ChatNoticeDriver');
 const schedule=run<{ScheduledEnvironment:new(ctx:object)=>{
   notify(task:{name:string;history:never[]},running:boolean):Promise<void>}}>('ScheduledEnvironment');
 return {cards,chat:new chat.ChatNoticeDriver(()=>context,()=> 'Title',()=>true),
   schedule:new schedule.ScheduledEnvironment(context)};
}
function flags(card:Card,expected?:object){
 assert.equal(Object.hasOwn(card,'notificationFlags'),!!expected);
 if(expected)assert.deepEqual({...card.notificationFlags},expected);
}
for(const api of [22,23,26]){
 test('ChatNoticeDriver omits unsupported or unused flags, banner updates cannot relax the lock-screen restriction API '+api,async()=>{
   for(const showOnLockScreen of [false,true]){
     const {chat,cards}=fixture(api,false);
     await chat.publish({id:1,runId:'run',conversationId:'chat',token:'',title:'Task',text:'completed',
       terminal:true,alert:true,updateOnly:false,showOnLockScreen,actions:[]});
     assert.equal(cards.length,2);
     const hidden=api>=23&&!showOnLockScreen;
     flags(cards[0],api<23?undefined:hidden?{bannerEnabled:2,lockScreenEnabled:2}:{bannerEnabled:2});
     flags(cards[1],hidden?{lockScreenEnabled:2}:undefined);
     assert.equal(cards[0].updateOnly,false);assert.equal(cards[1].updateOnly,true);
   }
 });
 test('ScheduledEnvironment omits notificationFlags when its content is already public API '+api,async()=>{
   for(const locked of [false,true]){
     const {schedule,cards}=fixture(api,locked);
     await schedule.notify({name:'Task',history:[]},true);
     const hidden=api>=23&&!locked;
     flags(cards[0],hidden?{lockScreenEnabled:2}:undefined);
     assert.equal(cards[0].content.normal.title,hidden?'Task':'app.string.route_scheduled_tasks');
   }
 });
}
