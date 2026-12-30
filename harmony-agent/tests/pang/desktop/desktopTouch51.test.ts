// PangHome.kt homeTouchSize and DesktopGroupTouch38Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { desktopTouchSize } from '../../../entry/src/main/ets/core/pang/desktop/desktopReference';

test('the workspace add and toggle buttons each retain a full touch target on a scaled cover, phone and unfolded display',()=>{
 for(const mode of ['adjusted','cover','phone','unfolded']){
   const scenario=JSON.parse(readFileSync(new URL('./desktop51-workspace-'+mode+'.json',import.meta.url),'utf8'));
   const physical=2;
   const density=scenario.screen.density/160;
   const side=desktopTouchSize(physical/density);
   const px=side*density;
   assert.ok(px>=44*physical,mode);
   assert.ok(scenario.screen.width-2*12*density-px>=44*physical,mode);
   if(mode==='adjusted'){
     assert.equal(px,88);
     assert.equal(scenario.screen.width/density,320);
   }else assert.equal(side,48);
   const taps=scenario.steps.filter((s:{offset?:number[]})=>s.offset);
   assert.equal(taps.length,mode==='adjusted'?4:2);
   // From the center of the right-hand button, tap the last physical pixel
   // of the left control, then the first pixel inside the right control.
   for(let i=0;i<taps.length;i+=2){
     assert.deepEqual(taps[i].offset,[-px/2-1,0]);
     assert.deepEqual(taps[i+1].offset,[-px/2+1,0]);
   }
 }
});

test('density corrections are reversible and never shrink the unscaled 48vp target',()=>{
 for(const ratio of [Number.NaN,Infinity,0,-1,0.8,1])assert.equal(desktopTouchSize(ratio),48);
 for(const scale of [0.7,0.78125,0.85,0.9,1,1.2]){
   assert.ok(desktopTouchSize(1/scale)*scale>=44-Number.EPSILON);
 }
 assert.equal(desktopTouchSize(1),48);
});
