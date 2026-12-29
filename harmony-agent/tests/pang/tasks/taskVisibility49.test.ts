import assert from 'node:assert/strict';
import test from 'node:test';
import {ChatNotifications,ChatProgress} from '../../../entry/src/main/ets/core/notices/chatNotifications';
import {NoticeView} from '../../../entry/src/main/ets/core/notifications';
import {TaskLedger} from '../../../entry/src/main/ets/core/runtime';
import {availableSettingsCategories,availableShellSettingRows} from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

const run:ChatProgress={id:'first',conversationId:'c',status:'running',phase:'preparing'};
function storage(initial=''){
 let value=initial;
 return {read:async()=>value,write:async(next:string)=>{value=next;}};
}
async function fixture(){
 const active=new Map<number,NoticeView>(),posted:NoticeView[]=[];
 const pref=storage('1'),visibility=storage(),data=storage();
 let next=0,requests=0,reject=false;
 const open=async()=>{
   const ledger=new TaskLedger(data,()=>String(++next).padStart(20,'0'));await ledger.load();
   const notices=new ChatNotifications(ledger,pref,{
     enabled:async()=>true,request:async()=>{requests++;return true;},
     activeIds:async()=>[...active.keys()],canAlert:async()=>true,
     publish:async(view)=>{if(reject)throw Error('failed update');posted.push(view);active.set(view.id,view);},
     cancel:async(id)=>{active.delete(id);}
   },()=>{},visibility);
   await notices.load();await notices.flush();
   return notices;
 };
 return {open,notices:await open(),active,posted,visibility,requests:()=>requests,breakUpdates:()=>{reject=true;}};
}
test('task lock details default off, persist separately and update running notices without requesting a grant',async()=>{
 const f=await fixture(),notices=f.notices;
 assert.equal(notices.showOnLockScreen,false);
 notices.observe(run);await notices.flush();
 assert.equal(f.posted[0].showOnLockScreen,false);
 await notices.setShowOnLockScreen(true);
 assert.equal(f.posted.length,2);assert.equal(f.posted[1].id,f.posted[0].id);
 assert.ok(f.posted[1].showOnLockScreen&&f.posted[1].updateOnly);
 assert.equal(f.requests(),0);
 const reopened=await f.open();assert.ok(reopened.showOnLockScreen);
 await reopened.setShowOnLockScreen(false);
 assert.equal(f.posted.at(-1)!.showOnLockScreen,false);
 assert.equal((await f.open()).showOnLockScreen,false);
});
test('visibility changes do not recreate dismissed notifications, repeat banners or report a failed opt-in as allowed',async()=>{
 const f=await fixture(),n=f.notices;
 n.observe(run);await n.flush();n.observe({...run,status:'completed'});await n.flush();
 assert.equal(f.posted.at(-1)?.alert,true);
 await n.setShowOnLockScreen(true);assert.equal(f.posted.at(-1)?.alert,false);
 f.active.clear();await n.setShowOnLockScreen(false);
 assert.equal(f.active.size,0);
 f.visibility.write=async()=>{throw Error('no space');};
 await n.setShowOnLockScreen(true);
 assert.equal(n.showOnLockScreen,false);assert.equal(n.failed,true);
});
test('failed redaction cancels the prior detailed notification',async()=>{
 const f=await fixture(),n=f.notices;
 await n.setShowOnLockScreen(true);n.observe(run);n.observe({...run,id:'second',conversationId:'another'});await n.flush();
 assert.equal(f.active.size,2);f.breakUpdates();
 await n.setShowOnLockScreen(false);
 assert.equal(f.active.size,0);assert.equal(n.failed,true);
});
test('the setting is routed under phone task notification settings when a storage service exists',()=>{
 const rows=availableShellSettingRows({language:false,memory:false,appearance:false,taskVisibility:true});
 const section=availableSettingsCategories(rows).find(c=>c.key==='PhoneTasks')?.sections.at(-1);
 assert.equal(section?.titleKey,'settings_sec_notify');assert.ok(section?.rows.includes('task37_show_locked'));
});

test('the native banner request includes chat failures and stops, leaves the card and only attempts once',async()=>{
 for(const status of ['failed','stopped'] as const){
   const f=await fixture();
   f.notices.observe(run);await f.notices.flush();
   f.notices.observe({...run,status});await f.notices.flush();
   const card=f.posted.at(-1)!;
   assert.equal(card.alert,true);assert.equal(card.terminal,true);assert.equal(card.id,f.posted[0].id);
   await f.notices.setShowOnLockScreen(true);assert.equal(f.posted.at(-1)?.alert,false);
 }
});
