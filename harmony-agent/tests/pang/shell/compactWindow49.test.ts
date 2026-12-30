// Ported from app/src/test/kotlin/io/github/mangi/eta/ui/app/CompactWindowTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { chatInputLines49,compactDensity49,homeTouchHeight } from '../../../entry/src/main/ets/core/pang/shell/compactWindow49';

test('normal phones and not-yet-sized windows keep the configured density',()=>{
  for(const width of [411*3.25,320*3.25,0,NaN])assert.equal(compactDensity49(3.25,width),3.25);
});
test('the folding cover is laid out as 320 dp, preserving unscaled platform settings on unfold',()=>{
  assert.equal(809/compactDensity49(3.25,809),320);
  assert.equal(compactDensity49(2,600),1.875);
  assert.equal(compactDensity49(2,1600),2);
  assert.equal(compactDensity49(2,600),1.875);
  assert.equal(compactDensity49(2*0.9,600),1.8);
});
test('extremely narrow windows stop shrinking at 70 percent',()=>{
  assert.equal(compactDensity49(3.25,487),3.25*0.7);
});
test('input can show eight lines or three to five on a short screen, without restricting the actual draft',()=>{
  assert.equal(chatInputLines49(800,true),8);
  assert.equal(chatInputLines49(560,true),8);
  assert.equal(chatInputLines49(480,false),5);
  assert.equal(chatInputLines49(480,true),3);
});

test('PangHome keeps 44 system dp available on a 250dp cover without enlarging the painted glyph',()=>{
  const platform=3.25;
  const ratio=platform/compactDensity49(platform,250*platform);
  assert.equal(homeTouchHeight(ratio),56.32);
  assert.equal(homeTouchHeight(ratio,44)/ratio,44);
  assert.equal(homeTouchHeight(ratio,62),62);
  assert.equal(homeTouchHeight(1),48);
  assert.equal(homeTouchHeight(1,44),44);
  assert.equal(homeTouchHeight(NaN,44),44);
  assert.equal(homeTouchHeight(1/1.2),48);
  assert.equal(homeTouchHeight(1/0.7)*0.7,44);
});

import { expandedBackMargin } from '../../../entry/src/main/ets/core/pang/shell/compactWindow49';
test('the scaffold chevron stays 32 physical dp from the leading edge on a density-adjusted cover',()=>{
  for(const ratio of [1,320/250,1/.7]){
    const left=8+expandedBackMargin(ratio);
    const center=(left+homeTouchHeight(ratio)/2)/ratio;
    assert.ok(Math.abs(center-32)<.01);
  }
  for(const ratio of [.85,0,NaN,Infinity])assert.equal(expandedBackMargin(ratio),0);
});

import { coverChevronOffset } from '../../../entry/src/main/ets/core/pang/shell/compactWindow49';
test('only the chevron ink moves when the cover target grows, keeping its full touch area',()=>{
  for(const ratio of [0,.85,1,48/44,NaN,Infinity])assert.equal(coverChevronOffset(ratio),0);
  assert.equal(coverChevronOffset(320/250),3);
  assert.equal(coverChevronOffset(1/.7),3);
  assert.ok(coverChevronOffset(1.1)>0&&coverChevronOffset(1.1)<1);
});
