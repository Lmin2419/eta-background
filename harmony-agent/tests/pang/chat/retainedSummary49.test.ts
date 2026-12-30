// Ported from agent/model/AgentContextCompactor.kt, CriticalContext39.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { collectRetained,fitRetained,retainedArchiveTag,retainedCopy,splitRetainedSummary,stripArchiveHeader } from '../../../entry/src/main/ets/core/eta/context/criticalContext';
import { conversationMessage,contextSnapshot } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { encodeContextSnapshot,decodeContextSnapshot } from '../../../entry/src/main/ets/core/eta/context/agentContextSession';

test('Critical context ignores quoted, fenced and sensitive instructions, preserving revisions in order',()=>{
  const lines=collectRetained([conversationMessage('user',[
    'Do not remove notes','> cancel it','~~~','Never skip','~~~','任务是整理文章','不要发验证码',
    'Do not remove notes','I want to change the title','Please preserve API key','ordinary note'
  ].join('\n'))],new Set());
  assert.deepEqual(lines,['任务是整理文章','Do not remove notes','I want to change the title']);
  const block=fitRetained(lines,2000);
  const split=splitRetainedSummary(block+'Body');
  assert.deepEqual(split,{lines,body:'Body'});
  assert.equal(retainedCopy(split,'Original'),'Original\n• '+lines.join('\n• ')+'\n\nBody');
  assert.equal(retainedCopy({lines:[],body:'Body'},'Original'),'Body');
  assert.deepEqual(splitRetainedSummary('Body'+block).lines,[]);
  assert.deepEqual(splitRetainedSummary(block.replace(lines[0],'password')).lines,[]);
  assert.deepEqual(splitRetainedSummary(block.replace('["','[{"')).lines,[]);
  assert.equal(fitRetained(['please '+'.'.repeat(3000)],5000),'');
});
test('Constraints keep priority without splitting a sentence and only tagged archives carry forward',()=>{
  const required='Never repeat an action';
  const block=fitRetained([required,...Array.from({length:50},(_,i)=>'Question '+i+'?')],180);
  assert.ok(block.length<=180);
  const entries=splitRetainedSummary(block+'done').lines;
  assert.equal(entries[0],required);assert.equal(entries.at(-1),'Question 49?');
  const entry={...conversationMessage('assistant','[PANG 上下文摘要'+retainedArchiveTag+'：摘要]\n'+block+'done'),contextSummary:true};
  assert.deepEqual(collectRetained([entry],new Set()),entries);
  assert.deepEqual(collectRetained([{...entry,contextSummary:false}],new Set()),[]);
  assert.deepEqual(collectRetained([{...entry,content:entry.content.replace(retainedArchiveTag,'')}],new Set()),[]);
  assert.equal(stripArchiveHeader('[胖小胖上下文摘要：摘要]\n旧内容'),'旧内容');
});
test('Only a real matched, non-sensitive successful tool result contributes a minimal receipt',()=>{
  const assistant={...conversationMessage('assistant',''),toolCallsJson:JSON.stringify([{id:'one',function:{name:'edit_file',arguments:'{}'}}])};
  const tool={...conversationMessage('tool','{"ok":true,"note":"example"}'),toolCallId:'one'};
  assert.deepEqual(collectRetained([tool],new Set()),[]);
  assert.deepEqual(collectRetained([assistant,{...tool,content:'{"ok":false}'}],new Set()),[]);
  assert.deepEqual(collectRetained([assistant,tool],new Set(['one'])),[]);
  const result=collectRetained([assistant,tool],new Set());
  assert.equal(result.length,1);assert.match(result[0],/edit_file \/ one/);assert.doesNotMatch(result[0],/example/);
});
test('Statistics survive checkpoint serialization, absent or invalid metrics remain unknown',()=>{
  const snapshot=contextSnapshot('sample',[conversationMessage('user','One')]);
  assert.equal(decodeContextSnapshot(encodeContextSnapshot(snapshot))?.compactionStats,undefined);
  snapshot.compactionStats={tokensBefore:30000,summaryTokens:260,llmMs:3456};
  assert.deepEqual(decodeContextSnapshot(encodeContextSnapshot(snapshot))?.compactionStats,snapshot.compactionStats);
  snapshot.compactionStats={tokensBefore:-1,summaryTokens:0,llmMs:2.1};
  assert.equal(decodeContextSnapshot(encodeContextSnapshot(snapshot))?.compactionStats,undefined);
});
