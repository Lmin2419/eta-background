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
