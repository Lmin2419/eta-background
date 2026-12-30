import test from 'node:test';
import assert from 'node:assert/strict';
import { batterySummary, SystemTools } from '../../../entry/src/main/ets/core/systemTools';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { installPreviewSystemTools, previewSystemCall } from '../../../entry/src/main/ets/core/foundation/previewSystemTools';

for(const [text,allowed,reason] of [
 ['status-check-48',false,'Fixture battery'],
 ['calendar-cancel-48',false,'未获用户确认'],
 ['calendar-cancel-48',true,'取消了日历编辑'],
 ['calendar-invalid-48',true,'日历时间范围无效']
] as const){
 test('preview goes through chat dispatch and records '+reason,async()=>{
   const c=previewController();
   const confirmations:string[]=[];
   installPreviewSystemTools(c,async(_label,parameters)=>{
     confirmations.push(String(parameters.title));
     return allowed;
   });
   await c.initialize();
   c.draft(text);await c.send();await c.runtime.idle();await c.flush();
   const state=c.snapshot(),status=text.startsWith('status');
   assert.deepEqual(confirmations,status?[]:['Planning 48']);
   assert.deepEqual(state.chat.messages.map(row=>row.kind),['user','tool','assistant']);
   const step=state.chat.messages.find(row=>row.kind==='tool')!;
   assert.equal(step.toolName,status?'system_status':'calendar_draft');
   assert.equal(step.status,status?'Success':'Failed');
   assert.ok(JSON.stringify(step).includes(reason),JSON.stringify(step));
   assert.match(state.chat.rows[0].reply,/这是预览数据/);
 });
}
test('ordinary text cannot trigger a calendar or status fixture by substring',()=>{
 for(const text of ['calendar-cancel-48 tomorrow','status-check-48.','please calendar-invalid-48'])assert.equal(previewSystemCall(text),'');
});

test('a battery step persists just the validated percentage and its label',()=>{
  for(const percent of [0,81,100]){
    assert.equal(batterySummary(JSON.stringify({batteryPercent:percent,networkBearerTypes:'fixture-private',time:'fixture-private'}),'🔋'),'🔋 '+percent+'%');
  }
  for(const raw of ['bad','null','{}','{"batteryPercent":"81"}','{"batteryPercent":-1}','{"batteryPercent":82.5}','{"batteryPercent":101}']){
    assert.equal(batterySummary(raw,'🔋'),'');
  }
});


test('calendar creation matches Android code points, offset instants and duration',async()=>{
  const recorded:Array<[string,number,number]>=[];
  const tools=new SystemTools({foreground:()=>true,status:async()=>'',contact:async()=>'',location:async()=>'',
    calendar:async(title,start,end)=>recorded.push([title,start,end])},[]);
  const start='2028-02-29T23:00:30.123456789+08:00',end='2030-03-01T01:00-02:00';
  const create=(title:string,start_time=start,end_time=end)=>
    tools.execute('calendar_draft',{title,start_time,end_time},new RunControl());
  const title='📆'.repeat(200);
  assert.equal((await create(title)).ok,true);
  assert.deepEqual(recorded,[[title,Date.parse('2028-02-29T15:00:30.123Z'),Date.parse('2030-03-01T03:00Z')]]);
  for(const bad of [' ',title+'a','bad\u0000event'])await assert.rejects(create(bad),/日历标题/);
  for(const bad of ['2027-02-29T12:00Z','2028-04-31T15:00Z','2028-03-01T09:00+18:01','2028-02-29T24:00Z','2028-01-08T07:12']){
    await assert.rejects(create(title,bad),/日历时间/);
  }
  await assert.rejects(create(title,start,'2028-02-29T15:00:30.123Z'),/日历时间范围/);
  assert.equal(recorded.length,1);
});

test('only a negative SDK event ID means the user cancelled the calendar editor',async()=>{
  const run=(calendar:()=>Promise<number>)=>new SystemTools({foreground:()=>true,status:async()=>'',contact:async()=>'',
    location:async()=>'',calendar},[]).execute('calendar_draft',{title:'test',start_time:'2032-01-01T01:00Z',
    end_time:'2032-01-01T02:00Z'},{checkpoint:async()=>{},check:()=>{}} as RunControl);
  for(const bad of [undefined,null,0,NaN,1.5,'5']){
    const result=await run(async()=>bad as number);
    assert.equal(result.ok,false);
    assert.equal(result.code,'CALENDAR_UNAVAILABLE');
    assert.doesNotMatch(result.message||'',/取消/);
  }
  const denied=await run(async()=>{throw new Error('private calendar data');});
  assert.equal(denied.code,'CALENDAR_UNAVAILABLE');
  assert.doesNotMatch(JSON.stringify(denied),/private|取消/);
  const cancelled=await run(async()=>-1);
  assert.equal(cancelled.ok,false);
  assert.match(cancelled.message||'',/取消/);
  const saved=await run(async()=>1);
  assert.equal(saved.ok,true);
});
