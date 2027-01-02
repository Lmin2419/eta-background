import test from 'node:test';
import assert from 'node:assert/strict';
import { shotPreferences,ScreenQuestion49,ShotPrompt } from '../../../entry/src/main/ets/core/pang/shell/screenQuestion49';

test('ScreenQuestion shows first-use help once; five ignored eligible prompts persist across launches and a toggle resets the count',()=>{
  let disk=shotPreferences(),visible:ShotPrompt='';
  const scheduled:(()=>void)[]=[];
  function start(){return new ScreenQuestion49(disk,next=>{disk=next;},value=>{visible=value;},(f,delay)=>{
    assert.equal(delay,5000);scheduled.push(f);return 0 as unknown as ReturnType<typeof setTimeout>;
  });}
  let session=start();
  session.show(false);assert.equal(scheduled.length,0);
  for(let i=0;i<5;i++){
    session=start();session.show(true);assert.equal(visible,i?'ask':'hint');scheduled[i]();
    assert.equal(visible,'');assert.equal(disk.ignored,i+1);
  }
  assert.equal(disk.enabled,false);session=start();session.show(true);assert.equal(visible,'');
  session.configure(true);assert.equal(disk.ignored,0);session.show(true);assert.equal(visible,'ask');
  session.configure(false);scheduled[5]();assert.equal(disk.ignored,0);assert.equal(session.accept(),false);
});

test('only the current prompt accepts once; hidden or replaced events cannot count as ignored or open a picker',()=>{
  let disk=shotPreferences(true,3);
  const scheduled:(()=>void)[]=[];
  const session=new ScreenQuestion49(disk,next=>{disk=next;},()=>{},f=>{
    scheduled.push(f);return 0 as unknown as ReturnType<typeof setTimeout>;
  });
  session.show(true);session.show(true);scheduled[0]();assert.equal(disk.ignored,3);
  assert.ok(session.accept());assert.equal(session.accept(),false);scheduled[1]();
  assert.equal(disk.ignored,0);session.show(true);session.dismiss();scheduled[2]();assert.equal(disk.ignored,0);
});

test('uncommitted enables never show a prompt and failed dismissals do not increment the next count',async()=>{
  let granted=false;
  const visible:ShotPrompt[]=[],scheduled:(()=>void)[]=[],saved:ReturnType<typeof shotPreferences>[]=[];
  const session=new ScreenQuestion49(shotPreferences(false),async next=>{
    if(!granted)throw Error('save failed');
    saved.push(next);
  },prompt=>visible.push(prompt),f=>{scheduled.push(f);return 0 as unknown as ReturnType<typeof setTimeout>;});
  const enabling=session.configure(true);session.show(true);
  assert.deepEqual(visible,[]);await enabling;session.show(true);assert.deepEqual(visible,[]);
  granted=true;await session.configure(true);
  granted=false;session.show(true);await new Promise<void>(resolve=>setImmediate(resolve));
  assert.deepEqual(visible,['hint']);scheduled[0]();
  await new Promise<void>(resolve=>setImmediate(resolve));
  granted=true;session.show(true);assert.equal(visible.at(-1),'hint');
  scheduled[1]();await new Promise<void>(resolve=>setImmediate(resolve));
  assert.deepEqual(saved.at(-1),shotPreferences(true,1,true));
  session.dismiss();
});
