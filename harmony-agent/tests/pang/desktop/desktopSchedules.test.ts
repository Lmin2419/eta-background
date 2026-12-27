// Android DesktopScheduleDraft.kt and DesktopDesk.kt @ bc97071, in-memory bridge.
import assert from 'node:assert/strict';
import test from 'node:test';
import {setImmediate as flush} from 'node:timers/promises';
import {checkDraft,desktopClock,readSchedule,scheduleDraft} from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedules';
import {DeskPeer} from './deskPeer';

test('schedule fields use the phone zone, Monday=1, and the Android date/cron checks',()=>{
  for(const value of ['09:30','9：30','930','0930'])assert.equal(desktopClock(value),'09:30');
  for(const bad of ['9:3','2460','24:01','not a time'])assert.equal(desktopClock(bad),'');
  const draft=scheduleDraft();draft.title=' task ';draft.prompt=' msg ';draft.kind='weekly';draft.weekdays=[7,2,1];
  assert.deepEqual(checkDraft(draft,undefined,false,'UTC').fields.timing,{kind:'weekly',weekdays:[1,2,7],time:'09:00',timeZone:'UTC'});
  draft.weekdays=[];assert.equal(checkDraft(draft).problem,'weekdays');
  draft.kind='every';draft.interval='0';assert.equal(checkDraft(draft).problem,'interval');
  draft.interval='2';assert.deepEqual(checkDraft(draft).fields.timing,{kind:'every',everySeconds:7200});
  draft.kind='at';draft.date='2025-02-29';assert.equal(checkDraft(draft).problem,'date');
  draft.date='2000-01-01';assert.equal(checkDraft(draft).problem,'past');
  draft.kind='cron';draft.cron='1 2 3';assert.equal(checkDraft(draft).problem,'cron');
  assert.equal(checkDraft(draft,undefined,true).problem,'session');
});
test('server rules are kept intact, edit and delete check the displayed revision, history opens the delivery session',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const entry={id:'task',title:'sample',kind:'rrule',updatedAt:'version',prompt:'message',rule:{rrule:'original'}};
  peer.reply=r=>r.op==='schedule.list'?{items:[entry]}:r.op==='schedule.history'?
    {records:[{targetSessionId:'desk',messageId:'m1'}],nextBefore:'older'}:undefined;
  const client=await peer.open(['schedule']);
  const item=client.snapshot().schedules[0],draft=scheduleDraft(item);
  draft.title='changed';
  assert.equal(await client.saveSchedule(draft,item),'');
  assert.deepEqual(peer.all('schedule.edit')[0].patch,{title:'changed'});
  assert.equal(peer.all('schedule.edit')[0].expectedUpdatedAt,'version');
  await client.scheduleAction(item,'pause');assert.deepEqual(peer.all('schedule.edit')[1].patch,{active:false});
  await client.scheduleAction(item,'delete');assert.equal(peer.all('schedule.delete')[0].expectedUpdatedAt,'version');
  const first=await client.historyPage(item.id);
  assert.equal(first?.items[0].sessionId,'desk');
  await client.historyPage(item.id,first?.next);assert.equal(peer.all('schedule.history')[1].before,'older');
  const count=peer.all('schedule.list').length;peer.push({t:'schedule'});await flush();
  assert.equal(peer.all('schedule.list').length,count+1);
});
test('legacy reminders cannot run, pause or change the target',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  const client=await peer.open(['schedule','schedule-reminders']);
  const item=readSchedule({id:'task',title:'demo',prompt:'test',kind:'daily',target:{kind:'session',sessionId:'desk'}});
  await client.scheduleAction(item,'run');await client.scheduleAction(item,'pause');
  assert.equal(peer.all('schedule.edit').length,0);assert.equal(peer.all('schedule.run').length,0);
  const draft=scheduleDraft(item,true);draft.title='changed';draft.sessionId='another';
  await client.saveSchedule(draft,item);
  assert.deepEqual(peer.all('schedule.edit')[0].patch,{title:'changed'});
});
