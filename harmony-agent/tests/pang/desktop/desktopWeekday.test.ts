// EtaWeekdayPicker and DesktopScheduleText @ bc970716
import assert from 'node:assert/strict';
import test from 'node:test';
import {scheduleMoment,weekdayName} from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedules';

test('the selected app language controls all seven circles, accessible names and schedule summaries',()=>{
  for(const [locale,symbols,first,last,summary] of [
    ['zh-Hans','一二三四五六日','星期一','星期日','周一'],
    ['zh-Hant','一二三四五六日','星期一','星期日','週一'],
    ['en','MTWTFSS','Monday','Sunday','Mon']
  ]){
    const days=[1,2,3,4,5,6,7];
    assert.equal(days.map(day=>weekdayName(day,locale,'narrow')).join(''),symbols);
    assert.equal(weekdayName(1,locale,'long'),first);
    assert.equal(weekdayName(7,locale,'long'),last);
    assert.equal(new Set(days.map(day=>weekdayName(day,locale,'long'))).size,7);
    assert.equal(weekdayName(1,locale),summary);
  }
});

test('today, tomorrow and yesterday follow the local civil date even around midnight and new year',()=>{
  const now=new Date(2026,0,1,23,59).getTime();
  for(const offset of [-1,0,1]){
    const at=new Date(2026,0,1+offset,0,1);
    assert.deepEqual(scheduleMoment(at.toISOString(),'zh-Hans',now),{offset,text:'00:01'});
    assert.deepEqual(scheduleMoment(at.toISOString(),'en',now),{offset,text:'00:01'});
  }
  const later=new Date(2026,0,3,13,5).toISOString();
  assert.deepEqual(scheduleMoment(later,'en',now),{offset:2,text:'Jan 3, 13:05'});
  for(const locale of ['zh-Hans','zh-Hant']){
    assert.deepEqual(scheduleMoment(later,locale,now),{offset:2,text:'1月3日 13:05'});
  }
  assert.equal(scheduleMoment('unavailable','en',now),null);
});
