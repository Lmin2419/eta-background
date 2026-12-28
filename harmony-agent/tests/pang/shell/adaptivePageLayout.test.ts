import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { isShortPageWindow } from '../../../entry/src/main/ets/core/eta/adaptivePageLayout';

test('the fixed Android short-window rule compacts only positive heights below 600vp',()=>{
  for(const height of [1,375,570,599.999]) assert.equal(isShortPageWindow(height),true,String(height));
  for(const height of [0,-1,600,632,896,924,NaN,Infinity,-Infinity]) assert.equal(isShortPageWindow(height),false,String(height));
});

test('ordinary scaffold uses its measured viewport and keeps explicit and wide compact behavior',()=>{
  const page=readFileSync(new URL('../../../entry/src/main/ets/ui/eta/components/MiuixScaffoldPage.ets',import.meta.url),'utf8');
  assert.match(page,/wide: this\.widthVp >= P\.WideScreenMinWidth/);
  assert.match(page,/compact: this\.compactTitle \|\| isShortPageWindow\(this\.viewportHeight\)/);
  assert.match(page,/const height = Number\(area\.height\);\s*if \(Number\.isFinite\(width\).*\) this\.widthVp = width;\s*if \(Number\.isFinite\(height\) && height !== this\.viewportHeight\) this\.viewportHeight = height;/);
});

import { titleCollapse,smallTitleOpacity,largeTitleOpacity } from '../../../entry/src/main/ets/core/eta/adaptivePageLayout';

test('the Android top bar cross-fade follows the same offset when dragging back',()=>{
  assert.equal(titleCollapse(0,0,false),0);
  assert.equal(titleCollapse(0,62,true),1);
  assert.equal(titleCollapse(-1,62,false),0);
  assert.equal(titleCollapse(180,62,false),1);
  assert.equal(smallTitleOpacity(.3),0);
  assert.equal(smallTitleOpacity(.5),.5);
  assert.ok(Math.abs(largeTitleOpacity(.5)-.1)<1e-6);
  let prev=0;
  for(let n=0;n<=620;n++){
    const f=titleCollapse(n/10,62,false);
    const small=smallTitleOpacity(f);
    assert.ok(small>=prev&&small-prev<.005);
    assert.ok(small+largeTitleOpacity(f)>.4);
    prev=small;
  }
  assert.equal(prev,1);
});
