// DesktopChatScreen.kt and DesktopBridge notifications @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import type {DesktopNoticePort} from '../../../entry/src/main/ets/core/pang/desktop/desktopReminders';
import {desktopFileCount,DesktopUpload} from '../../../entry/src/main/ets/core/pang/desktop/desktopBranches';
import * as upload from '../../../entry/src/main/ets/core/pang/desktop/desktopUpload';

function load<T>(name:string,modules:Record<string,object>):T{
 const js=transpileModule(readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8'),
  {compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
 const target={};
 runInNewContext(js,{exports:target,require:(id:string)=>{assert.ok(Object.hasOwn(modules,id),id);return modules[id];},
  Error,Uint8Array,ArrayBuffer,$r:(key:string)=>({id:key})});
 return target as T;
}
function files(){
 const state={selected:['item'] as unknown,stage:'',requested:0,opens:0,closed:0,offsets:[] as number[]};
 const denied={code:201};
 class Picker{
   async select(options:{maxSelectNumber:number}){
     state.requested=options.maxSelectNumber;
     if(state.stage==='denied')throw denied;
     return state.selected;
   }
 }
 const io={
   OpenMode:{READ_ONLY:1},
   open:async()=>{state.opens++;if(state.stage==='open')throw undefined;return {fd:7};},
   stat:async()=>{if(state.stage==='stat')throw denied;return {size:state.stage==='empty'?0:3};},
   read:(_:number,buffer:ArrayBuffer,options:{offset:number})=>{
     if(state.stage==='read')throw Error('private');
     state.offsets.push(options.offset);
     new Uint8Array(buffer)[0]=65+options.offset;
     return Promise.resolve(1);
   },
   close:async()=>{state.closed++;if(state.stage==='close')throw null;}
 };
 class FileUri{get name(){return 'example.txt';}}
 class Encoder{async encodeToString(bytes:Uint8Array){if(state.stage==='encode')throw Error('encode');return Buffer.from(bytes).toString('base64');}}
 const {chooseDesktopUploads}=load<{chooseDesktopUploads:(ctx:object,before:DesktopUpload[])=>Promise<DesktopUpload[]>}>('DesktopUploadPicker',{
   '@kit.CoreFileKit':{fileIo:io,picker:{DocumentSelectOptions:class{},DocumentViewPicker:Picker},fileUri:{FileUri}},
   '@kit.ArkTS':{util:{Base64Helper:Encoder}},'../core/pang/desktop/desktopUpload':upload
 });
 const before=[{name:'original',data:'QQ=='}];
 return {state,before,read:()=>chooseDesktopUploads({},before)};
}

test('picker cancellation and invalid or blank selections cannot open a file, first valid selection uses the remaining count',async()=>{
 const {state,read}=files();
 state.selected=[];assert.deepEqual(await read(),[]);assert.equal(state.requested,desktopFileCount-1);
 for(const invalid of [undefined,null,'a',['   '],[42],['item',null]]){
   state.selected=invalid;await assert.rejects(read(),/selection/);assert.equal(state.opens,0);
 }
 state.selected=['item'];assert.deepEqual(await read(),[{name:'example.txt',data:'QUJD'}]);
 assert.deepEqual(state.offsets,[0,1,2]);assert.equal(state.closed,1);
});
test('picker denial, file empty, sync read failure, asynchronous failure or close failure leave the existing draft intact',async()=>{
 for(const [stage,issue] of [['denied','denied'],['open','failed'],['empty','empty'],['stat','denied'],['read','failed'],['encode','failed'],['close','failed']]){
   const {state,read,before}=files();state.stage=stage;
   await assert.rejects(read(),(error:unknown)=>upload.uploadIssue(error)===issue);
   assert.equal(state.closed,stage==='open'||stage==='denied'?0:1);
   assert.deepEqual(before,[{name:'original',data:'QQ=='}]);
   state.stage='';assert.equal((await read())[0].name,'example.txt');
 }
});

function notices(){
 const state={allowed:false as unknown,grant:false,stage:'',requests:0,active:[] as unknown,agents:0,published:[] as {content:object,id:number}[],cancelled:[] as number[]};
 const manager={
   ContentType:{NOTIFICATION_CONTENT_BASIC_TEXT:1},SlotType:{SERVICE_INFORMATION:1,CONTENT_INFORMATION:2},
   isNotificationEnabled:()=>{if(state.stage==='status')throw undefined;return Promise.resolve(state.allowed);},
   requestEnableNotification:async()=>{state.requests++;if(state.stage==='deny')throw {code:201};state.allowed=state.grant;},
   getActiveNotifications:async()=>{if(state.stage==='active')throw null;return state.active;},
   publish:async(value:{content:object,id:number})=>{if(state.stage==='publish')throw Error('private');state.published.push(value);},
   cancel:async(id:number)=>{state.cancelled.push(id);}
 };
 const bundleManager={BundleFlag:{GET_BUNDLE_INFO_DEFAULT:0},getBundleInfoForSelfSync:()=>({name:state.stage==='bundle'?' ':'example'})};
 const wantAgent={OperationType:{START_ABILITY:1},WantAgentFlags:{UPDATE_PRESENT_FLAG:2},getWantAgent:async()=>{
   state.agents++;if(state.stage==='agent')return undefined;return {};
 }};
 const {DesktopNotices}=load<{DesktopNotices:new(ctx:object,store:object,log:object)=>Required<DesktopNoticePort>}>('DesktopNotices',{
   '@kit.AbilityKit':{bundleManager,wantAgent},'@kit.NotificationKit':{notificationManager:manager}
 });
 const ctx={resourceManager:{getStringSync:()=>state.stage==='label'?'':'localized reminder'}};
 return {state,port:new DesktopNotices(ctx,{},{})};
}
test('permission requests are explicit and fail closed on first denial, invalid state, missing agent or missing resource',async()=>{
 const {state,port}=notices();
 await port.connection(true,true,false);assert.equal(state.requests,0);
 await assert.rejects(port.show('question','row',false),/disabled/);
 state.stage='deny';await assert.rejects(port.request(),(e:{code:number})=>e.code===201);
 state.stage='';assert.equal(await port.request(),false);
 state.grant=true;assert.equal(await port.request(),true);assert.equal(await port.request(),true);assert.equal(state.requests,3);
 for(const stage of ['status','bundle','agent','label','publish']){
   state.stage=stage;
   await assert.rejects(port.show('question','row',false));await assert.rejects(port.connection(true,false,false));
 }
 state.stage='';state.allowed=undefined;await assert.rejects(port.request());
 state.allowed=true;await assert.rejects(port.show('completed','   ',false));
 assert.equal(state.published.length,0);
 await port.show('completed','private-session-name',true);assert.equal(state.published.length,1);
 assert.doesNotMatch(JSON.stringify(state.published[0].content),/private/);
});
test('dismissed connection notifications stay dismissed even with incomplete active-notification rows',async()=>{
 const {state,port}=notices();state.allowed=true;
 await port.connection(true,true,true);
 assert.equal(state.agents,0);assert.equal(state.published.length,0);
 state.active=[null,{id:1}];await port.connection(true,true,true);assert.equal(state.published.length,0);
 state.active=null;await assert.rejects(port.connection(true,true,true));
 state.stage='active';await assert.rejects(port.connection(true,true,true));
 state.stage='';state.active=[{id:98299999}];await port.connection(true,true,true);
 assert.equal(state.published.length,1);assert.equal(state.published[0].id,98299999);
 await port.connection(false,false,false);assert.deepEqual(state.cancelled,[98299999]);
});
