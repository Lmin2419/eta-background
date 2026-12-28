// Android DesktopTokenTotals and DesktopChatProjector @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {contextUsed,desktopRate,exactDesktopCount,totalTokens,cacheHit,compactDesktopCount,elapsedSeconds,emptyUsage,sessionTokens,usageProjection} from '../../../entry/src/main/ets/core/pang/desktop/desktopInspect';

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

test('desktop details group exact tokens and update rates separately from pressure',()=>{
  const initial=emptyUsage();
  assert.equal(initial.totalsPresent,false);
  assert.equal(initial.pressurePresent,false);
  const totals=usageProjection(initial,{pressure:{pressureTokens:1536,contextWindow:8192},
    usage:{uncachedInputTokens:2100000,cacheReadTokens:1024,cacheWriteTokens:128,outputTokens:640}});
  assert.equal(exactDesktopCount(totalTokens(totals)),'2,101,792');
  assert.equal(totals.totalsPresent,true);
  assert.equal(totals.pressurePresent,true);
  assert.equal(contextUsed(totals),'1.5k / 8.2k（18%）');
  const update=usageProjection(totals,{stats:{llmMs:2800,toolMs:650,ttftMs:301,ttftSteps:2,decodeMs:2000,decodeTokens:81}});
  assert.equal(update.modelMs,2800);assert.equal(update.toolMs,650);assert.equal(update.firstMs,150);
  assert.equal(desktopRate(update.speed),'40.5');
  assert.equal(desktopRate(101.9),'101');
  assert.equal(contextUsed(update),contextUsed(totals));
  const zero=usageProjection(update,{stats:{ttftSteps:0,decodeMs:0}});
  assert.equal(zero.firstMs,-1);
  assert.equal(zero.speed,0);
  assert.equal(contextUsed(usageProjection(initial,{pressure:{pressureTokens:0}})),'0');
});
