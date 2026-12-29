import test from 'node:test';
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {openScheduledArchive} from '../../../entry/src/main/ets/core/pang/tasks/scheduledArchive';
import {newTask} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';

test('opening a deleted scheduled run keeps the detail and never creates a replacement conversation',async()=>{
 const c=previewController();await c.initialize();
 try{
   const chats=c.ports.chats,initial=chats.selectedId;
   const id=await c.ports.scheduled!.save({...newTask(Date.now()),name:'Report',prompt:'summary',profileId:'test',model:'fixture',enabled:false});
   const run=await chats.appendScheduledResult('','Report','test','fixture','summary','first report',Date.now());
   assert.ok(c.openLinePage('ScheduledTasks'));assert.ok(c.openLinePage('ScheduledTaskDetail',id));
   assert.equal(await openScheduledArchive(c,run),true);
   assert.equal(chats.selectedId,run);assert.equal(c.navigation.linePages.size,0);
   await chats.select(initial);await chats.remove(run);
   assert.ok(c.openLinePage('ScheduledTasks'));assert.ok(c.openLinePage('ScheduledTaskDetail',id));
   const pages=c.navigation.linePages.snapshot();
   for(const missing of [undefined,'',run]){
     assert.equal(await openScheduledArchive(c,missing),false);
     assert.deepEqual(c.navigation.linePages.snapshot(),pages);
     assert.equal(chats.selectedId,initial);assert.equal(chats.get(run),undefined);
   }
 }finally{c.foreground(false);}
});
