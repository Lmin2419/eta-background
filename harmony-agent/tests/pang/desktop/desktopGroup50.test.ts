import assert from 'node:assert/strict';
import test from 'node:test';
import { desktopReferenceRows,desktopReferenceWorkspaces,projectDesktopReference } from '../../../entry/src/main/ets/core/pang/desktop/desktopReference';
import { DesktopReminders,linkPrefs,toggleGroup } from '../../../entry/src/main/ets/core/pang/desktop/desktopReminders';

test('Recent, Other and workspace expansion follow Android defaults, survive reload, and never request notifications',async()=>{
 let data='',requests=0,writes=0,fail=false;
 const events:string[]=[];
 const open=async()=>{
   const prefs=new DesktopReminders({
     read:async()=>data,
     write:async raw=>{writes++;if(fail)throw Error('private');data=raw;},
     request:async()=>{requests++;return false;},show:async()=>{},log:s=>events.push(s)
   },()=>{});
   await prefs.load();return prefs;
 };
 let prefs=await open();
 const view=()=>projectDesktopReference(desktopReferenceRows(),desktopReferenceWorkspaces(),'',prefs.current.toggledGroups);
 const expanded=(key:string)=>view().groups.find(g=>g.key===key)?.expanded;
 assert.equal(expanded('recent'),true);assert.equal(expanded('workspace:w1'),false);
 assert.equal(await prefs.save(p=>toggleGroup(p,'recent')),'saved');
 await Promise.all(['workspace:w1','other'].map(id=>prefs.save(p=>toggleGroup(p,id))));
 assert.equal(await prefs.save(p=>toggleGroup(p,'archived')),'saved');assert.equal(writes,3);
 prefs=await open();
 assert.equal(expanded('recent'),false);assert.equal(expanded('workspace:w1'),true);
 assert.equal(expanded('other'),true);assert.equal(expanded('archived'),false);
 assert.equal(projectDesktopReference(desktopReferenceRows(),desktopReferenceWorkspaces(),'CI',prefs.current.toggledGroups).searching,true);
 fail=true;assert.equal(await prefs.save(p=>toggleGroup(p,'recent')),'storage');
 assert.equal(expanded('recent'),false);assert.equal(requests,0);
 assert.deepEqual(events,['desktop.notifications.save']);
 fail=false;assert.equal(await prefs.save(p=>toggleGroup(p,'recent')),'saved');
 prefs=await open();assert.equal(expanded('recent'),true);
 assert.equal(requests,0);assert.ok(!data.includes('修复登录页'));
});

test('Old preferences preserve existing notification scope, duplicate and transient group keys are ignored',()=>{
 const old=linkPrefs('{"watched":["a"],"enabled":false}');
 assert.deepEqual(old.toggledGroups,[]);assert.equal(old.enabled,false);assert.deepEqual(old.watched,['a']);
 assert.deepEqual(linkPrefs('{"toggledGroups":["recent","recent",null,"workspace:","archived","other",1]}').toggledGroups,['recent','other']);
});

test('Denied, empty and interrupted notification checks do not change the previous settings and can be retried',async()=>{
 const logs:string[]=[];let data='',attempts=0;
 const prefs=new DesktopReminders({
   read:async()=>data,write:async raw=>{data=raw;},show:async()=>{},log:s=>logs.push(s),
   async request(){
     switch(++attempts){
       case 1:throw {code:1600004};
       case 2:return false;
       case 3:throw {code:1600003,message:'sensitive'};
       case 4:return undefined as unknown as boolean;
       default:return true;
     }
   }
 },()=>{});
 await prefs.load();assert.equal(attempts,0);
 for(const expected of ['permission','permission','service','service','saved']){
   assert.equal(await prefs.save(p=>({...p,sound:true}),true),expected);
   assert.equal(prefs.current.sound,expected==='saved');
   assert.equal(linkPrefs(data).sound,expected==='saved');
 }
 assert.ok(!logs.join(' ').includes('sensitive'));
});
