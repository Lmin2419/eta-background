// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {moveDocumentImage,originalDocumentView} from '../../../entry/src/main/ets/core/pang/media/documentImage';

test('pinching a rendered document preserves its focal point and follows both fingers',()=>{
  const start={x:80,y:120},end={x:100,y:116};
  const moved=moveDocumentImage(320,640,originalDocumentView(),2,start,end);
  assert.deepEqual(moved,{scale:2,x:100,y:196});
  const restored=moveDocumentImage(320,640,moved,.5,end,start);
  assert.deepEqual(restored,originalDocumentView());
});
test('a PDF uses the sixfold document limit and can be dragged to either edge without crossing it',()=>{
  const center={x:160,y:320};
  const full=moveDocumentImage(320,640,originalDocumentView(),10,center,center);
  assert.deepEqual(full,{scale:6,x:0,y:0});
  const edge=moveDocumentImage(320,640,full,1,center,{x:9000,y:-9000});
  assert.deepEqual(edge,{scale:6,x:800,y:-1600});
  assert.deepEqual(moveDocumentImage(320,640,edge,1,center,{x:-9000,y:9000}),{scale:6,x:-800,y:1600});
  assert.deepEqual(moveDocumentImage(320,640,edge,.01,center,center),originalDocumentView());
});
test('folding the phone clamps the old pan and first-layout or malformed gesture inputs stay readable',()=>{
  const edge={scale:2,x:400,y:800},zero={x:0,y:0};
  assert.deepEqual(moveDocumentImage(320,640,edge,1,zero,zero),{scale:2,x:160,y:320});
  for(const bad of [0,NaN,Infinity,-1]){
    assert.deepEqual(moveDocumentImage(bad,640,edge,1,zero,zero),originalDocumentView());
    assert.deepEqual(moveDocumentImage(320,640,edge,bad,zero,zero),originalDocumentView());
  }
});
