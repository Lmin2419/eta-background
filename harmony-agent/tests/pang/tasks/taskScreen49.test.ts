import test from 'node:test';
import assert from 'node:assert/strict';
import {TaskScreen,keepScreenMode,shouldKeepOn,keepScreenModes} from '../../../entry/src/main/ets/core/pang/tasks/taskScreen';
import {shouldRequestBanner} from '../../../entry/src/main/ets/core/notices/privateNotification';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {availableShellSettingRows,searchSettings} from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

test('the three Android screen modes apply to visible local chat and scheduled runs only',()=>{
 assert.equal(keepScreenMode(''),'foreground');assert.equal(keepScreenMode('unknown'),'foreground');
 for(const mode of keepScreenModes)for(const chat of [true,false])for(const scheduled of [true,false]){
   assert.equal(shouldKeepOn(mode,false,chat,scheduled),false);
   assert.equal(shouldKeepOn(mode,true,chat,scheduled),mode==='off'?false:mode==='all'?chat||scheduled:chat);
 }
});

test('a delayed enable is released after leaving, reopening honors the selection and write failure preserves it',async()=>{
 const applied:boolean[]=[];
 let raw='',reject=false,release:()=>void=()=>{},started:()=>void=()=>{};
 const blocked=new Promise<void>(resolve=>{release=resolve;});
 const entry=new Promise<void>(resolve=>{started=resolve;});
 const store={read:async()=>raw,write:async(value:string)=>{if(reject)throw Error('write failed');raw=value;}};
 const screen=new TaskScreen(store,async on=>{
   if(on){started();await blocked;}
   applied.push(on);
 });
 await screen.load();
 screen.active(false,true);await screen.flush();assert.deepEqual(applied,[]);
 const changing=screen.choose('all');await entry;
 screen.foreground(false);release();await changing;await screen.flush();
 assert.deepEqual(applied,[true,false]);
 screen.foreground(true);await screen.flush();
 screen.active(false,false);await screen.flush();
 assert.deepEqual(applied,[true,false,true,false]);
 const next=new TaskScreen(store,async()=>{});await next.load();assert.equal(next.mode,'all');
 reject=true;await next.choose('off');assert.equal(next.mode,'all');assert.equal(next.failed,true);
});

test('screen service failure is visible and release retries without holding a background window',async()=>{
 const calls:boolean[]=[];let retry=false;
 const service=new TaskScreen({read:async()=>'',write:async()=>{}},async on=>{
   calls.push(on);if(!on&&!retry){retry=true;throw Error('retry');}
 });
 await service.load();service.active(true,false);await service.flush();
 service.foreground(false);await service.flush();
 assert.equal(service.failed,true);assert.deepEqual(calls,[true,false,false]);
});

test('completion banner needs a fresh, live, unlocked notification and ignores visible home and current chat',async()=>{
 assert.ok(shouldRequestBanner(true,2000,true,true));
 for(const invalid of [shouldRequestBanner(false,0,true,true),shouldRequestBanner(true,2001,true,true),
   shouldRequestBanner(true,1,false,true),shouldRequestBanner(true,50,true,false)])assert.equal(invalid,false);
 const controller=previewController();await controller.initialize();
 const id=controller.snapshot().chat.id;
 assert.equal(controller.mayAlertChat(id),false);
 assert.equal(controller.mayAlertChat('different'),false);
 controller.foreground(false);assert.equal(controller.mayAlertChat(id),true);
 controller.foreground(true);controller.navigate('settings');
 assert.equal(controller.mayAlertChat(id),true);
 await controller.updateAppearance({taskCompletionAlertsEnabled:false});
 assert.equal(controller.mayAlertChat(id),false);
});
test('the Android background section name finds all four registered preferences',()=>{
 const rows=availableShellSettingRows({language:false,memory:false,appearance:true,taskScreen:true,taskVisibility:true});
 const matches=searchSettings(rows,'后台执行',k=>k==='eta_settings_background'?'后台执行':'');
 assert.deepEqual(matches.map(row=>row.key),['PhoneTasks']);
 assert.deepEqual(matches[0].sections[0].rows,['settings_keep_screen_on','background_notifications_title',
   'appearance_task_completion_alerts','task37_show_locked']);
});

test('failure diagnostics identify only the screen operation and never include platform error text',async()=>{
 const logged:string[]=[];
 const screen=new TaskScreen({read:async()=>{throw Error('private data');},write:async()=>{throw Error('private data');}},
   async()=>{},stage=>logged.push(stage));
 await screen.load();assert.equal(screen.mode,'off');assert.equal(screen.failed,true);
 await screen.choose('all');assert.equal(screen.mode,'off');
 assert.deepEqual(logged,['screen.mode.load','screen.mode.save']);
});
