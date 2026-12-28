// Android agent/browser/BrowserEngine20Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {BrowserTools} from '../../../entry/src/main/ets/core/browser';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {browserNavigationAllowed,chatBrowser,isExternalAppScheme} from '../../../entry/src/main/ets/core/pang/tools/chatBrowser';

test('externalAppSchemeDetectionBlocksThirdPartyAppRedirectsOnly',async()=>{
  const unused=()=>assert.fail('No external application or web view should receive this action');
  const port=new BrowserTools({ready:unused,script:unused,navigate:unused,invalidate:unused});
  const tools=chatBrowser(port,()=>true,unused);
  for(const url of ['intent://item#Intent;end','taobao://item.taobao.com/item.htm?id=1',
    'zhihu://question/123','weixin://dl/chat',' WEIXIN://dl/chat ']){
    assert.equal(isExternalAppScheme(url),true);
    assert.equal(browserNavigationAllowed(url),false);
    assert.deepEqual(await tools.device.execute('browser_open',{url},new RunControl()),{ok:false,code:'EXTERNAL_SCHEME_BLOCKED'});
  }
  for(const url of ['https://example.com/path','http://localhost:8080','about:blank','data:text/html,hi','']){
    assert.equal(isExternalAppScheme(url),false);
  }
  assert.equal(browserNavigationAllowed('https://example.com/path'),true);
  assert.equal(browserNavigationAllowed('about:blank'),true);
  // Classifying a scheme as internal is not permission to load it.
  assert.equal(browserNavigationAllowed('http://localhost:8080'),false);
  assert.equal(browserNavigationAllowed('data:text/html,hi'),false);
});
