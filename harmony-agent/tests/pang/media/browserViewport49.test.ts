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
