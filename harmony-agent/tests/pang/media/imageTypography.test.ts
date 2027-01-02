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

import {readFileSync} from 'node:fs';
import {PangSpacing} from '../../../entry/src/main/ets/core/eta/pangTokens';

test('generation fields reserve a wrapped English hint, keep Chinese geometry and a full clear target',()=>{
  function metrics(locale:string):Record<string,string>{
    const path='entry/src/main/resources/'+locale+'/element/pang_image_layout53_float.json';
    const rows=JSON.parse(readFileSync(path,'utf8')).float as {name:string,value:string}[];
    return Object.fromEntries(rows.map(row=>[row.name.slice('pang_image_'.length),row.value]));
  }
  const zh=metrics('base'),en=metrics('en_US');
  assert.deepEqual(metrics('zh_Hant'),zh);
  assert.deepEqual(Object.keys(en).sort(),Object.keys(zh).sort());
  assert.equal(zh.heading_line,'38fp');
  assert.equal(en.heading_line,'30fp');
  assert.equal(zh.enable_top,'4vp');
  assert.equal(zh.enable_bottom,'2vp');
  assert.equal(zh.group_adjustment,'0vp');
  assert.equal(zh.first_group_adjustment,'0vp');
  function fieldHeight(values:Record<string,string>,lines:number){
    const row=Math.max(PangSpacing.MinTouchTarget,lines*parseFloat(values.caption_line)+2*parseFloat(values.caption_inset));
    return row+2*parseFloat(values.field_inset)+1; // 0.5vp outline on both sides
  }
  assert.equal(fieldHeight(zh,1),57);
  assert.equal(fieldHeight(zh,2),57);
  assert.equal(fieldHeight(en,1),52);
  assert.equal(fieldHeight(en,2),72);
  assert.equal(fieldHeight(en,3),92);
});
