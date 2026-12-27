// Only in-memory own-app ordinary chat fixtures, no actual provider/network/device.
import test from 'node:test';
import assert from 'node:assert/strict';
import { AgentModelFailure } from '../../../entry/src/main/ets/core/eta/protocol/agentModelFailure';
import { ContextExecutionFailure } from '../../../entry/src/main/ets/core/eta/context/textContextRunner';
import { terminalModelFailureNotice } from '../../../entry/src/main/ets/core/pang/chat/terminalModelFailureNotice';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { HttpTransport } from '../../../entry/src/main/ets/core/model';

class Storage {raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;}}
const generic='本轮未完成。请检查连接和配置后再发送；不会自动重复执行。';
const rate='模型接口暂时限流（HTTP 429）。';
const partialNotice=' 已保留收到的部分内容，不代表任务已完成。';
const delta=(content:string)=>'data: '+JSON.stringify({choices:[{delta:{content},finish_reason:null}]})+'\n\n';
const done='data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n';
const bogus=()=>Object.assign(new Error('fixture ordinary text HTTP 429'),{code:'HTTP_429',retryable:true,cause:AgentModelFailure.http(429,'{}')});

test('only a genuine typed failure, or one known context wrapper, is allowed to supply a fixed reason',()=>{
  const expected:Record<string,string>={
    HTTP_400:'模型请求参数无效（HTTP 400），请检查模型配置。',
    HTTP_401:'模型接口认证失败（HTTP 401），请检查 API Key。',
    HTTP_403:'模型接口拒绝访问（HTTP 403），请检查账户与模型权限。',
    HTTP_404:'模型接口或模型不存在（HTTP 404），请检查接口地址与模型名称。',
    PROVIDER_AUTH_FAILED:'模型接口认证失败，请检查 API Key。',
    CONTEXT_OVERFLOW:'模型上下文超过容量限制。'
  };
  for(const code of Object.keys(expected)){
    const typed=new AgentModelFailure(code,false,'fixture arbitrary text never persisted');
    assert.equal(terminalModelFailureNotice(typed),expected[code]);
    assert.equal(terminalModelFailureNotice(new ContextExecutionFailure(typed,[])),expected[code]);
    assert.equal(terminalModelFailureNotice(new AgentModelFailure(code,true,'fixture')), '');
  }
  assert.equal(terminalModelFailureNotice(AgentModelFailure.http(429,'{}')),rate);
  assert.equal(terminalModelFailureNotice(AgentModelFailure.http(429,'{"error":{"code":"insufficient_quota"}}')),'');
  assert.equal(terminalModelFailureNotice(new AgentModelFailure('PROVIDER_STREAM_ERROR',true,'rate_limit_error')),'');
  assert.equal(terminalModelFailureNotice(new ContextExecutionFailure(bogus(),[])),'');
  assert.equal(terminalModelFailureNotice(bogus()),'');
  assert.equal(terminalModelFailureNotice({code:'HTTP_429',retryable:true}), '');
});
for(const scenario of ['rate','quota','ordinaryPartial','typedPartial','balance','outage','incomplete'] as const){
  test('current chat '+scenario+' notice remains safe and durable after cold reload with no extra request', {timeout:10000},async()=>{
    let ids=0,requests=0;
    const chatStorage=new Storage(),draftStorage=new Storage(),profileStorage=new Storage();
    const profiles=new ProfileRepository(profileStorage,{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'fixture-profile');
    await profiles.load();
    await profiles.save({id:'',name:'Synthetic',baseUrl:'https://fixture.invalid/v1',model:'fixture',models:['fixture'],streaming:true,screenshots:false,allowInsecureHttp:false},'',false);
    const chats=new ConversationRepository(chatStorage,()=> 'c'+ ++ids),drafts=new DraftRepository(draftStorage);
    const transport=():HttpTransport=>({
      cancel(){},
      async post(){assert.fail('fixture only permits stream');},
      async stream(_url,_headers,body,onChunk){
        assert.equal(JSON.parse(body).tools,undefined);
        requests++;
        if(requests===1){onChunk(delta('prior complete fixture'));onChunk(done);return;}
        assert.equal(requests,2);
        if(scenario==='rate')throw AgentModelFailure.http(429,'{}');
        if(scenario==='quota')throw AgentModelFailure.http(429,'{"error":{"code":"insufficient_quota"}}');
        if(scenario==='balance')throw AgentModelFailure.http(402,'{}');
        if(scenario==='outage')throw AgentModelFailure.http(503,'{}');
        onChunk(delta('received fixture partial'));
        if(scenario==='incomplete')return;
        if(scenario==='ordinaryPartial')throw bogus();
        // This is a legitimate typed provider SSE error following accepted text.
        onChunk('data: {"error":{"status":"UNAUTHENTICATED","message":"fixture arbitrary text"}}\n\n');
      }
    });
    const controller=new FoundationController({chats,profiles,drafts,uuid:()=> 'r'+ ++ids,transport,load:async()=>{await chats.load();await drafts.load();}});
    await controller.initialize();
    controller.draft('prior fixture');await controller.send();await controller.runtime.idle();
    const id=controller.snapshot().chat.id,prior=controller.snapshot().chat.rows[0];
    assert.equal(prior.reply,'prior complete fixture');
    controller.draft('current fixture');await controller.send();await controller.runtime.idle();
    controller.draft('unsent fixture');await controller.flush();
    const chat=controller.snapshot().chat,row=chat.rows[1];
    assert.equal(chat.id,id);assert.equal(chat.active,false);assert.equal(chat.rows.length,2);
    assert.equal(row.resultStatus,'failed');assert.deepEqual(chat.rows[0],prior);
    assert.equal(requests,2);assert.equal(chat.input,'unsent fixture');assert.equal(chat.queuedMessages.length,0);
    const partial=scenario==='ordinaryPartial'||scenario==='typedPartial'||scenario==='incomplete';
    const expected=generic+(scenario==='rate'?' '+rate:scenario==='typedPartial'?' 模型接口认证失败，请检查 API Key。':scenario==='balance'?' 服务商额度不足，请检查余额或换模型。':scenario==='outage'?' 服务商暂时不可用，请稍后重试。':scenario==='incomplete'?' 服务返回的数据不完整，请检查模型接口再重试。':'')+(partial?partialNotice:'');
    assert.equal(row.notice,expected);assert.equal(row.reply,partial?'received fixture partial':'');
    assert.ok(chat.error.length>0);
    assert.equal(chatStorage.raw.includes('fixture arbitrary text'),false);
    assert.equal(chatStorage.raw.includes('fixture ordinary text HTTP 429'),false);
    const recovered=new ConversationRepository(chatStorage,()=> 'cold'),draft=new DraftRepository(draftStorage);
    assert.equal(await recovered.load(),0);await draft.load();
    assert.equal(recovered.selectedId,id);assert.equal(recovered.get(id)?.turns[1].notice,expected);
    assert.equal(recovered.get(id)?.turns[1].reply,row.reply);assert.equal(draft.message(id).text,'unsent fixture');assert.equal(requests,2);
  });
}

test('known typed payment, payload, transient outage and frame reasons use fixed Android copy only',()=>{
  const cases:[AgentModelFailure,string][]=[
    [AgentModelFailure.http(402,'{}'),'服务商额度不足，请检查余额或换模型。'],
    [AgentModelFailure.http(413,'{}'),'请求过大，请缩小图片或减少附件。'],
    [AgentModelFailure.incompleteStream('private incomplete frame'),'服务返回的数据不完整，请检查模型接口再重试。'],
    [new AgentModelFailure('INVALID_PROVIDER_FRAME',false,'private frame'),'服务返回的数据不完整，请检查模型接口再重试。']
  ];
  for(const status of [408,500,502,503,504,524,529]){
    cases.push([AgentModelFailure.http(status,'{}'),'服务商暂时不可用，请稍后重试。']);
  }
  for(const [failure,expected] of cases){
    assert.equal(terminalModelFailureNotice(failure),expected);
    assert.equal(terminalModelFailureNotice(new ContextExecutionFailure(failure,[])),expected);
    assert.equal(terminalModelFailureNotice({code:failure.code,retryable:failure.retryable,message:failure.message}), '');
    assert.equal(terminalModelFailureNotice(Object.assign(new Error(failure.message),{code:failure.code,retryable:failure.retryable})), '');
    assert.equal(terminalModelFailureNotice(new AgentModelFailure(failure.code,!failure.retryable,'forged mismatch')), '');
  }
  assert.equal(terminalModelFailureNotice(AgentModelFailure.http(503,'{"error":{"code":"insufficient_quota"}}')),'');
  assert.equal(terminalModelFailureNotice(AgentModelFailure.http(501,'{}')),'');
  assert.equal(terminalModelFailureNotice(new AgentModelFailure('HTTP_5999',true,'private arbitrary code')),'');
});
