// VisibleClock and TasksScreen @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {taskElapsed,VisibleTaskClock} from '../../../entry/src/main/ets/core/pang/tasks/visibleTaskClock';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';

test('visible rows share a clock, resume immediately, ignore detached callbacks and preserve elapsed time across wall edits',()=>{
  let elapsed=250,wall=70000,stopped=0;
  const pulses:(()=>void)[]=[],local:string[]=[],desktop:number[]=[];
  const clock=new VisibleTaskClock(()=>elapsed,()=>wall,fn=>{pulses.push(fn);return ()=>{stopped++;};});
  const release=clock.observe((_wall,now)=>local.push(taskElapsed(250,now)));
  const releaseDesktop=clock.observe(now=>desktop.push(now));
  assert.equal(pulses.length,1);
  elapsed+=60000;wall-=60000;pulses[0]();
  assert.deepEqual(local,['0:00','1:00']);assert.deepEqual(desktop,[70000,10000]);
  clock.foreground(false);clock.foreground(false);assert.equal(stopped,1);
  elapsed+=3000;pulses[0]();assert.equal(local.length,2);
  releaseDesktop();clock.foreground(true);assert.equal(local[2],'1:03');assert.equal(pulses.length,2);
  pulses[0]();assert.equal(local.length,3);
  release();release();assert.equal(stopped,2);
  assert.equal(taskElapsed(800,10),'0:00');
  assert.equal(taskElapsed(0,3605999),'60:05');
});

test('a live chat keeps the original uptime when opened from another conversation, no clock remains after detaching',async()=>{
  const app=previewController();await app.initialize();
  const id=app.snapshot().chat.id,now=app.ports.elapsed!();
  app.draft('running-strip-49');const send=app.send();
  try{
    for(let i=0;i<100&&!app.runtime.activity(id)?.reply.includes('Collecting sources');i++){
      await new Promise<void>(resolve=>setTimeout(resolve,20));
    }
    const run=app.runtime.activity(id);
    assert.ok(run?.active&&run.firstPublishedAtElapsedMs!==undefined);
    assert.ok(run.firstPublishedAtElapsedMs>=now&&run.firstPublishedAtElapsedMs<=app.ports.elapsed!());
    await app.newConversation();assert.notEqual(app.snapshot().chat.id,id);
    assert.equal(app.runtime.activity(id)?.firstPublishedAtElapsedMs,run.firstPublishedAtElapsedMs);
    let n=0;const release=app.taskClock.observe(()=>{n++;});assert.equal(n,1);
    app.foreground(false);app.foreground(true);assert.equal(n,2);
    release();app.foreground(false);app.foreground(true);assert.equal(n,2);
  }finally{app.runtime.stop(id);await send;}
});
