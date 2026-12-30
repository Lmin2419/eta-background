// Ported from EtaDropdownPreference.kt and EtaTypography.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {imageTypography} from '../../../entry/src/main/ets/core/pang/media/imageTypography';

test('image settings place the full selection below the title only above 130 percent',()=>{
  for(const scale of [0,NaN,1,1.3]){
    assert.deepEqual(imageTypography(scale),{stack:false,title:'17fp',titleLine:'22fp',
      value:'15fp',valueLine:'20fp',input:'17fp',inputLine:'26fp'});
  }
  assert.equal(imageTypography(1.31).stack,true);
  const large=imageTypography(2);
  assert.equal(large.title,'29vp');assert.equal(large.input,'29vp');
  assert.equal(large.titleLine,'43vp');assert.equal(large.value,'27vp');assert.equal(large.valueLine,'36vp');
  assert.ok(parseFloat(large.inputLine)>parseFloat(large.titleLine));
  assert.ok(parseFloat(imageTypography(2.5).input)>parseFloat(large.input));
});
