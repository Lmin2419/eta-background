// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopLinkSettingsSections.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { EtaShellNavigation } from '../../../entry/src/main/ets/core/eta/etaShellNavigation';
import { linkedDesktopPreview } from '../../../entry/src/main/ets/core/pang/desktop/linkedPreview';

test('the indicators link returns to the same computer settings from home or the settings workspace',()=>{
  for(const fromHome of [true,false]){
    const nav=new EtaShellNavigation();
    if(fromHome){
      assert.ok(nav.linePages.open('DesktopSessions'));
      assert.ok(nav.linePages.open('DesktopBridgeSettings'));
    }else{
      nav.push('settings');
      assert.ok(nav.selectWorkspaceSettingsCategory('Computer',['Computer']));
    }
    const pages=nav.linePages.snapshot();
    nav.appearance();
    assert.equal(nav.screen,'appearance');
    assert.equal(nav.linePages.size,0);
    assert.ok(nav.back());
    assert.deepEqual(nav.linePages.snapshot(),pages);
    assert.ok(nav.back());
    if(fromHome)assert.ok(nav.back());
    assert.equal(nav.linePages.size,0);
    assert.equal(nav.screen,fromHome?'chat':'settings');
  }
});

test('leaving appearance for home or restoring the app never resurrects an old computer page',()=>{
  for(const restored of [true,false]){
    const nav=new EtaShellNavigation();
    assert.ok(nav.linePages.open('DesktopBridgeSettings'));
    nav.appearance();
    if(restored)assert.ok(nav.restore(nav.eta.saveStack()));
    else{nav.push('chat');nav.appearance();}
    assert.ok(nav.back());
    assert.equal(nav.linePages.size,0);
    assert.equal(nav.screen,'chat');
  }
});

test('preview of the real card tracks enabling and disabling sync and removes both subscriptions',async()=>{
  const c=linkedDesktopPreview(true);
  await c.initialize();
  const desktop=c.ports.desktop!;
  const enabled:boolean[]=[];
  let count=0;
  const stop=desktop.observeRunIndicators(value=>enabled.push(value));
  const leave=desktop.observePassive(()=>{count++;});
  const start=count;
  assert.equal(enabled.at(-1),true);
  await desktop.linkOption('enabled',false);
  assert.equal(enabled.at(-1),false);
  assert.ok(count>start);
  stop();leave();
  const before=count;
  await desktop.linkOption('enabled',true);
  assert.equal(enabled.at(-1),false);
  assert.equal(count,before);
});
