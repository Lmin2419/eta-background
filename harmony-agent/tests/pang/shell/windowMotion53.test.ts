import { test } from 'node:test';
import assert from 'node:assert/strict';
import { WindowMotion, breath } from '../../../entry/src/main/ets/core/eta/windowMotion';

test('one window shares the clock, preserving native ring frames and limiting decorative frames',()=>{
  for(const rate of [24,60,90,120,144]){
    const clock=new WindowMotion();
    const ring:number[]=[],dot:number[]=[];
    const observe=(ms:number|null)=>{ring.push(ms??-1);};
    const decorate=(ms:number|null)=>{dot.push(ms??-1);};
    assert.equal(clock.active,false);
    clock.subscribe(observe,true);
    clock.subscribe(decorate,false);
    for(let i=0;i<rate;i++)clock.advance(1/rate);
    assert.equal(ring.length,rate+1);
    assert.equal(dot.length,Math.min(rate,30)+1);
    assert.equal(dot.at(-1),ring.at(-1));
    assert.ok(Math.abs(ring[rate]-1000)<1e-6);
    clock.remove(observe);
    clock.remove(decorate);
    assert.ok(clock.empty&&!clock.active);
  }
});
test('background time does not accumulate and disabled motion is static',()=>{
  const clock=new WindowMotion(),samples:(number|null)[]=[];
  clock.subscribe(ms=>{samples.push(ms);},true);
  clock.setScale(2);
  clock.advance(.25);
  clock.foregroundChanged(false);
  clock.advance(9);
  assert.equal(clock.active,false);
  clock.foregroundChanged(true);
  clock.advance(.25);
  assert.deepEqual(samples,[0,0,125,250]);
  clock.setScale(0);
  assert.equal(clock.active,false);
  clock.advance(2);
  clock.setScale(1);
  clock.advance(.1);
  assert.deepEqual(samples,[0,0,125,250,null,250,350]);
  assert.deepEqual([null,0,600,1200].map(ms=>breath(ms,600)),[1,0,1,0]);
  assert.equal(breath(450,900,true),.5);
});
