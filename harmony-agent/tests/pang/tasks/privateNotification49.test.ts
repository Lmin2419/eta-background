import assert from 'node:assert/strict';
import test from 'node:test';
import {notificationFace} from '../../../entry/src/main/ets/core/notices/privateNotification';
const face=(api:number,locked:boolean,show:boolean=false)=>notificationFace(api,locked,show,'Schedules','Unlock for details','private name','private result');
test('public copy has no private fields even after a later lock on older SDKs',()=>{
 for(const api of [20,21,22,23,26,NaN]){
   for(const locked of [false,true]){
     if(!locked&&api>=23)continue;
     assert.deepEqual(face(api,locked),{title:'Schedules',text:'Unlock for details',redacted:true,hideOnLock:false});
   }
 }
});
test('unlocked private notifications on SDK 23+ are closed to the lock screen',()=>{
 assert.deepEqual(face(23,false),{title:'private name',text:'private result',redacted:false,hideOnLock:true});
 assert.equal(face(26,false).hideOnLock,true);
});
test('only explicit permission can request the same detail on both screens',()=>{
 assert.deepEqual(face(23,true,true),{title:'private name',text:'private result',redacted:false,hideOnLock:false});
 assert.equal(face(20,true,1 as unknown as boolean).redacted,true);
});
