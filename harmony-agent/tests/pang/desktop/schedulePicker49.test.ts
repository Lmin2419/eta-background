import test from 'node:test';
import assert from 'node:assert/strict';
import { hours, minutes, localDate, monthRows, monthOf, intervalStep } from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedulePicker';
import { linkedDesktopPreview } from '../../../entry/src/main/ets/core/pang/desktop/linkedPreview';
import { scheduleDraft, scheduleMoment, checkDraft } from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedules';

test('inline time wheel keeps non-five minute plugin values and bounds each interval step',()=>{
  assert.equal(hours().length,24);
  assert.equal(hours()[23],'23');
  assert.deepEqual(minutes('23:48'),['00','05','10','15','20','25','30','35','40','45','48','50','55']);
  assert.equal(minutes('23:50').length,12);
  assert.equal(intervalStep('1',-1),'1');
  assert.equal(intervalStep('99999',1),'99999');
  assert.equal(intervalStep('12',1),'13');
});
test('month navigation uses local calendar days, locale start of week, leap days and year rollover',()=>{
  const feb=monthOf('2024-02-29');
  assert.equal(monthRows(feb,1)[0].indexOf(1),3);
  assert.equal(monthRows(feb,0)[0].indexOf(1),4);
  assert.equal(monthRows(feb,1).flat().filter(Boolean).length,29);
  assert.equal(monthRows(monthOf('2023-02-27'),1).flat().filter(Boolean).length,28);
  assert.equal(localDate(monthOf('2024-12-31',1),9),'2025-01-09');
  assert.equal(localDate(monthOf('2024-01-31',-1),1),'2023-12-01');
});
test('run confirmation requires an accepted command on the current revision',async()=>{
  const controller=linkedDesktopPreview();
  await controller.initialize();
  const client=controller.ports.desktop!;
  const draft=scheduleDraft();draft.title='Weekly';draft.prompt='Notes';draft.target='session';draft.sessionId='s2';
  assert.equal(await client.saveSchedule(draft),'');
  const item=client.snapshot().schedules[0];
  assert.equal(await client.scheduleAction({...item,updatedAt:'stale'},'run'),false);
  assert.equal(client.snapshot().schedules[0].last,'');
  assert.equal(await client.scheduleAction(item,'run'),true);
  assert.ok(client.snapshot().schedules[0].last);
  assert.equal(await client.scheduleAction(item,'delete'),true);
  assert.equal(await client.scheduleAction(item,'delete'),false);
});

test('resource patterns preserve civil dates, zero-padded clocks and blank session validation',()=>{
 const now=new Date(2026,3,1,20).getTime(),later=new Date(2026,4,3,7,2).toISOString();
 assert.equal(scheduleMoment(later,'zh-Hant',now,'M月d日 HH:mm')?.text,'5月3日 07:02');
 assert.equal(scheduleMoment(later,'en',now,'MMM d, HH:mm')?.text,'May 3, 07:02');
 assert.equal(scheduleMoment('invalid','en',now,'MMM d, HH:mm'),null);
 const draft={...scheduleDraft(),title:'Draft',prompt:'Run',target:'session',sessionId:'   '};
 assert.equal(checkDraft(draft).problem,'session');
});
