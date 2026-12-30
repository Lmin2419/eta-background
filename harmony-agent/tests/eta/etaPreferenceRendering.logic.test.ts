// Logic-only port from app/src/test/kotlin/io/github/mangi/eta/ui/components/EtaPreferenceRenderingTest.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Robolectric semantics/bounds assertions remain pending in the DevEco gallery, not claimed here.
import test from 'node:test';
import assert from 'node:assert/strict';
import { measurePreferenceRow, settingsMenuWidth } from '../../entry/src/main/ets/core/eta/etaPreferenceRowLayout';
import { EtaPreferenceDefaults as P } from '../../entry/src/main/ets/core/eta/tokens';

test('a 320dp screen reserves both the menu margin and the arrow, including before the first label change',()=>{
  for (const screen of [250,320,398,411,700]) {
    const row=screen-32;
    const menu=settingsMenuWidth(row);
    const inner=row-2*P.SidePadding;
    assert.equal(menu,(inner-12)*.38);
    const value=menu-22-6;
    assert.ok(value>0);
    assert.ok(Math.abs((screen-32-menu)+value+22+3-(screen-35))<.001);
  }
  assert.equal(settingsMenuWidth(0),6);
  assert.ok(Math.abs(settingsMenuWidth(288)-92.72)<.001);
});

test('controlsKeepTheirTitlesWhenTrailingSlotsAreProvided (measurement logic only)', () => {
  for (const trailingWidth of [44, 26, 180]) {
    const row = measurePreferenceRow(320 - P.SidePadding * 2, null, true, trailingWidth);
    assert.ok(row.titleMaxWidth > 0);
    assert.ok(row.actionMaxWidth > 0);
    assert.equal(row.actionGap, 12);
  }
  const tiny = measurePreferenceRow(20, 24, true, 44);
  assert.equal(tiny.actionMaxWidth, 0);
  assert.equal(tiny.titleMaxWidth, 0);
});
test('trailingSlotIsPlacedAfterTitleWithOrWithoutAnIcon (measurement logic only)', () => {
  for (const hasIcon of [false, true]) {
    const row = measurePreferenceRow(320 - 32, hasIcon ? 24 : null, true, 44);
    const titleLeft = P.SidePadding + row.leadingWidth;
    const actionRight = 320 - P.SidePadding;
    assert.equal(titleLeft, hasIcon ? 56 : 16);
    assert.ok(actionRight - 44 > titleLeft + 80);
    assert.equal(actionRight, 304);
  }
});

import { preferenceActionBounds } from '../../entry/src/main/ets/core/eta/etaPreferenceRowLayout';
test('the switch, arrow and menu reserve their gap even before the first area callback',()=>{
  for(const menu of [false,true]){
    for(const leading of [null,0]){
      const first=preferenceActionBounds(null,leading,menu);
      assert.equal(first.gap,12);
      assert.equal(first.maxWidth,menu?'38%':leading===null?'calc(45% - 5.4vp)':'calc(45% - 23.4vp)');
      for(const available of [320-64,411-64,800-64]){
        const measured=preferenceActionBounds(available,leading===null?null:24,menu);
        assert.equal(measured.gap,first.gap);
        if(menu)assert.equal(measured.maxWidth,first.maxWidth);
        else assert.equal(measured.maxWidth,Math.floor((available-12-(leading===null?0:40))*0.45));
      }
    }
  }
  assert.deepEqual(preferenceActionBounds(0,null,false),{gap:0,maxWidth:0});
});
