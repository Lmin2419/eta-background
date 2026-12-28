import test from 'node:test';
import assert from 'node:assert/strict';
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

import { batterySummary } from '../../../entry/src/main/ets/core/systemTools';
test('a battery step persists just the validated percentage and its label',()=>{
  for(const percent of [0,81,100]){
    assert.equal(batterySummary(JSON.stringify({batteryPercent:percent,networkBearerTypes:'fixture-private',time:'fixture-private'}),'🔋'),'🔋 '+percent+'%');
  }
  for(const raw of ['bad','null','{}','{"batteryPercent":"81"}','{"batteryPercent":-1}','{"batteryPercent":82.5}','{"batteryPercent":101}']){
    assert.equal(batterySummary(raw,'🔋'),'');
  }
});
