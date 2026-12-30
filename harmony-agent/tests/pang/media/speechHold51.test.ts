import test from 'node:test';
import assert from 'node:assert/strict';
import {isInHoldCancelZone,speechHoldThresholdMs} from '../../../entry/src/main/ets/core/speech/speechHold';

test('SpeechControls uses a 150 ms hold with 36 vp outside every edge and a reversible cancellation zone',()=>{
  assert.equal(speechHoldThresholdMs,150);
  const outside=(x:number,y:number)=>isInHoldCancelZone(x,y,48,48);
  for(const edge of [-36,84]){
    assert.equal(outside(edge,24),false);
    assert.equal(outside(24,edge),false);
  }
  for(const edge of [-36.01,84.01]){
    assert.equal(outside(edge,24),true);
    assert.equal(outside(24,edge),true);
  }
  assert.deepEqual([24,-1,-37,-28,0,18].map(y=>outside(24,y)),[false,false,true,false,false,false]);
  assert.equal(outside(NaN,0),true);
  assert.equal(outside(0,Infinity),true);
});
