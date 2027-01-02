import assert from 'node:assert/strict';
import test from 'node:test';
import { readFileSync } from 'node:fs';
import { noticeMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { hasRepeatedStopNotice } from '../../../entry/src/main/ets/core/pang/chat/stoppedNoticePresentation';

const reason = '已停止生成，收到的内容已保留';
const warning = '已保留收到的部分内容，不代表任务已完成。';
const stored = reason + ' ' + warning;

test('A5 only the exact default manual stop pair has a shorter display form, without changing its durable text', () => {
  const notice = noticeMessage('m','Stopped',stored);
  assert.ok(hasRepeatedStopNotice(notice));
  assert.equal(notice.detail, stored);
  for (const value of [reason,warning,'other '+warning,stored+' extra context','extra context '+stored,null]) {
    assert.equal(hasRepeatedStopNotice(noticeMessage('m','Stopped',value)), false);
  }
});

test('A5 interrupted and failed responses keep their own diagnostics', () => {
  for (const code of ['RuntimeFailed','Interrupted','EmptyResult'] as const) {
    assert.equal(hasRepeatedStopNotice(noticeMessage('m',code,stored)), false);
  }
});

test('A5 every locale still warns that retaining partial output does not imply completion', () => {
  for (const locale of ['base','en_US','zh_Hant']) {
    const file = new URL('../../../entry/src/main/resources/'+locale+'/element/pang_chat_notice_string.json',import.meta.url);
    const rows: {name:string; value:string}[] = JSON.parse(readFileSync(file,'utf8')).string;
    const text = rows.find(row => row.name === 'pang_chat_partial_stop')?.value ?? '';
    assert.match(text, locale==='base'?/已停止生成，收到的内容已保留。这不代表任务已完成。/:
      locale==='zh_Hant'?/內容已保留。這不代表任務已完成。/:/partial reply was saved.*incomplete/);
    assert.equal((text.match(/保留|saved/g) || []).length,1);
  }
});

import { foundationChatMessages } from '../../../entry/src/main/ets/core/eta/foundationChatMessages';
import { toolActivityMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';

test('Manual stop preserves partial text and has only a localized title, with or without tool evidence', () => {
  for (const notice of [reason,stored,'']) {
    const row = {id:'r',request:'prompt',reply:notice===reason?'':'partial',model:'test',status:'',reasoning:'',
      notice,resultStatus:'stopped' as const,active:false};
    const steps = new Map([['r',[toolActivityMessage('t','read_file','Success')]]]);
    for (const tools of [undefined,steps]) {
      const result=foundationChatMessages([row],[],tools);
      const status=result.filter(m=>m.kind==='notice');
      assert.equal(status.length,1);
      assert.equal(status[0].code,'Stopped');
      assert.equal(status[0].detail,null);
      assert.equal(row.notice,notice);
      assert.deepEqual(result.filter(m=>m.kind==='assistant').map(m=>m.content),row.reply?[row.reply]:[]);
      assert.equal(result.filter(m=>m.completion).length,tools?1:0);
      if(tools){
        assert.equal(status[0].completion?.outcome,'stopped');
        assert.equal(status[0].completion?.headline,'');
        assert.equal(status[0].completion?.failure,'');
        assert.deepEqual(status[0].completion?.tools,['read_file']);
      }
    }
  }
});

test('Stop projection leaves explicit reasons and unrelated diagnostics intact', () => {
  const row={id:'r',request:'prompt',reply:'partial',model:'test',status:'',reasoning:'',active:false};
  for(const resultStatus of ['stopped','interrupted','failed'] as const){
    const notice=resultStatus==='stopped'?'custom reason '+warning:stored;
    assert.equal(foundationChatMessages([{...row,resultStatus,notice}]).find(m=>m.kind==='notice')?.detail,notice);
  }
});
