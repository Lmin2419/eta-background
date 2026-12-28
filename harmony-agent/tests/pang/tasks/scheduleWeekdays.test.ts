// Source: ScheduledTaskEditorScreen.kt and EtaWeekdayPicker.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {scheduleDayShortName,toggleScheduleDay} from '../../../entry/src/main/ets/core/pang/tasks/scheduleWeekdays';

test('weekly editor only removes a day when another one remains and keeps ISO ordering',()=>{
  const friday=[5];
  assert.equal(toggleScheduleDay(friday,5),null);
  assert.deepEqual(friday,[5]);
  assert.deepEqual(toggleScheduleDay(friday,7),[5,7]);
  assert.deepEqual(toggleScheduleDay([5,7],5),[7]);
  assert.deepEqual(toggleScheduleDay([7],1),[1,7]);
  for(const day of [0,1.5,8])assert.equal(toggleScheduleDay(friday,day),null);
});

test('weekly summaries resolve empty resource strings to the actual short day labels for all three languages',()=>{
  for(const lang of ['base','en_US','zh_Hant']){
    const root=new URL('../../../entry/src/main/resources/'+lang+'/element/',import.meta.url);
    const labels=(file:string)=>new Map<string,string>(JSON.parse(readFileSync(new URL(file,root),'utf8')).string
      .map((s:{name:string,value:string})=>[s.name,s.value]));
    const short=labels('pang_task_image_string.json');
    const full=labels('pang_schedule_controls.json');
    const weekdays=['monday','tuesday','wednesday','thursday','friday','saturday','sunday'];
    const spoken=weekdays.map(day=>full.get('pang_schedule_'+day));
    assert.ok(spoken.every(Boolean));
    assert.equal(new Set(spoken).size,7);
    for(let day=1;day<=7;day++){
      const name=short.get('port_day_'+(day-1));
      assert.ok(name);
      assert.equal(scheduleDayShortName(day,lang,''),name);
      assert.equal(scheduleDayShortName(day,lang.replace('_','-'),' '),name);
      assert.equal(scheduleDayShortName(day,lang,'native'),'native');
    }
  }
});
