import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { AgentModelFailure } from '../../../entry/src/main/ets/core/eta/protocol/agentModelFailure';
import { failureNoticeParts,terminalModelFailureNotice } from '../../../entry/src/main/ets/core/pang/chat/terminalModelFailureNotice';

function strings(language:string):Record<string,string>{
  const path=new URL('../../../entry/src/main/resources/'+language+'/element/pang_chat_failure_string.json',import.meta.url);
  const values=JSON.parse(readFileSync(path,'utf8')).string as {name:string;value:string}[];
  return Object.fromEntries(values.map(v=>[v.name,v.value]));
}

const defaults=strings('base');
const intro='本轮未完成。请检查连接和配置后再发送；不会自动重复执行。';
const partial='已保留收到的部分内容，不代表任务已完成。';

test('B7 each known failure has a localized reason in addition to the retry and retention notices',()=>{
  const transient=['HTTP_429','HTTP_503','MODEL_CONNECTION_FAILED','MODEL_TIMEOUT','STREAM_INCOMPLETE'];
  const permanent=['HTTP_400','HTTP_401','HTTP_403','HTTP_404','HTTP_413','PROVIDER_AUTH_FAILED','CONTEXT_OVERFLOW',
    'MODEL_BILLING','MODEL_OUTAGE','HTTP_402','INVALID_PROVIDER_FRAME'];
  assert.equal(defaults.pang_failure_intro,intro);
  assert.equal(defaults.pang_failure_partial,partial);
  const keys=new Set<string>();
  for(const code of transient.concat(permanent)){
    const reason=terminalModelFailureNotice(new AgentModelFailure(code,transient.includes(code),'ignored'));
    assert.ok(reason,code);
    for(const suffix of ['', ' '+partial]){
      const notice=intro+' '+reason+suffix;
      const parts=failureNoticeParts(notice);
      assert.ok(parts,code);
      keys.add(parts.reason);
      assert.equal(parts.partial,!!suffix);
      assert.equal(defaults['pang_failure_'+parts.reason],reason);
      assert.equal(failureNoticeParts(notice+' extra context'),undefined);
    }
  }
  assert.equal(keys.size,13);
  const source=readFileSync(new URL('../../../entry/src/main/ets/ui/eta/components/ChatMessageItem.ets',import.meta.url),'utf8');
  for(const key of [...keys,'intro','partial']){
    const name='pang_failure_'+key;
    assert.ok(source.includes('app.string.'+name));
    assert.ok(strings('zh_Hant')[name]);
    assert.match(strings('en_US')[name],/^[^\u4e00-\u9fff]+$/);
  }
});

test('B7 custom explanations and imported or redacted diagnostics are left intact',()=>{
  assert.deepEqual(failureNoticeParts(intro),{reason:'',partial:false});
  assert.deepEqual(failureNoticeParts(intro+' '+partial),{reason:'',partial:true});
  for(const value of ['',partial,' '+intro,intro+'  '+partial,intro+' HTTP 429',intro+' ... '+partial,defaults.pang_failure_limit]){
    assert.equal(failureNoticeParts(value),undefined);
  }
});
