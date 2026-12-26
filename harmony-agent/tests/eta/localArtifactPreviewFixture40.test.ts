import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController, previewReplyChunks, LOCAL_ARTIFACT_FIXTURE_REQUEST } from '../../entry/src/main/ets/core/foundation/previewFixture';

const original=['这是预览数据。','\n\n','回复会逐段显示，','也可以点击停止。','\n\n**可以继续切换会话、编辑模型或查看侧栏。**','\n\n1. 列表第一项\n','2. 列表第二项'];
const messages=(...values:unknown[])=>JSON.stringify({messages:values});
const trigger={role:'user',content:LOCAL_ARTIFACT_FIXTURE_REQUEST};

test('preview fixture matches only the exact last user message, otherwise preserves original chunks',()=>{
 for(const body of ['invalid',messages(),messages({role:'assistant',content:LOCAL_ARTIFACT_FIXTURE_REQUEST}),messages({role:'user',content:'x'+LOCAL_ARTIFACT_FIXTURE_REQUEST}),messages(trigger,{role:'user',content:'hello'})]) {
  assert.deepEqual(previewReplyChunks(body),original);
 }
 assert.equal(previewReplyChunks(messages(trigger)).length,5);
 assert.deepEqual(previewReplyChunks(messages({role:'user',content:[{type:'text',text:LOCAL_ARTIFACT_FIXTURE_REQUEST}]})),previewReplyChunks(messages(trigger)));
});

test('real preview controller sends the fixture through existing streaming chat and commits it, ordinary next turn remains unchanged',async()=>{
 const controller=previewController(); await controller.initialize();
 controller.draft(LOCAL_ARTIFACT_FIXTURE_REQUEST); await controller.send(); await controller.runtime.idle();
 const first=controller.snapshot().chat.rows[0];
 assert.equal(first.resultStatus,'completed');
 assert.equal(first.reply,previewReplyChunks(messages(trigger)).join(''));
 controller.draft('hello'); await controller.send(); await controller.runtime.idle();
 const rows=controller.snapshot().chat.rows;
 assert.equal(rows.length,2); assert.equal(rows[1].resultStatus,'completed');
 assert.equal(rows[1].reply,original.join(''));
 await controller.flush();
});
