import { test } from 'node:test';
import assert from 'node:assert/strict';
import {galleryType} from '../../../entry/src/main/ets/core/pang/data/galleryType';

test('Gallery text follows an increasing non-linear scale including beyond 200 percent',()=>{
  for(const size of [12,13,16,17,18,22,26]){
    assert.equal(galleryType(size,1),size);
    assert.equal(galleryType(size,Number.NaN),size);
    let prior=size;
    for(const scale of [1.1,1.3,1.5,2,2.5,3]){
      const rendered=galleryType(size,scale)*scale;
      assert.ok(rendered>prior);prior=rendered;
    }
  }
  // Six 2-character labels, three per line in LibraryScenes39Test narrow.
  assert.ok(3*(galleryType(16,2)*2*2+24)+2*4<=250-26);
});
