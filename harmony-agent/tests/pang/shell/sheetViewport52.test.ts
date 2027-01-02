// SubagentActivitySheet.kt, SubagentSettingsScreen.kt and SettingsHome.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { sheetBodyLimit, usesMeasuredSheet } from '../../../entry/src/main/ets/core/pang/shell/sheetViewport';

test('wide title and assistant pickers scroll inside the centered sheet',()=>{
  // API 26 chat49-title-picker: window 632x968, sheet y199..769, heading 52.
  assert.ok(usesMeasuredSheet(632));
  const height=769-199;
  const available=sheetBodyLimit(968,height,0.68);
  assert.ok(available!==undefined);
  assert.ok(968*0.68+52>height);
  assert.equal(available,570*0.68);
  assert.ok(available+52<=height);
  assert.equal(sheetBodyLimit(968,448,0.68),448*0.68);
});

test('long child tool output and the default model list fit on a tall foldable',()=>{
  assert.ok(usesMeasuredSheet(600));
  assert.equal(sheetBodyLimit(1144,570,0.76),570*0.76);
  assert.equal(sheetBodyLimit(1100,570,0.60),342);
  assert.equal(sheetBodyLimit(0,570,0.76),570*0.76);
  assert.equal(sheetBodyLimit(420,570,0.76),420*0.76);
});

test('compact portrait sheets keep their full window budget as results change',()=>{
  for(const width of [256,320,411,599.9]){
    assert.equal(usesMeasuredSheet(width),false);
    for(const fraction of [0.60,0.68,0.76]){
      const panelHeight=usesMeasuredSheet(width)?240:0;
      assert.equal(sheetBodyLimit(936,panelHeight,fraction),936*fraction);
      assert.equal(sheetBodyLimit(936,Number.NaN,fraction),936*fraction);
    }
  }
  assert.equal(sheetBodyLimit(0,0,0.68),undefined);
});
