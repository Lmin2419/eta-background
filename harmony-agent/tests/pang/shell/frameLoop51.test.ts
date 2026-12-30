// AgentChatBody.kt and StreamingMarkdown.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import * as fallback from '../../../entry/src/main/ets/core/eta/frameFallback';

interface Loop {
  start():void;
  stop():void;
  onFrame(nanos:number):void;
}

const source=readFileSync('entry/src/main/ets/platform/EtaFrameLoop.ets','utf8');
const code=ts.transpileModule(source,{compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;

function setup(postFrameCallback:(loop:Loop)=>void,tick:(seconds:number)=>boolean) {
  const exports={} as {EtaFrameLoop:new (context:object,tick:(seconds:number)=>boolean)=>Loop};
  const timers=new Map<number,{delay:number,callback:()=>void}>();
  let id=0,now=0;
  runInNewContext(code,{exports,require:(name:string)=>name.endsWith('/frameFallback')?fallback:{FrameCallback:class {}},
    Date:{now:()=>now},
    setTimeout:(callback:()=>void,delay:number)=>{timers.set(++id,{delay,callback});return id;},
    clearTimeout:(timer:number)=>timers.delete(timer)});
  const loop=new exports.EtaFrameLoop({postFrameCallback},tick);
  return {loop,timers,fire:()=>{
    assert.equal(timers.size,1);
    const [key,timer]=[...timers][0];
    timers.delete(key);
    now+=timer.delay;
    timer.callback();
  }};
}

test('first callback registration denied or context gone still drives the timer and permits a new start',()=>{
  for(const err of [Object.assign(new Error(),{code:201}),new Error('window released')]){
    let requests=0;
    const frames:number[]=[];
    const {loop,timers,fire}=setup(()=>{if(++requests===1)throw err;},seconds=>{frames.push(seconds);return false;});
    loop.start();
    fire();
    assert.deepEqual(frames,[.1]);
    assert.equal(timers.size,0);
    loop.start();
    assert.equal(requests,2);
    loop.onFrame(1e9);
    assert.deepEqual(frames,[.1,0]);
    assert.equal(timers.size,0);
  }
});

test('silent frame service cannot tick again after the fallback completed the work',()=>{
  const frames:number[]=[];
  const {loop,timers,fire}=setup(()=>{},seconds=>{frames.push(seconds);return frames.length<2;});
  loop.start();
  loop.start();
  fire();
  fire();
  loop.onFrame(3e9);
  assert.deepEqual(frames,[.1,.016]);
  assert.equal(timers.size,0);
});

test('invalid timestamps retain the timer and a resumed frame never accounts for a pause twice',()=>{
  const frames:number[]=[];
  const {loop,timers,fire}=setup(()=>{},seconds=>{frames.push(seconds);return true;});
  loop.start();
  loop.onFrame(Number.NaN);
  assert.equal(frames.length,0);
  loop.onFrame(1e9);
  fire();
  loop.onFrame(4e9);
  loop.onFrame(4.02e9);
  loop.stop();
  loop.onFrame(4.04e9);
  assert.deepEqual(frames,[0,.1,0,.02]);
  assert.equal(timers.size,0);
});

test('leaving the page during a frame stops both timer and re-registration',()=>{
  let requests=0;
  const {loop,timers}=setup(()=>{requests++;},()=>{loop.stop();return true;});
  loop.start();
  loop.onFrame(5e9);
  assert.equal(requests,1);
  assert.equal(timers.size,0);
});
