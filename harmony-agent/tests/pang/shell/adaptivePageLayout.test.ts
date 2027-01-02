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

import { ExpandedHeaderInset } from '../../../entry/src/main/ets/core/eta/adaptivePageLayout';

test('the first layout reserves the actual title including a two-line header before area observers fire',()=>{
  const inset=new ExpandedHeaderInset();
  assert.equal(inset.height(0),0);
  inset.measure(151.5,0);
  assert.equal(inset.height(0),151.5);
  inset.measure(91,60.5);
  assert.equal(inset.height(151.5),151.5);
  inset.measure(56,96);
  assert.equal(inset.height(151.5),151.5);
  inset.measure(56,0);
  assert.equal(inset.height(151.5),56);
  inset.measure(0,0);
  inset.measure(NaN,0);
  assert.equal(inset.height(151.5),56);
  const other=new ExpandedHeaderInset();
  assert.equal(other.height(101),101);
  assert.equal(other.height(0),0);
});

test('a narrow detail pane in a wide Android window still uses a centered title and task tabs stay fixed',()=>{
  const page=readFileSync('entry/src/main/ets/ui/eta/components/MiuixScaffoldPage.ets','utf8');
  const tasks=readFileSync('entry/src/main/ets/ui/pang/tasks/TasksScreen.ets','utf8');
  assert.match(page,/wide: this\.widthVp >= P\.WideScreenMinWidth \|\| this\.windowWidth >= P\.WideScreenMinWidth/);
  assert.match(page,/scrollOffset: this\.fixedTitle\?0:this\.scrollOffset/);
  assert.match(tasks,/fixedTitle:true,\s*fixedHeader:\(\)=>\{this\.taskHeader\(\);\}/);
  assert.match(tasks,/PanGesture\(\{direction:PanDirection.Horizontal\}\)/);
});
