import test from 'node:test';
import assert from 'node:assert/strict';
import { messageUsageCounts, messageUsageLine } from '../../entry/src/main/ets/core/eta/presentation/messageUsageLine';
import { previewController, LOCAL_USAGE_FIXTURE_REQUEST } from '../../entry/src/main/ets/core/foundation/previewFixture';
import { TokenUsageUi } from '../../entry/src/main/ets/core/eta/model/conversation';

const usage=(input:number|null,output:number|null):TokenUsageUi=>({inputTokens:input,outputTokens:output,contextTokens:null,reasoningTokens:null,cachedTokens:null});
const line=(value:TokenUsageUi|null)=>messageUsageLine(value,'Tokens','Input','Output');
test('measured input/output only; no estimated totals or rates, missing is not zero',()=>{
  assert.equal(line(null),'');
  assert.equal(line(usage(null,null)),'');
  assert.equal(line(usage(12,3)),'Tokens · Input 12 · Output 3');
  assert.equal(line(usage(0,null)),'Tokens · Input 0');
  assert.equal(line(usage(null,0)),'Tokens · Output 0');
  assert.equal(line(usage(-1,3)),'Tokens · Output 3');
  assert.equal(line(usage(0.5,Infinity)),'');
  assert.equal(line({...usage(null,null),contextTokens:99,cachedTokens:6,reasoningTokens:7}),'');
});
test('actual existing preview sends produce measured response statistics and plain unknown remains absent',async()=>{
  const controller=previewController();await controller.initialize();
  for(const question of ['hello',LOCAL_USAGE_FIXTURE_REQUEST]){
    controller.draft(question);await controller.send();await controller.runtime.idle();
  }
  const responses=controller.snapshot().chat.messages.filter(m=>m.kind==='assistant');
  assert.equal(responses.length,2);
  assert.ok(responses.every(m=>!m.isStreaming));
  assert.deepEqual(responses.map(m=>line(m.usage)),['','Tokens · Input 12 · Output 3']);
  await controller.flush();
});

test('native resource arguments retain exact measured counts, including legitimate zero and partial usage',()=>{
  assert.deepEqual(messageUsageCounts(usage(12,3)),{input:'12',output:'3'});
  assert.deepEqual(messageUsageCounts(usage(0,null)),{input:'0',output:null});
  assert.deepEqual(messageUsageCounts(usage(null,Number.MAX_SAFE_INTEGER)),{input:null,output:'9007199254740991'});
  assert.deepEqual(messageUsageCounts(usage(-1,Infinity)),{input:null,output:null});
  assert.deepEqual(messageUsageCounts(null),{input:null,output:null});
});
