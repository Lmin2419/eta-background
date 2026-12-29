import test from 'node:test';
import assert from 'node:assert/strict';
import { previewOrdinaryHttpFailure, previewOrdinaryIncompleteChunk } from '../../../entry/src/main/ets/core/pang/model/modelFailurePreviewFixture';
import { planTools } from '../../../entry/src/main/ets/core/pang/chat/planTool';

test('only the registered planner schema and exact home or standalone names can trigger failure fixtures',()=>{
  const planned=planTools().definitions[0];
  const tool=(name:string)=>({type:'function',function:{name}});
  const request=(tools:unknown[],content:string)=>JSON.stringify({tools,messages:[{role:'user',content}]});
  const web=tool('web_search'),system=tool('system_status'),calendar=tool('calendar_draft');
  for(const valid of [[web,planned],[planned,web,system,calendar]]){
    assert.equal(previewOrdinaryHttpFailure(request(valid,'limit-48'))?.code,'HTTP_429');
    assert.match(previewOrdinaryIncompleteChunk(request(valid,'743030'))||'',/Retained incomplete/);
  }
  for(const invalid of [[planned],[web,tool('update_plan')],[planned,planned,web],[planned,web,system],
      [web,planned,tool('other'),calendar],[planned,calendar,calendar,web]]){
    assert.equal(previewOrdinaryHttpFailure(request(invalid,'limit-48')),null);
    assert.equal(previewOrdinaryIncompleteChunk(request(invalid,'743030')),null);
  }
});
