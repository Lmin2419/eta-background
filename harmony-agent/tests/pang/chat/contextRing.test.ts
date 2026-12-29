import test from 'node:test';
import assert from 'node:assert/strict';
import { pangContextRing } from '../../../entry/src/main/ets/core/pang/chat/contextRing';

test('fixed Android ring hides low known usage and displays the inclusive 30 percent threshold',()=>{
  assert.equal(pangContextRing({contextTokens:0,contextWindow:100}),null);
  assert.equal(pangContextRing({contextTokens:2999,contextWindow:10000}),null);
  assert.deepEqual(pangContextRing({contextTokens:3000,contextWindow:10000}),{progress:0.3,percent:30});
  assert.deepEqual(pangContextRing({contextTokens:9499,contextWindow:10000}),{progress:0.9499,percent:94});
  assert.deepEqual(pangContextRing({contextTokens:9500,contextWindow:10000}),{progress:0.95,percent:95});
  assert.deepEqual(pangContextRing({contextTokens:10000,contextWindow:10000}),{progress:1,percent:100});
  const above={contextTokens:12000,contextWindow:10000};
  assert.deepEqual(pangContextRing(above),{progress:1,percent:100});
  assert.deepEqual(above,{contextTokens:12000,contextWindow:10000});
});
test('absent, invalid and nonfinite measured values never display an invented percentage',()=>{
  for(const tokens of [null,NaN,Infinity,-1,3000.5,Number.MAX_SAFE_INTEGER+1]){
    assert.equal(pangContextRing({contextTokens:tokens,contextWindow:10000}),null);
  }
  for(const window of [null,NaN,Infinity,-1,0,10000.5,Number.MAX_SAFE_INTEGER+1]){
    assert.equal(pangContextRing({contextTokens:3000,contextWindow:window}),null);
  }
});
test('compaction shows measured progress even below the idle threshold without inventing missing data',()=>{
  assert.deepEqual(pangContextRing({contextTokens:2000,contextWindow:10000},true),{progress:0.2,percent:20});
  assert.deepEqual(pangContextRing({contextTokens:0,contextWindow:10000},true),{progress:0,percent:0});
  assert.equal(pangContextRing({contextTokens:null,contextWindow:10000},true),null);
  assert.equal(pangContextRing({contextTokens:100,contextWindow:null},true),null);
});
