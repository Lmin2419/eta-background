// Android DesktopScheduleText.rule and every in DesktopScheduleDraft.kt @ bc970716.
import assert from 'node:assert/strict';
import test from 'node:test';
import {checkDraft,readSchedule,scheduleDraft,scheduleInterval,scheduleWeek,scheduleZoneSuffix} from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedules';

test('readable intervals and the edit form use the same largest exact day or hour unit',()=>{
  for(const [seconds,count,unit] of [[0,1,60],[59,1,60],[60,1,60],[179,2,60],[3600,1,3600],
    [5400,90,60],[7200,2,3600],[86400,1,86400],[172800,2,86400],[90000,25,3600]]){
    assert.deepEqual(scheduleInterval(seconds),{count,unit});
    const item=readSchedule({kind:'every',rule:{everySeconds:seconds},title:'Title',prompt:'Prompt'});
    const draft=scheduleDraft(item);
    assert.equal(draft.unit,unit);
    assert.equal(draft.interval,String(count));
    draft.title='New';
    // A title-only edit must preserve the exact original server interval.
    assert.deepEqual(checkDraft(draft,item).fields,{title:'New'});
  }
});

test('weekly labels collapse workdays or a full week, preserve ISO order and exclude invalid days',()=>{
  assert.deepEqual(scheduleWeek([5,1,3,4,2,5]),{kind:'workdays',days:[1,2,3,4,5]});
  assert.deepEqual(scheduleWeek([7,6,5,4,3,2,1]),{kind:'daily',days:[1,2,3,4,5,6,7]});
  const selected=[7,1,3,0,8];
  assert.deepEqual(scheduleWeek(selected),{kind:'weekly',days:[1,3,7]});
  assert.deepEqual(selected,[7,1,3,0,8]);
  assert.deepEqual(scheduleWeek([1,2,3,4,7]),{kind:'weekly',days:[1,2,3,4,7]});
});

test('foreign zones are shown only on clock-dependent rules and never alter a title-only edit',()=>{
  for(const kind of ['daily','weekly','cron','every','at','after','rrule']){
    const item=readSchedule({kind,rule:{timeZone:'Asia/Tokyo',time:'17:00',weekdays:[3],expression:'0 17 * * 3'},
      title:'Title',prompt:'Prompt'});
    assert.equal(scheduleZoneSuffix(item,'Europe/London'),['daily','weekly','cron'].includes(kind)?' (Asia/Tokyo)':'');
    assert.equal(scheduleZoneSuffix(item,'Asia/Tokyo'),'');
    const draft=scheduleDraft(item);
    draft.title='Title 2';
    assert.deepEqual(checkDraft(draft,item,false,'Europe/London').fields,{title:'Title 2'});
  }
  assert.equal(scheduleZoneSuffix(readSchedule({kind:'weekly'}),'UTC'),'');
});

test('DesktopScheduleRule.clock reads plugin seconds and edits use HH:mm while preserving untouched timing',()=>{
  for(const time of ['08:20','08:20:00','08:20:43.456']){
    const item=readSchedule({kind:'weekly',title:'Morning',prompt:'Report',rule:{time,timeZone:'UTC',weekdays:[1]}});
    assert.equal(item.time,'08:20');
    const draft=scheduleDraft(item);
    assert.equal(draft.time,'08:20');
    draft.title='Morning report';
    assert.deepEqual(checkDraft(draft,item).fields,{title:'Morning report'});
    draft.weekdays=[1,4];
    assert.deepEqual(checkDraft(draft,item,false,'UTC').fields.timing,
      {kind:'weekly',time:'08:20',timeZone:'UTC',weekdays:[1,4]});
  }
  const missing=readSchedule({kind:'daily',rule:{time:'08:'}});
  assert.equal(missing.time,'');
  assert.equal(scheduleDraft(missing).time,'09:00');
});
