// MainHubScreensTest.kt and EtaTypography.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {homeTextLength,homeSpacing} from '../../../entry/src/main/ets/core/pang/shell/homeType50';
test('PangHome keeps system type through ordinary settings, then follows the Android heading and editor scale',()=>{
  for(const base of [13,16,26]){
    for(const scale of [0,0.8,1,1.3,NaN])assert.equal(homeTextLength(base,base,scale),base+'fp');
    const sizes=[1.31,1.5,1.9,2,2.2,3].map(s=>parseFloat(homeTextLength(base,base,s)));
    assert.ok(sizes.every((size,i)=>i===0||size>sizes[i-1]));
  }
  assert.equal(homeTextLength(26,26,2),'36vp');
  assert.equal(homeTextLength(16,16,2),'28vp');
  assert.equal(homeTextLength(13,13,2),'25vp');
  assert.equal(homeTextLength(22,16,2),'38.5vp');
});
test('extra spacing applies only to the large-text editor, leaving a positive top inset',()=>{
  for(const s of [1,1.3,NaN])assert.equal(homeSpacing(s),0);
  assert.equal(homeSpacing(2),1);
  assert.equal(homeSpacing(3),1);
  assert.ok(homeSpacing(1.5)>0&&homeSpacing(1.5)<1);
});
