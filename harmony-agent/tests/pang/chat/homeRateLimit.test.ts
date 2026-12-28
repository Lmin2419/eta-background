import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import test from 'node:test';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { previewOrdinaryHttpFailure } from '../../../entry/src/main/ets/core/pang/model/modelFailurePreviewFixture';

test('B7 a 429 is distinct from billing, provider details stay private and cancellation restores the unsent draft',async()=>{
  const c=previewController();await c.initialize();
  const prompt='limit-48',id=c.snapshot().chat.id;
  c.draft(prompt);await c.send();await c.runtime.idle();await c.flush();
  const failed=()=>{
    const chat=c.snapshot().chat;
    assert.equal(chat.rows.length,1);
    assert.equal(chat.rows[0].resultStatus,'failed');
    assert.equal(chat.rows[0].request,prompt);
    assert.match(chat.rows[0].notice,/模型接口暂时限流（HTTP 429）。/);
    assert.doesNotMatch(JSON.stringify(chat),/额度不足|SYNTHETIC PRIVATE BODY MUST NOT DISPLAY/);
    assert.deepEqual(chat.failedRetryNoticeIds,[chat.rows[0].id+'-notice']);
    return chat.rows[0].id;
  };
  const before=failed();
  await c.requestMessageMutation(before+'-notice','regenerate');await c.runtime.idle();await c.flush();
  const revised=failed();
  assert.notEqual(revised,before);
  c.draft('unsent');c.editMessage(revised+'-user');
  assert.equal(c.snapshot().chat.input,prompt);
  c.cancelMessageEdit();
  assert.equal(c.snapshot().chat.input,'unsent');
  await c.flush();await c.newConversation();await c.selectConversation(id);
  assert.equal(failed(),revised);
  assert.equal(c.snapshot().chat.input,'unsent');
  c.editMessage(revised+'-user');c.draft(prompt+'-retry');
  await c.send();await c.runtime.idle();await c.flush();
  await c.newConversation();await c.selectConversation(id);
  const restored=c.snapshot().chat;
  assert.equal(restored.rows.length,1);
  assert.equal(restored.rows[0].resultStatus,'completed');
  assert.equal(restored.rows[0].request,prompt+'-retry');
  assert.match(restored.rows[0].reply,/列表第二项/);
  assert.doesNotMatch(JSON.stringify(restored),/模型接口暂时限流|SYNTHETIC PRIVATE BODY MUST NOT DISPLAY/);
  assert.deepEqual(restored.failedRetryNoticeIds,[]);
  assert.equal(restored.input,'');
  assert.equal(restored.title,'limit-48-retry'); // 改写第一句话，自动来的标题跟着换（安卓 AgentAppState.kt:2233）
});
test('B7 native and preview only select the synthetic 429 for the final exact prompt',()=>{
  const root=fileURLToPath(new URL('../../../scripts/pang-ci/native/',import.meta.url));
  const failures=JSON.parse(execFileSync('python3',['-B','-c','import model_server as m,json;print(json.dumps(m.FAILURES))'],
    {cwd:root,encoding:'utf8'})) as Record<string,number>;
  const request=(texts:string[])=>previewOrdinaryHttpFailure(JSON.stringify({messages:texts.map(content=>({role:'user',content}))}));
  assert.equal(failures['limit-48'],429);
  assert.equal(failures['limit-48-retry'],undefined);
  assert.equal(request(['limit-48'])?.code,'HTTP_429');
  assert.equal(request(['limit-48','limit-48-retry']),null);
});
