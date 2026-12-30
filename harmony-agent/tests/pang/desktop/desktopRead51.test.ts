// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopSessionsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { DesktopClient } from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import { DesktopReminders,DesktopNoticePort } from '../../../entry/src/main/ets/core/pang/desktop/desktopReminders';

function sample(){
 let value='',writes=0,requests=0,denied=false;
 const log:string[]=[];
 const port:DesktopNoticePort={
  read:async()=>{if(denied)throw Error('private');return value;},
  write:async raw=>{writes++;value=raw;},
  request:async()=>{requests++;return false;},
  show:async()=>{throw Error('unexpected notification');},
  log:stage=>log.push(stage)
 };
 return {port,load:(raw:string)=>{value=raw;},deny:(on:boolean)=>{denied=on;},log,
   usage:()=>({value,writes,requests})};
}

test('corrupt desktop reminder preferences block writes and permission requests until a successful reload',async()=>{
 for(const raw of ['null','[]','false','42','{"enabled":"false"}','{"all":null}','{"watched":"bad"}','{"muted":[1]}']){
   const fixture=sample();fixture.load(raw);
   const service=new DesktopReminders(fixture.port,()=>{});
   await assert.rejects(service.load());
   assert.equal(await service.save(p=>({...p,sound:true}),true),'storage');
   assert.deepEqual(fixture.usage(),{value:raw,writes:0,requests:0});
   fixture.load('{"enabled":false,"quiet":false,"muted":["s1"]}');
   await service.load();
   assert.equal(service.current.enabled,false);
   assert.equal(service.current.quiet,false);
   assert.deepEqual(service.current.muted,['s1']);
 }
});

test('home retry counts failed preference reads and returns to unconfigured only after an empty successful read',async()=>{
 const fixture=sample();fixture.deny(true);
 const unavailable=():never=>{throw Error('unexpected external operation');};
 const client=new DesktopClient({read:async()=>'',save:unavailable,clear:unavailable,
   uuid:unavailable,tls:unavailable,notices:fixture.port,
   codec:{encode:unavailable,decode:unavailable,base64:unavailable,random:unavailable,sha1:unavailable}});
 async function retry(){
   client.restoreSavedLink();
   await new Promise(resolve=>setImmediate(resolve));
   return client.snapshot();
 }
 const first=await retry();
 assert.equal(first.error,'storage');assert.equal(first.settingsReadFailures,1);
 const second=await retry();
 assert.equal(second.settingsReadFailures,2);
 fixture.deny(false);
 const result=await retry();
 assert.equal(result.error,'');assert.equal(result.settingsReadFailures,0);
 assert.equal(result.address,'');assert.equal(result.online,false);
 assert.deepEqual(fixture.usage(),{value:'',writes:0,requests:0});
 assert.ok(fixture.log.includes('desktop.notifications.load'));
 assert.doesNotMatch(fixture.log.join(' '),/private/);
});
