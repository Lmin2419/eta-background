import assert from 'node:assert/strict';
import test from 'node:test';
import { agentMessage, thinkingMessage, userMessage, noticeMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { turnPlainText, turnSegments } from '../../../entry/src/main/ets/core/pang/chat/turnTextSelection';

test('A4 selection uses only this turn, excludes tools, and can omit thoughts without losing split answers', () => {
  const items = [userMessage('u0','previous'), agentMessage('a0','other'), userMessage('u1','current'),
    thinkingMessage('r1','  plan  '), agentMessage('a1',' part one '),
    noticeMessage('n','Stopped','notice'), {kind:'toolSummary' as const,id:'tool',tools:['ignored']},
    thinkingMessage('r2',' '), thinkingMessage('r3','consider'), agentMessage('a2','part two'),
    userMessage('u3','next'), agentMessage('a3','later')];
  const selected = turnSegments(items,'a1',' part one ');
  assert.equal(turnPlainText(selected,true),'plan\n\npart one\n\nconsider\n\npart two');
  assert.equal(turnPlainText(selected,false),'part one\n\npart two');
  assert.deepEqual(turnSegments(items,'a2','part two'),selected);
});

test('A4 stale or non-answer identifiers cannot expose another message in the selection sheet', () => {
  const items = [userMessage('q','question'), thinkingMessage('t','plan'), agentMessage('a','latest')];
  assert.deepEqual(turnSegments(items,'a','before edit'),[]);
  assert.deepEqual(turnSegments(items,'q','question'),[]);
  assert.deepEqual(turnSegments(items,'t','plan'),[]);
  assert.deepEqual(turnSegments(items,'missing','latest'),[]);
});

test('A4 removing just a question does not join its remaining answer to the preceding turn', () => {
  const items = [userMessage('q','question'), agentMessage('a','first'),
    thinkingMessage('two-thinking','second plan'), {...agentMessage('two-assistant','second'),unpaired:true},
    {...agentMessage('three-assistant','third'),unpaired:true}];
  assert.equal(turnPlainText(turnSegments(items,'a','first'),true),'first');
  assert.equal(turnPlainText(turnSegments(items,'two-assistant','second'),true),'second plan\n\nsecond');
  assert.equal(turnPlainText(turnSegments(items,'three-assistant','third'),true),'third');
});

test('A4 copy all and answer-only preserve every complete paragraph of a long turn', () => {
  const text = '旧版很多段。\n\n'.repeat(1500)+'到此为止';
  const items = [thinkingMessage('t','plan'),agentMessage('a',text)];
  const selected = turnSegments(items,'a',text);
  assert.equal(turnPlainText(selected,true),'plan\n\n'+text);
  assert.equal(turnPlainText(selected,false),text);
});
