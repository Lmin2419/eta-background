// OpenAiChatCompletionsProvider.kt, OpenAiResponsesProvider.kt, AnthropicMessagesProvider.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { modelHttpFailure,ModelHttpStream } from '../../../entry/src/main/ets/core/pang/model/networkFailure';
import { ChatRetryTransport } from '../../../entry/src/main/ets/core/pang/chat/retryCountdown';
import { AgentModelFailure } from '../../../entry/src/main/ets/core/eta/protocol/agentModelFailure';

const detail=JSON.stringify({error:{code:'insufficient_quota',message:'private diagnostic'}});
const padded=detail+' '.repeat(70000);
test('a large HTTP 429 retains upfront billing evidence and cannot schedule automatic retries',async()=>{
  const error=modelHttpFailure(429,padded,0);
  let calls=0;
  const retry=new ChatRetryTransport({cancel(){},async post(){calls++;throw error;}},'run',()=>true,()=>{});
  await assert.rejects(retry.post('url',{},'body'),value=>value===error);
  assert.equal(calls,1);assert.equal(error.code,'MODEL_BILLING');
  assert.equal(error.retryable,false);assert.equal(error.retryAfterMs,undefined);
  assert.doesNotMatch(error.message,/private diagnostic|insufficient_quota/);
});
test('classification uses the first 16384 UTF-8 bytes, not UTF-16 length or a suffix after the preview',()=>{
  const message=(filler:string)=>JSON.stringify({padding:filler,error:{status:'UNAUTHENTICATED',message:'private diagnostic'}});
  const fill='🙂'.repeat(4000);
  const left=16384-Buffer.byteLength(message(fill));
  const fits=message(fill+' '.repeat(left));
  assert.equal(Buffer.byteLength(fits),16384);
  assert.equal(modelHttpFailure(400,fits).code,'PROVIDER_AUTH_FAILED');
  const tooLarge=message(fill+' '.repeat(left+1));
  assert.equal(Buffer.byteLength(tooLarge),16385);
  assert.equal(modelHttpFailure(400,tooLarge).code,'HTTP_400');
  const hidden=modelHttpFailure(429,'界'.repeat(5500)+' billing',1000);
  assert.equal(hidden.retryable,true);assert.equal(hidden.retryAfterMs,1000);
  assert.doesNotMatch(hidden.message,/界|billing|private diagnostic/);
});
test('stream errors use the same prefix whichever callback arrives first, while successful JSON passes intact',()=>{
  for(const first of [false,true]){
    const stream=new ModelHttpStream(()=>assert.fail('provider error reached answer parser'));
    stream.headers({'Retry-After':'2'});
    if(first)stream.status(429);
    stream.push(detail.slice(0,12));stream.push(padded.slice(12));
    if(!first)assert.equal(stream.end(''),false);
    assert.throws(()=>first?stream.end(''):stream.status(429),err=>err instanceof AgentModelFailure&&
      err.code==='MODEL_BILLING'&&!err.retryable&&!err.message.includes('private diagnostic'));
    let observed='';
    const answer=JSON.stringify({choices:[{message:{role:'assistant',content:'answer😃'.repeat(12000)}}]});
    const valid=new ModelHttpStream(chunk=>{observed+=chunk;});
    if(first)valid.status(200);
    valid.push(answer.slice(0,16384));valid.push(answer.slice(16384));valid.end('');
    if(!first)valid.status(200);
    assert.equal(observed,answer);
  }
});

import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
test('the ordinary home send path keeps a durable balance notice without recording the provider body',async()=>{
  const c=previewController();await c.initialize();
  c.draft('quota-prefix-51');await c.send();await c.runtime.idle();await c.flush();
  const chat=c.snapshot().chat,turns=c.ports.chats.get(chat.id)!.turns;
  assert.equal(turns.length,1);
  assert.equal(turns[0].status,'failed');
  assert.match(turns[0].notice,/服务商额度不足/);
  assert.doesNotMatch(JSON.stringify(turns),/SYNTHETIC PRIVATE BODY|insufficient_quota/);
  assert.equal(chat.messages.some(m=>m.kind==='notice'&&m.code==='ModelRetry'),false);
});
