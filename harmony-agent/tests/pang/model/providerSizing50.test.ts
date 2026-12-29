import assert from 'node:assert/strict';
import test from 'node:test';
import { providerSideInset, providerTextFp, providerCaptionInset } from '../../../entry/src/main/ets/core/pang/model/providerSizing';

test('provider detail preserves phone insets and adds Android side space before and after centering a wide page',()=>{
  for (const phone of [0,300,411,599,Number.NaN]) assert.equal(providerSideInset(phone),0);
  for (const wide of [600,632,780,800]) assert.equal(providerSideInset(wide),8);
  assert.equal(providerSideInset(900),58);
});

test('provider detail, title and list adapt continuously through the 200% example and keep growing',()=>{
  for (const [base,large] of [[13,25],[15,27],[16,27],[17,29]]) {
    assert.equal(providerTextFp(base,large,1),base);
    assert.equal(providerTextFp(base,large,1.3),base);
    assert.equal(providerTextFp(base,large,2)*2,large);
    assert.equal(providerTextFp(base,large,Number.NaN),base);
    let previous=0;
    for(let step=75;step<=260;step++) {
      const scale=step/100;
      const size=providerTextFp(base,large,scale)*scale;
      assert.ok(size>previous && size<=base*scale+1e-8);
      previous=size;
    }
    assert.ok(previous>large);
  }
});

test('stacked provider captions keep the phone row density at normal sizes',()=>{
  assert.equal(providerCaptionInset(1),0);
  assert.equal(providerCaptionInset(1.3),0);
  assert.equal(providerCaptionInset(2),8);
  assert.ok(providerCaptionInset(2.2)>8);
});
