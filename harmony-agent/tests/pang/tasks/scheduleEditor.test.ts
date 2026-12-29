// Source: ScheduledTaskEditorScreen.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {defaultSchedule,dateLabel,nextRun,parseDateTime,Trigger} from '../../../entry/src/main/ets/core/pang/tasks/schedule';
import {editedSchedule,previewSchedule,ScheduleFields} from '../../../entry/src/main/ets/core/pang/tasks/scheduleEditor';
const now=parseDateTime('2026-10-02 09:00');
function fields(kind:Trigger):ScheduleFields{
  return {plan:{...defaultSchedule(now),kind,days:[7],cron:'30 0 3 10 *'},once:'2026-10-08 07:20',
    time:'08:00',interval:'90',start:'23:00',end:'07:30',windowMinutes:'50'};
}

test('all six editor previews use the same schedule as save without changing the original draft',()=>{
  const expected:Record<Exclude<Trigger,'wifi'>,string>={
    daily:'2026-10-03 08:00',weekdays:'2026-10-05 08:00',weekly:'2026-10-04 08:00',
    interval:'2026-10-02 10:30',once:'2026-10-08 07:20',cron:'2026-10-03 00:30'
  };
  for(const kind of Object.keys(expected) as (keyof typeof expected)[]){
    const form=fields(kind),original=structuredClone(form);
    const preview=previewSchedule(form,now);
    assert.equal(preview.issue,'');
    assert.equal(dateLabel(preview.at!),expected[kind]);
    const saved=editedSchedule(form);
    assert.equal(nextRun(saved,now),preview.at);
    assert.equal(saved.window,50);
    saved.days.push(1);
    assert.deepEqual(form,original);
  }
});

test('invalid quiet hours and triggers do not produce an obsolete next run or mutate a saved task',()=>{
  const draft=fields('daily');draft.plan.quiet=true;
  draft.time='07:29';
  assert.equal(previewSchedule(draft,now).at,null);
  draft.end='07:00';
  assert.equal(dateLabel(previewSchedule(draft,now).at!),'2026-10-03 07:29');
  draft.end='not a time';
  assert.equal(previewSchedule(draft,now).at,null);
  assert.throws(()=>editedSchedule(draft));
  assert.equal(draft.plan.minute,0);
  for(const invalid of [{...fields('daily'),time:'25:10'},{...fields('interval'),interval:'0'},
    {...fields('once'),once:'2026-02-30 00:00'},{...fields('weekly'),windowMinutes:'0'}]){
    const preview=previewSchedule(invalid,now);
    assert.equal(preview.at,null);assert.ok(preview.issue);
  }
});

test('Wi-Fi previews require a network and never invent a wake-up time',()=>{
  const form=fields('wifi');form.time='not used';
  assert.ok(previewSchedule(form,now).issue);
  form.plan.ssid='home';form.plan.cooldown=15;
  assert.deepEqual(previewSchedule(form,now),{at:null,issue:''});
  assert.equal(editedSchedule(form).ssid,'home');
});
