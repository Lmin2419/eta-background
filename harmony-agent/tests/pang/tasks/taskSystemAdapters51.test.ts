// AppStorage.kt, TaskEvidence.kt and system-owned scheduled reminders @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import * as workspace from '../../../entry/src/main/ets/core/workspace';
import * as storage from '../../../entry/src/main/ets/core/pang/tasks/taskStorage';
import * as evidence from '../../../entry/src/main/ets/core/pang/tasks/taskEvidence';
import * as reminders from '../../../entry/src/main/ets/core/pang/tasks/personalReminders';
import * as notifications from '../../../entry/src/main/ets/core/pang/tasks/taskNotificationAccess';
import type {AlarmPort} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';

const sources=new Map<string,string>();
function adapter<T>(name:string,modules:Record<string,object>):T{
 let js=sources.get(name);
 if(!js){
   js=transpileModule(readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8'),
    {compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
   sources.set(name,js);
 }
 const imports:Record<string,object>={
   '../core/pang/tasks/taskStorage':storage,'../core/pang/tasks/taskEvidence':evidence,
   '../core/pang/tasks/taskNotificationAccess':notifications,'../core/pang/tasks/personalReminders':reminders,
   '../core/workspace':workspace,'./Utf8':{utf8Bytes:(s:string)=>new TextEncoder().encode(s)},...modules
 };
 const target={};
 runInNewContext(js,{exports:target,Error,Uint8Array,Date,require:(id:string)=>{assert.ok(Object.hasOwn(imports,id),id);return imports[id];}});
 return target as T;
}
const id='00000000-0000-0000-0000-000000000003';
const file=id+'.jpg';
const directory={isDirectory:()=>true,isSymbolicLink:()=>false};
const regular={isFile:()=>true,isSymbolicLink:()=>false,size:7,mtime:1};
function cleanup(){
 const state={stage:'first',deleted:[] as string[],files:[file,'other.txt']};
 const fs={
   lstat:(path:string)=>{
     if(state.stage==='first')throw {code:13900002};
     if(state.stage==='none')throw undefined;
     if(state.stage==='missing')return Promise.resolve(undefined);
     if(state.stage==='denied')return Promise.reject({code:201});
     if(path.endsWith(file))return Promise.resolve(state.stage==='bad-time'?{...regular,mtime:NaN}:regular);
     return Promise.resolve(directory);
   },
   listFile:async(path:string)=>{
     if(path==='/private/cache/long-images'&&state.stage==='share-denied')throw {code:201};
     return path==='/private/cache'?state.files:[];
   },
   unlink:async(path:string)=>{state.deleted.push(path);state.files=state.files.filter(name=>!path.endsWith(name));}
 };
 const {storageCleanup}=adapter<{storageCleanup:(ctx:object,images:object,log:object,evidence:object)=>storage.StorageCleanup}>(
   'TaskStorageDevice',{'@kit.CoreFileKit':{fileIo:fs},'./RuntimeHealth':{RuntimeHealth:{history:()=>({read:()=>({incidents:[]})})}}});
 const view=storageCleanup({cacheDir:'/private/cache',filesDir:'/private/files'},{snapshot:()=>({loaded:true,gallery:[]})},
   {events:()=>[]},{usage:async()=>({items:0,bytes:0})});
 const temporary=()=>view.snapshot().rows.find(row=>row.kind==='temporary')!;
 return {view,state,temporary};
}
test('missing private directories are empty only on first use, invalid metadata or denied reads cannot enable clearing',async()=>{
 const {state,view,temporary}=cleanup();
 await view.refresh();assert.equal(temporary().usage?.items,0);assert.equal(temporary().readFailed,false);
 for(const stage of ['none','denied','missing','bad-time']){
   state.stage=stage;await view.refresh();assert.equal(temporary().readFailed,true,stage);
   await view.clear('temporary');assert.equal(state.deleted.length,0);
 }
 state.stage='ready';await view.refresh();assert.equal(temporary().usage?.items,1);assert.equal(temporary().usage?.bytes,7);
});
test('preflight checks both temporary directories before deleting even one file and can retry after denial',async()=>{
 const {state,view,temporary}=cleanup();
 state.stage='ready';await view.refresh();state.stage='share-denied';
 await view.clear('temporary');assert.equal(view.snapshot().failed,'temporary');assert.deepEqual(state.deleted,[]);
 state.stage='ready';await view.refresh();await view.clear('temporary');
 assert.deepEqual(state.deleted,['/private/cache/'+file]);assert.deepEqual(state.files,['other.txt']);
 assert.equal(temporary().usage?.items,0);assert.equal(view.snapshot().failed,undefined);
});

function copies(){
 const events:string[]=[];
 const state={stage:'',exists:false,selected:['photo'] as unknown,starts:0};
 const fs={
   OpenMode:{WRITE_ONLY:1,CREATE:2,NOFOLLOW:4,READ_ONLY:8},
   access:async(path:string)=>path.endsWith('/evidence')&&state.exists,
   mkdir:async()=>{events.push('mkdir');state.exists=true;},
   lstat:async(path:string)=>path.endsWith('/evidence')?directory:regular,
   open:async(uri:string)=>{events.push('open');if(state.stage==='denied')throw {code:201};return {fd:1};},
   write:async(_:number,data:ArrayBuffer)=>state.stage==='short'?data.byteLength-1:data.byteLength,
   fsync:async()=>{events.push('sync');},close:async()=>{events.push('close');},unlink:async()=>{events.push('remove');},
   readText:async()=>'saved'
 };
 const photoAccessHelper={PhotoSelectOptions:class{},PhotoViewMIMETypes:{IMAGE_TYPE:1},PhotoViewPicker:class{
   async select(){if(state.stage==='picker')throw undefined;return {photoUris:state.selected};}
 }};
 const image={
   createImageSource:()=>({
     getImageInfo:async()=>({size:{width:state.stage==='zero'?0:3,height:4}}),
     createPixelMap:async()=>({release:async()=>{events.push('pixel');}}),release:async()=>{events.push('source');}
   }),
   createImagePacker:()=>({
     packToData:()=>{if(state.stage==='pack')throw Error('private');return Promise.resolve(new Uint8Array(state.stage==='empty'?[]:[1,2]).buffer);},
     release:async()=>{events.push('packer');}
   })
 };
 const context={filesDir:'/private/files',startAbility:async()=>{if(state.stage==='start')throw null;state.starts++;}};
 const {TaskEvidenceDevice}=adapter<{TaskEvidenceDevice:new(ctx:object)=>evidence.EvidenceDevice}>('TaskEvidenceDevice',{
   '@kit.AbilityKit':{wantConstant:{Flags:{FLAG_AUTH_READ_URI_PERMISSION:1}}},
   '@kit.CoreFileKit':{fileIo:fs,fileUri:{getUriFromPath:()=>state.stage==='uri'?'':'local'},
      picker:{DocumentViewPicker:class{async select(){return [];}},DocumentSelectOptions:class{}}},
   '@kit.MediaLibraryKit':{photoAccessHelper},'@kit.ImageKit':{image}
 });
 return {device:new TaskEvidenceDevice(context),state,events};
}
test('first evidence copy creates its folder, incomplete writes are discarded, invalid names or empty viewer URIs never launch',async()=>{
 const {device,events,state}=copies();
 state.stage='short';await assert.rejects(device.write(file,'copy'));
 assert.deepEqual(events,['mkdir','open','close','remove']);
 events.length=0;state.stage='';await device.write(file,'copy');assert.deepEqual(events,['open','sync','close']);
 assert.equal(await device.read(file),'saved');
 const doc={name:'Example.txt',copy:file,bytes:7};
 assert.equal(await device.open({...doc,name:''}),'unavailable');
 assert.equal(await device.open({...doc,copy:''}),'choose');
 for(const stage of ['uri','start']){state.stage=stage;assert.equal(await device.open(doc),'unavailable');}
 assert.equal(state.starts,0);
 state.stage='';assert.equal(await device.open(doc),'opened');assert.equal(state.starts,1);
});
test('cancel, denial, invalid dimensions, empty or throwing packer release every acquired photo resource',async()=>{
 const {device,events,state}=copies();
 state.selected=[];assert.equal(await device.select(),undefined);assert.deepEqual(events,[]);
 state.selected=[' '];await assert.rejects(device.select());assert.deepEqual(events,[]);
 state.selected=['photo'];
 for(const stage of ['picker','denied','zero','pack','empty']){
   state.stage=stage;events.length=0;await assert.rejects(device.select());
   assert.deepEqual(events,stage==='picker'?[]:stage==='denied'?['open']:stage==='zero'?
     ['open','source','close']:['open','packer','pixel','source','close']);
 }
 state.stage='';assert.deepEqual(await device.select(),new Uint8Array([1,2]));
});

function alarms(){
 const state={stage:'',enabled:false as unknown,grant:false,requests:0,sent:0,records:[] as unknown,cancelled:[] as number[]};
 const actions={
   isNotificationEnabled:async()=>state.enabled,
   requestEnableNotification:async()=>{state.requests++;if(state.stage==='denied')throw {code:201};state.enabled=state.grant;}
 };
 const manager={ReminderType:{REMINDER_TYPE_CALENDAR:1},
   getAllValidReminders:async()=>{if(state.stage==='list')throw undefined;return state.records;},
   publishReminder:async()=>{state.sent++;if(state.stage==='reject')throw null;return state.stage==='bad-id'?-1:42;},
   cancelReminder:async(value:number)=>{state.cancelled.push(value);}
 };
 const bundleManager={BundleFlag:{GET_BUNDLE_INFO_DEFAULT:1},getBundleInfoForSelfSync:()=>{
   if(state.stage==='bundle')throw undefined;return {name:state.stage==='package'?'':'test'};
 }};
 const {ScheduledReminder}=adapter<{ScheduledReminder:new(ctx:object)=>reminders.PersonalReminderPort&AlarmPort}>('ScheduledReminder',{
   '@kit.BackgroundTasksKit':{reminderAgentManager:manager},'@kit.NotificationKit':{notificationManager:actions},
   '@kit.AbilityKit':{bundleManager},'@kit.ArkTS':{util:{generateRandomUUID:()=>state.stage==='uuid'?'':id}}
 });
 return {state,port:new ScheduledReminder({})};
}
const reason=(value:string)=>(error:unknown)=>error instanceof reminders.ReminderError&&error.reason===value;
test('system reminders distinguish first denial, unavailable services and rejected publication, no prompt on passive refresh',async()=>{
 const {state,port}=alarms(),when=Date.now()+3600000;
 await assert.rejects(port.publish(when,'Example',false),reason('disabled'));
 await assert.rejects(port.create(when,' '),reason('title'));
 assert.equal(state.requests,0);
 state.stage='denied';await assert.rejects(port.create(when,'Example'),reason('disabled'));
 state.enabled=undefined;await assert.rejects(port.create(when,'Example'),reason('service'));
 state.enabled=true;
 for(const stage of ['bundle','package','uuid']){
   state.stage=stage;await assert.rejects(port.create(when,'Example'),reason('service'));
 }
 assert.equal(state.sent,0);
 for(const stage of ['bad-id','reject']){
   state.stage=stage;await assert.rejects(port.create(when,'Example'),reason('rejected'));
 }
 state.stage='';state.enabled=false;state.grant=true;assert.equal(await port.create(when,'Example'),42);
 assert.equal(state.requests,2);await port.cancel(42);assert.deepEqual(state.cancelled,[42]);
});
test('empty and non-personal system reminders are ignored, malformed calendar data cannot roll over to a different date',async()=>{
 const {state,port}=alarms();
 assert.equal((await port.list()).length,0);
 const dateTime={year:2032,month:2,day:29,hour:15,minute:30,second:0};
 const item={reminderId:9,reminderReq:{reminderType:1,groupId:'pang-personal-example',content:'Example',dateTime}};
 state.stage='list';await assert.rejects(port.list(),reason('service'));state.stage='';
 for(const invalid of [undefined,[null],[{...item,reminderReq:{...item.reminderReq,dateTime:{...dateTime,day:30}}}]]){
   state.records=invalid;await assert.rejects(port.list(),reason('service'));
 }
 state.records=[{...item,reminderReq:{...item.reminderReq,groupId:'pang-schedule-example'}},item];
 const rows=await port.list();assert.equal(rows.length,1);assert.equal(rows[0].when,new Date(2032,1,29,15,30).getTime());
});
