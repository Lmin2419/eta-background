// Android DesktopTokenTotals and DesktopChatProjector @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {cacheHit,compactDesktopCount,elapsedSeconds,emptyUsage,sessionTokens,usageProjection} from '../../../entry/src/main/ets/core/pang/desktop/desktopInspect';

test('desktop time, token and cache statistics reflect partial updates, including cache writes',()=>{
  const initial=emptyUsage();
  assert.equal(sessionTokens(initial),'—');assert.equal(cacheHit(initial),'—');
  const first=usageProjection(initial,{usage:{uncachedInputTokens:2048,cacheReadTokens:1024,cacheWriteTokens:128,outputTokens:640}});
  assert.equal(sessionTokens(first),'3.8k');assert.equal(cacheHit(first),'32%');
  const second=usageProjection(first,{stats:{llmMs:2800,toolMs:650}});
  assert.equal(sessionTokens(second),'3.8k');assert.equal(cacheHit(second),'32%');
  assert.equal(elapsedSeconds(second.totalMs),'3.4');
  const third=usageProjection(second,{usage:{outputTokens:90}});
  assert.equal(sessionTokens(third),'90');assert.equal(cacheHit(third),'—');
  assert.equal(third.totalMs,3450);
});

test('Android rounds exact halves to even in desktop meter values',()=>{
  for(const [n,expected] of [[999,'999'],[1000,'1k'],[1050,'1k'],[1150,'1.2k'],[1000000,'1M'],[1450000,'1.4M']] as const){
    assert.equal(compactDesktopCount(n),expected);
  }
  assert.equal(cacheHit({...emptyUsage(),uncached:7,cacheRead:1}),'12%');
  assert.equal(cacheHit({...emptyUsage(),uncached:5,cacheRead:3}),'38%');
});
