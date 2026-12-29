import test from 'node:test';
import assert from 'node:assert/strict';
import { AppearanceSettingsRepository,defaultAppearance,normalizeAppearance } from '../../../entry/src/main/ets/core/eta/appearanceSettings';
import { activeGlow,glowIndex,glowPatch,swipedBack } from '../../../entry/src/main/ets/core/pang/shell/runIndicators';

test('glow follows real work, inherits initial desktop shape, then stores independent choices and swipe preference',async()=>{
  let raw='',fail=false;
  const repo=()=>new AppearanceSettingsRepository({read:async()=>raw,write:async value=>{if(fail)throw Error('quota');raw=value;}},{apply:async()=>{}});
  const first=repo();await first.load();
  assert.equal(activeGlow(first.snapshot(),0,false),2);
  assert.equal(activeGlow(first.snapshot(),1,false),0);
  await first.update(glowPatch(1,false));
  assert.equal(activeGlow(first.snapshot(),0,true),1);
  await first.update(glowPatch(0,true));
  await first.update({swipeDismissEnabled:false,...glowPatch(2,false)});
  const reopened=repo();await reopened.load();
  const settings=reopened.snapshot();
  assert.equal(settings.swipeDismissEnabled,false);
  assert.equal(activeGlow(settings,1,false),2);
  assert.equal(activeGlow(settings,0,true),0);
  assert.equal(glowIndex(settings,false),2);
  assert.equal(settings.runtimeGlowShape,'top_bar');
  fail=true;
  await assert.rejects(reopened.update(glowPatch(2,true)));
  assert.equal(activeGlow(reopened.snapshot(),1,true),0);
  assert.deepEqual(glowPatch(-1,false),{});
  assert.equal(normalizeAppearance(JSON.parse('{"swipeDismissEnabled":"false","runtimeGlowShape":"x"}')).swipeDismissEnabled,defaultAppearance().swipeDismissEnabled);
});
test('dismiss needs a rightward swipe, a live destination and no keyboard or sheet',()=>{
  assert.ok(swipedBack(true,false,400,180,2,0));
  assert.ok(swipedBack(true,false,400,60,1,950));
  for(const args of [[10,0,1300],[-180,0,0],[200,200,2000],[90,2,250],[NaN,15,1200]]){
    assert.equal(swipedBack(true,false,400,args[0],args[1],args[2]),false);
  }
  assert.equal(swipedBack(false,false,400,200,0,1200),false);
  assert.equal(swipedBack(true,true,400,200,0,1200),false);
});
