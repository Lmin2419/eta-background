import test from 'node:test';
import assert from 'node:assert/strict';
import { AppearanceSettingsRepository, defaultAppearance, normalizeAppearance } from '../../../entry/src/main/ets/core/eta/appearanceSettings';
import { GLOWS, INITIAL_ACCENT, accentChange, accentChoices, accentInk, accentSample, chosenAccent,
  glowColors, hexColor, hslColor, hslOf, parseHex, seedGlow } from '../../../entry/src/main/ets/core/eta/appearanceColors';

test('appearance choices preserve Android order, system availability and exclusive selection',()=>{
  const choices=['caramel','wallpaper','blue','purple','pink','red','orange','yellow','green','teal','custom'];
  assert.deepEqual(accentChoices(true),choices);
  assert.deepEqual(accentChoices(false),choices.filter(key=>key!=='wallpaper'));
  for(const key of choices){
    const setting=normalizeAppearance({monetEnabled:true,...accentChange(key,0xff42a5d2)});
    assert.equal(chosenAccent(setting),key);
    assert.equal(setting.monetEnabled,key==='wallpaper');
  }
  assert.equal(accentSample('wallpaper',defaultAppearance(),0xff007fac),'#007FAC');
  assert.equal(accentSample('purple',defaultAppearance(),null),'#6750A4');
  assert.equal(accentSample('caramel',defaultAppearance(),null,true),'#E38D6F');
  assert.equal(accentSample('caramel',normalizeAppearance({themePreset:'tide'}),null),'#336BA6');
});

test('custom colors round-trip through all three HSL controls and reject malformed input',()=>{
  for(const input of ['#000000','ffffff','2485FF','#008808','#FF0000','808080','80ff01',' #fe12aa ']){
    const color=parseHex(input)!;
    const [h,s,l]=hslOf(color);
    assert.equal(hslColor(h,s,l),color);
    assert.equal(hexColor(color),'#'+input.trim().replace('#','').toUpperCase());
  }
  for(const bad of ['#abc','#12345678','','00f0gg','##333333','ff 000','+43211'])assert.equal(parseHex(bad),null);
  assert.equal(hslColor(360,1,.5),0xffff0000);
  assert.equal(hslColor(-120,1,.5),0xff0000ff);
  assert.notEqual(accentInk('#FFFFFF',false),'#FFFFFF');
  assert.notEqual(accentInk('#000000',true),'#000000');
});

test('follow theme responds to wallpaper changes, fixed palettes and achromatic seeds stay independent',()=>{
  const classic=defaultAppearance();
  const dynamic=normalizeAppearance(accentChange('wallpaper'));
  assert.deepEqual(GLOWS,['follow','coral','aurora','ocean','forest']);
  assert.deepEqual(glowColors(dynamic,null),glowColors(classic,null,'coral'));
  assert.notDeepEqual(glowColors(dynamic,0xffff0000),glowColors(dynamic,0xff0000ff));
  for(const key of GLOWS.slice(1)){
    assert.deepEqual(glowColors(dynamic,0xffabcdef,key),glowColors(classic,null,key));
    assert.equal(glowColors(classic,null,key).length,4);
  }
  for(const swatch of seedGlow(0xff808080)){
    assert.equal(swatch.slice(1,3),swatch.slice(3,5));
    assert.equal(swatch.slice(3,5),swatch.slice(5));
  }
});

test('appearance upgrades old data, preserves last custom color across relaunch and rolls back failed writes',async()=>{
  let raw='{"accentColor":"purple"}', fail=false, applied=defaultAppearance();
  const repo=()=>new AppearanceSettingsRepository({read:async()=>raw,write:async v=>{
    if(fail)throw new Error('storage');
    raw=v;
  }},{apply:async v=>{applied=v;}});
  const initial=repo();await initial.load();
  assert.equal(initial.snapshot().customAccentArgb,INITIAL_ACCENT);
  assert.equal(chosenAccent(initial.snapshot()),'purple');
  await initial.update({...accentChange('custom',0xff2485ff),glowPalette:'ocean'});
  await initial.update(accentChange('teal'));
  await initial.update(accentChange('custom'));
  const reopened=repo();await reopened.load();
  const saved=reopened.snapshot();
  assert.equal(saved.customAccentArgb,0xff2485ff);
  assert.equal(saved.glowPalette,'ocean');
  assert.equal(chosenAccent(saved),'custom');
  fail=true;
  await assert.rejects(reopened.update(accentChange('wallpaper')),/storage/);
  assert.deepEqual(reopened.snapshot(),saved);
  assert.deepEqual(applied,saved);
  assert.equal(normalizeAppearance({customAccentArgb:1}).customAccentArgb,INITIAL_ACCENT);
  assert.equal(normalizeAppearance({glowPalette:'invalid'}).glowPalette,'follow');
});

import { colorBarFraction, colorBarUpdate } from '../../../entry/src/main/ets/core/eta/appearanceColors';

test('the full width of each Android color track maps to HSL, clamping the drawing never changes the value',()=>{
  const source=[217,1,.6];
  for(const i of [0,1,2]){
    for(const fraction of [0,.01,.5, .99,1]){
      const changed=colorBarUpdate(source,i,fraction);
      assert.ok(Math.abs(colorBarFraction(changed,i)-fraction)<1e-8);
      assert.deepEqual(source,[217,1,.6]);
    }
  }
  assert.equal(colorBarFraction([0,1,0],2),0);
  assert.equal(colorBarFraction([0,1,1],2),1);
  assert.deepEqual(colorBarUpdate(source,2,.5),[217,1,.5]);
  assert.deepEqual(colorBarUpdate(source,0,.5),[180,1,.6]);
  assert.deepEqual(colorBarUpdate(source,1,.5),[217,.5,.6]);
});
