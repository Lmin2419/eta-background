import assert from 'node:assert/strict';
import test from 'node:test';
import { modelIssue } from '../../../entry/src/main/ets/core/pang/chat/modelIssue';
import { terminalModelFailureNotice } from '../../../entry/src/main/ets/core/pang/chat/terminalModelFailureNotice';
import { AgentModelFailure } from '../../../entry/src/main/ets/core/eta/protocol/agentModelFailure';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

const translate=(key:string)=>key;
test('only classified model problems can open provider settings, and a retry does not expose transport bodies',()=>{
  for(const [code,retryable,reason,configure] of [
    ['HTTP_429',true,'busy',false],['HTTP_401',false,'key',true],['HTTP_402',false,'balance',true],
    ['HTTP_403',false,'permission',true],['HTTP_404',false,'missing',true],['HTTP_503',true,'outage',false],
    ['MODEL_CONNECTION_FAILED',true,'network',false],['HTTP_413',false,'payload',false],['CONTEXT_OVERFLOW',false,'context',false]
  ] as const){
    const reasonText=terminalModelFailureNotice(new AgentModelFailure(code,retryable,'private server body'));
    const issue=modelIssue('本轮未完成。请检查连接和配置后再发送；不会自动重复执行。 '+reasonText,translate);
    assert.equal(issue?.titleKey,'refine37_'+reason);assert.equal(issue?.configure,configure);
    assert.doesNotMatch(issue!.details,/private server body/);
  }
  assert.equal(modelIssue('Unknown provider problem',translate),undefined);
});
test('Android notice details remove credentials, tokens and paths before preview or copy',()=>{
  const detail=modelIssue('refine37_key\nAuthorization: Bearer syntheticValue\nCookie: session=syntheticValue\nhttps://example.org/private/path?q=syntheticValue\n'+'a'.repeat(1400),translate);
  assert.ok(detail?.configure);assert.ok(detail.details.length<=1024);assert.doesNotMatch(detail.details,/syntheticValue|private\/path/);
});
test('reviewing an interrupted answer asks once without resending tools, retains prior messages and unsent text',async()=>{
 const c=previewController(true);await c.initialize();
 const chats=c.ports.chats,id=chats.selectedId,profile=c.ports.profiles.document.profiles[0];
 await chats.begin(id,'question',profile.model,profile.id,'chat','interrupted');
 await chats.finish(id,'interrupted','failed','partial','stored failure');
 const message='interrupted-notice';assert.ok(c.canReviewInterrupted(id,message));
 let requests=0;
 profile.streaming=false;
 c.ports.transport=()=>({cancel(){},async post(_url,_headers,body){
   requests++;
   assert.equal(JSON.parse(body).messages.at(-1).content,'review remaining steps');
   return JSON.stringify({choices:[{message:{role:'assistant',content:'done'},finish_reason:'stop'}]});
 }});
 c.draft('unsent draft');
 await c.reviewInterrupted(id,message,'review remaining steps');await c.runtime.idle();
 assert.equal(requests,1);assert.equal(c.snapshot().chat.input,'unsent draft');
 assert.equal(chats.get(id)?.turns[0].reply,'partial');assert.equal(chats.get(id)?.turns[1].reply,'done');
 assert.equal(c.canReviewInterrupted(id,message),false);
 await c.reviewInterrupted(id,message,'retry?');assert.equal(requests,1);
});

import { diagnostic,issueCard,useUnknownIssueTitle } from '../../../entry/src/main/ets/core/pang/chat/modelIssue';
test('unknown model notices show a next step and never leak the provider address, path or credential',()=>{
  for(const value of ['  ','null',' Null ']){
    const card=issueCard(value,k=>k);
    assert.equal(card.titleKey,'failure_previous_unsure');assert.equal(card.details,'');assert.equal(card.configure,false);
  }
  const card=issueCard('Unknown response\nhttps://account.invalid/log?query=private\n/home/name/log\nCookie: session=private',k=>k);
  assert.equal(card.titleKey,'failure_previous_unsure');
  assert.match(card.details,/Unknown response/);assert.doesNotMatch(card.details,/account|private|name|session/);
  assert.equal(diagnostic('a'.repeat(4200)).length,1024);
  const localized=issueCard('本轮未完成。请检查连接和配置后再发送；不会自动重复执行。',k=>'translated '+k);
  assert.equal(localized.details,'translated pang_failure_intro');
});

test('the durable partial warning remains inline, arbitrary server text stays in redacted details',()=>{
  const generic='本轮未完成。请检查连接和配置后再发送；不会自动重复执行。';
  const partial=' 已保留收到的部分内容，不代表任务已完成。';
  const unknown=(text:string)=>useUnknownIssueTitle(text,issueCard(text,k=>k));
  assert.equal(unknown(generic+partial),false);
  assert.equal(unknown(generic),true);
  assert.equal(unknown('uncategorized provider text'+partial),true);
  assert.equal(unknown(''),true);
});
