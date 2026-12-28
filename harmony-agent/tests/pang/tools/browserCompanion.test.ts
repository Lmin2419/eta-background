// Ported from agent/browser/BrowserMergeContractTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {browserCompanionPaneWidth} from '../../../entry/src/main/ets/core/eta/browser/browserCompanion';

test('companionPaneUsesChatAreaWidthSoTheDockedConversationListDoesNotSqueezeChat',()=>{
  assert.equal(browserCompanionPaneWidth(900-320),0);
  assert.equal(browserCompanionPaneWidth(380),0);
  const area=1280-320;
  const pane=browserCompanionPaneWidth(area);
  assert.equal(pane,area*0.44);
  assert.ok(area-pane>=460);
  assert.equal(browserCompanionPaneWidth(840),380);
  assert.equal(browserCompanionPaneWidth(2000),540);
  for(const width of [839.99,0,-1,NaN,Infinity])assert.equal(browserCompanionPaneWidth(width),0);
  for(let width=840;width<=2600;width++){
    assert.ok(width-browserCompanionPaneWidth(width)>=460);
  }
});
