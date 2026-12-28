import test from 'node:test';
import assert from 'node:assert/strict';
import { previewOrdinaryHttpFailure, previewOrdinaryIncompleteChunk } from '../../../entry/src/main/ets/core/pang/model/modelFailurePreviewFixture';
import { terminalModelFailureNotice } from '../../../entry/src/main/ets/core/pang/chat/terminalModelFailureNotice';

test('ordinary failure Previewer fixture matches exact final user text only and reports fixed reason',()=>{
  const request=(messages:Record<string,unknown>[],extra:Record<string,unknown>={})=>JSON.stringify({messages,...extra});
  const user=(content:unknown)=>({role:'user',content});
  const first='model-failure-402-fixture', second='model-failure-503-fixture';
  const balance=previewOrdinaryHttpFailure(request([user(first)]));
  assert.equal(balance?.code,'HTTP_402');
  assert.equal(terminalModelFailureNotice(balance),'服务商额度不足，请检查余额或换模型。');
  const outage=previewOrdinaryHttpFailure(request([user(first),user([{type:'text',text:second}])]));
  assert.equal(outage?.code,'HTTP_503');
  assert.equal(terminalModelFailureNotice(outage),'服务商暂时不可用，请稍后重试。');
  for(const raw of [
    'not json', request([user(first),user('ordinary text')]),
    request([user('prefix '+first)]),request([user(first+' suffix')]),request([{role:'assistant',content:first}]),
    request([user([{type:'text',text:first},{type:'text',text:'other'}])]),
    request([user(first)],{tools:[]}),request([{...user(first),tool_calls:[]}])
  ])assert.equal(previewOrdinaryHttpFailure(raw),null);
});

test('incomplete Previewer fixture emits ordinary partial chunk and never a terminal event',()=>{
  const body=JSON.stringify({messages:[{role:'user',content:'743030'}]});
  const chunk=previewOrdinaryIncompleteChunk(body);
  assert.equal(chunk,'data: {"choices":[{"delta":{"content":"Retained incomplete fixture text."},"finish_reason":null}]}\n\n');
  assert.equal(previewOrdinaryHttpFailure(body),null);
  assert.equal(previewOrdinaryIncompleteChunk(JSON.stringify({messages:[{role:'user',content:'743030'},{role:'user',content:'later'}]})),null);
});

test('the home tool set can exercise HTTP and interrupted replies, without triggering on other requests',()=>{
  const tools=['web_search','system_status','calendar_draft'].map(name=>({type:'function',function:{name}}));
  const body=(content:string,definitions:object[],role='user')=>JSON.stringify({messages:[{role,content}],tools:definitions});
  const billing='model-failure-402-fixture';
  assert.equal(previewOrdinaryHttpFailure(body(billing,tools))?.code,'HTTP_402');
  assert.equal(previewOrdinaryHttpFailure(body('model-failure-503-fixture',tools.slice().reverse()))?.code,'HTTP_503');
  assert.match(previewOrdinaryIncompleteChunk(body('743030',tools))||'',/Retained incomplete fixture text/);
  for(const invalid of [tools.slice(1),[...tools,tools[0]],[tools[0],tools[1],tools[1]],
    [tools[0],tools[1],{type:'function',function:{name:'read_web_page'}}],
    [tools[0],tools[1],{type:'other',function:{name:'calendar_draft'}}]]){
    assert.equal(previewOrdinaryHttpFailure(body(billing,invalid)),null);
    assert.equal(previewOrdinaryIncompleteChunk(body('743030',invalid)),null);
  }
  assert.equal(previewOrdinaryHttpFailure(body(billing,tools,'tool')),null);
});
