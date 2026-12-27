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
  const body=JSON.stringify({messages:[{role:'user',content:'model-failure-incomplete-fixture'}]});
  const chunk=previewOrdinaryIncompleteChunk(body);
  assert.equal(chunk,'data: {"choices":[{"delta":{"content":"Retained incomplete fixture text."},"finish_reason":null}]}\n\n');
  assert.equal(previewOrdinaryHttpFailure(body),null);
  assert.equal(previewOrdinaryIncompleteChunk(JSON.stringify({messages:[{role:'user',content:'model-failure-incomplete-fixture'},{role:'user',content:'later'}]})),null);
});
