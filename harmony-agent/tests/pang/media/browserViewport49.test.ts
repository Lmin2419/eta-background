import test from 'node:test';
import assert from 'node:assert/strict';
import { browserAgentForMode,desktopViewport } from '../../../entry/src/main/ets/core/eta/browser/browserViewport';

test('the ArkWeb desktop mode retains the engine and OS, switching back restores the exact mobile user agent',()=>{
  const original='Mozilla/5.0 (Phone; HarmonyOS) AppleWebKit/537.36 Chrome/133 Mobile ArkWeb/5.0';
  assert.equal(browserAgentForMode(original,true),'Mozilla/5.0 (Phone; HarmonyOS) AppleWebKit/537.36 Chrome/133 ArkWeb/5.0');
  assert.equal(browserAgentForMode(original,false),original);
  assert.throws(()=>browserAgentForMode('',true));
  assert.throws(()=>browserAgentForMode('bad\nheader',true));
});
test('the desktop viewport fits narrow and wide browser stages without clipping tap coordinates',()=>{
  assert.deepEqual(desktopViewport(640,400),{width:1280,height:800,scale:0.5});
  assert.deepEqual(desktopViewport(320,400),{width:1280,height:1600,scale:0.25});
  for(const [w,h] of [[400,223],[300,520],[411,800],[200,440],[820,580],[900,123]]){
    const frame=desktopViewport(w,h);
    assert.equal(frame.width,1280);
    assert.equal(frame.height%2,0);
    assert.ok(frame.height>=800&&frame.height<=1600);
    assert.ok(frame.width*frame.scale<=w+1e-7);
    assert.ok(frame.height*frame.scale<=h+1e-7);
  }
});

import {compactAddressBar,shortBrowserPage} from '../../../entry/src/main/ets/core/eta/browser/browserViewport';
test('the measured 320dp bar and a short 136dp page reserve input and wrap scaled empty text',()=>{
  for(const width of [250,319.5,320,411]){
    assert.equal(compactAddressBar(width,false),width<320);
    assert.equal(compactAddressBar(width+40,true),width<320);
  }
  for(const scale of [1,1.5,2]){
    assert.equal(shortBrowserPage(136*scale,scale),false);
    assert.equal(shortBrowserPage(136*scale-1,scale),true);
  }
});

import {canRefreshPage} from '../../../entry/src/main/ets/core/eta/browser/browserViewport';
test('refresh requires the current page in the bar and overflow menu, loading can still be stopped',()=>{
  for(const page of ['', ' ', 'about:blank']){
    for(const loading of [true,false]){
      assert.equal(canRefreshPage(page,false,loading,false),false);
    }
  }
  const page='https://example.com/report';
  assert.equal(canRefreshPage(page,false,false,false),true);
  assert.equal(canRefreshPage(page,false,false,true),false);
  assert.equal(canRefreshPage(page,false,true,true),true);
  assert.equal(canRefreshPage(page,true,true,true),false);
  assert.equal(canRefreshPage(page,true,false,false),false);
});
