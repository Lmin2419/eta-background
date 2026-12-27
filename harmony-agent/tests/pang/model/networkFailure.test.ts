// Ported from app/src/test/kotlin/io/github/mangi/eta/agent/model/ProviderRetry37Test.kt @ bc97071
import assert from 'node:assert/strict';
import test from 'node:test';
import {modelHttpFailure,modelNetworkFailure,ModelHttpStream} from '../../../entry/src/main/ets/core/pang/model/networkFailure';
import {terminalModelFailureNotice as notice} from '../../../entry/src/main/ets/core/pang/chat/terminalModelFailureNotice';
import {ContextExecutionFailure} from '../../../entry/src/main/ets/core/eta/context/textContextRunner';

test('NetworkKit offline, timeouts, refusal, balance and service failures have independent durable notices',()=>{
  for(const code of [2300005,2300006,2300007,2300018,2300052,2300055,2300056]){
    assert.equal(notice(modelNetworkFailure(code)),'连接中断，请检查网络后重试。');
  }
  assert.match(notice(modelNetworkFailure(2300028)),/等待超时/);
  assert.equal(notice(modelNetworkFailure(2300060)),'');
  assert.match(notice(modelHttpFailure(401,'{}')),/认证失败/);
  assert.match(notice(modelHttpFailure(403,'{}')),/拒绝访问/);
  assert.match(notice(modelHttpFailure(402,'{}')),/额度不足/);
  assert.match(notice(modelHttpFailure(429,'{}')),/限流/);
  for(const status of [500,501,502,503,504,529])assert.match(notice(modelHttpFailure(status,'{}')),/暂时不可用/);
  assert.match(notice(modelHttpFailure(400,'{"error":{"details":[{"reason":"API_KEY_EXPIRED"}]}}')),/认证失败/);
});
test('only structured billing codes override rate limiting in platform responses',()=>{
  for(const code of ['insufficient_quota','quota_exceeded','billing_error','usage_limit_reached']){
    const failure=modelHttpFailure(429,JSON.stringify({error:{code,message:'sensitive provider detail'}}));
    assert.equal(notice(new ContextExecutionFailure(failure,[])),'服务商额度不足，请检查余额或换模型。');
    assert.doesNotMatch(failure.message,/sensitive/);
  }
  assert.equal(notice(modelHttpFailure(429,'{"error":{"message":"billing"}}')),'');
});
test('error bodies are never emitted, whether NetworkKit delivers the HTTP status first or last',()=>{
  for(const first of [true,false]){
    const parser=new ModelHttpStream(()=>assert.fail('error body reached response parser'));
    if(first)assert.equal(parser.status(429),false);
    parser.push('{"error":{"code":"insuff');
    parser.push('icient_quota","message":"private"}}');
    if(!first)assert.equal(parser.end(''),false);
    assert.throws(()=>first?parser.end(''):parser.status(429),error=>notice(error).includes('额度不足'));
  }
});
test('keeps SSE live before HTTP completion and releases successful JSON exactly once',()=>{
  const chunks:string[]=[];
  const stream=new ModelHttpStream(chunk=>{chunks.push(chunk);});
  stream.push('da');stream.push('ta: first\n\n');stream.push('data: second\n\n');
  assert.deepEqual(chunks,['data: first\n\n','data: second\n\n']);
  assert.equal(stream.end(''),false);assert.equal(stream.status(200),true);
  const json=new ModelHttpStream(chunk=>{chunks.push(chunk);});
  json.push('{"choices":');json.status(200);
  assert.equal(json.end('[]}'),true);assert.equal(chunks.length,3);assert.equal(chunks[2],'{"choices":[]}');
});

import { previewOrdinaryHttpFailure } from '../../../entry/src/main/ets/core/pang/model/modelFailurePreviewFixture';
import { WEB_TOOLS } from '../../../entry/src/main/ets/core/webTools';
test('preview failures still exercise the actual ordinary chat transport when web search is advertised',()=>{
  const request=(content:string,tools:object[])=>JSON.stringify({messages:[{role:'user',content}],tools});
  const search=WEB_TOOLS.filter(t=>(t.function as {name:string}).name==='web_search');
  assert.match(notice(previewOrdinaryHttpFailure(request('model-network-fixture',search))),/检查网络/);
  assert.match(notice(previewOrdinaryHttpFailure(request('model-timeout-fixture',search))),/等待超时/);
  assert.match(notice(previewOrdinaryHttpFailure(request('model-failure-402-fixture',search))),/额度不足/);
  assert.equal(previewOrdinaryHttpFailure(request('model-network-fixture',WEB_TOOLS)),null);
});
