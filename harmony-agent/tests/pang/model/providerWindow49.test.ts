import { test } from 'node:test';
import assert from 'node:assert/strict';
import { providerWindowScale } from '../../../entry/src/main/ets/core/pang/model/providerWindow';
test('provider compact window follows AgentAppTheme, with no double scaling inside a 320dp host',()=>{
  for(const width of [0,-1,NaN,320,411,780])assert.equal(providerWindowScale(width),1);
  for(const width of [224,250,300,319]){
    assert.equal(width/providerWindowScale(width),320);
    assert.equal(providerWindowScale(width/providerWindowScale(width)),1);
  }
  assert.equal(providerWindowScale(190),0.7);
});
