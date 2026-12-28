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
