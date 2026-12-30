// MainHubScreensTest.kt and EtaTypography.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {homeTextLength,homeSpacing,sidebarLineHeight} from '../../../entry/src/main/ets/core/pang/shell/homeType50';
test('PangHome keeps system type through ordinary settings, then follows the Android heading and editor scale',()=>{
  for(const base of [13,15,16,17,26,28]){
    for(const scale of [0,0.8,1,1.3,NaN])assert.equal(homeTextLength(base,base,scale),base+'fp');
    const sizes=[1.31,1.5,1.9,2,2.2,3].map(s=>parseFloat(homeTextLength(base,base,s)));
    assert.ok(sizes.every((size,i)=>i===0||size>sizes[i-1]));
  }
  assert.equal(homeTextLength(28,28,2),'37vp');
  assert.equal(homeTextLength(17,17,2),'29vp');
  assert.equal(homeTextLength(15,15,2),'27vp');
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

test('sidebar line height follows the system past 200% without shrinking its minimum hit area',()=>{
  assert.equal(sidebarLineHeight(1),'25vp');
  assert.equal(sidebarLineHeight(1.5),'34vp');
  assert.equal(sidebarLineHeight(2),'43vp');
  assert.equal(sidebarLineHeight(3),'64.5vp');
});

test('a large page title keeps increasing through 130% and 200%',()=>{
  const measured=[1,1.1,1.2,1.3,1.31,1.5,2,2.5].map(scale=>{
    const value=homeTextLength(30,30,scale);
    return parseFloat(value)*(value.endsWith('fp')?scale:1);
  });
  assert.ok(measured.every((v,i)=>!i||v>measured[i-1]));
});

import { scaledTextLength,summaryLineGap } from '../../../entry/src/main/ets/core/pang/shell/homeType50';
test('backup titles wrap on a shorter line at large sizes without moving the single-line summary',()=>{
  for(const scale of [0,1,1.3,1.5,1.8,2,2.25,3]){
    const original=parseFloat(scaledTextLength(22,22,scale,43));
    const backup=parseFloat(scaledTextLength(22,22,scale,38));
    assert.ok(Math.abs(backup+summaryLineGap(38,scale)-original)<1e-6);
    assert.equal(summaryLineGap(43,scale),0);
  }
  assert.equal(summaryLineGap(38,2),5);
  assert.equal(summaryLineGap(38,NaN),0);
});

import { summaryTitleOffset } from '../../../entry/src/main/ets/core/pang/shell/homeType50';
test('shorter backup leading centers the first title baseline without moving the summary or other pages',()=>{
  for(const scale of [1,1.3,NaN,Infinity])assert.equal(summaryTitleOffset(38,scale),0);
  assert.equal(summaryTitleOffset(43,2),0);
  assert.equal(summaryTitleOffset(38,2),2);
  assert.equal(summaryTitleOffset(38,3),2);
  assert.ok(Math.abs(summaryTitleOffset(38,1.65)-1)<.001);
});
