// EtaWeekdayPicker and DesktopScheduleText @ bc970716
import {readFileSync} from 'node:fs';
import assert from 'node:assert/strict';
import test from 'node:test';
import {readSchedule,scheduleEntry,scheduleSection,scheduleMoment,weekdayName} from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedules';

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

test('the desktop landing card counts active schedules but only shows a valid next delivery',()=>{
  const row=(status:string,scheduledAt:string)=>readSchedule({status,scheduledAt});
  const empty=row('active',''),invalid=row('active','bad date');
  const stopped=row('paused','2026-01-02T09:00:00Z'),ended=row('ended','2026-01-03T09:00:00Z');
  const next=row('active','2026-01-04T09:00:00Z'),later=row('active','2026-01-05T09:00:00Z');
  assert.deepEqual(scheduleEntry([]),{active:0,next:''});
  assert.deepEqual(scheduleEntry([stopped,ended,empty,invalid]),{active:2,next:''});
  assert.deepEqual(scheduleEntry([later,invalid,next,ended,stopped,empty]),{active:4,next:next.scheduledAt});
});

test('delivery order is by time then title within each section, without mutating the source',()=>{
  const row=(title:string,status:string,scheduledAt:string)=>readSchedule({title,status,scheduledAt});
  const rows=[row('missing','active',''),row('last','active','2026-01-05T02:00:00Z'),
    row('paused','paused','2026-01-02T09:00:00Z'),row('beta','active','2026-01-04T09:00:00Z'),
    row('alpha','active','2026-01-04T09:00:00Z')];
  assert.deepEqual(scheduleSection(rows,'active').map(item=>item.title),['alpha','beta','last','missing']);
  assert.deepEqual(scheduleSection(rows,'paused').map(item=>item.title),['paused']);
  assert.deepEqual(scheduleSection(rows,'ended'),[]);
  assert.deepEqual(rows.map(item=>item.title),['missing','last','paused','beta','alpha']);
});

test('all three ArkUI bundles pair each picker glyph with its own full accessible weekday',()=>{
  for(const [dir,locale] of [['base','zh-Hans'],['en_US','en'],['zh_Hant','zh-Hant']]){
    const labels=(file:string)=>{
      const source=new URL('../../../entry/src/main/resources/'+dir+'/element/'+file+'.json',import.meta.url);
      const doc=JSON.parse(readFileSync(source,'utf8')) as {string:{name:string,value:string}[]};
      return new Map(doc.string.map(row=>[row.name,row.value]));
    };
    const glyphs=labels('pang_task_image_string'),names=labels('pang_desktop_weekdays');
    for(let day=1;day<=7;day++){
      assert.equal(glyphs.get('port_day_'+String(day-1)),weekdayName(day,locale,'narrow'));
      assert.equal(names.get('pang_weekday_long_'+day),weekdayName(day,locale,'long'));
    }
  }
});
