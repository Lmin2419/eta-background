// Adapted from agent/browser/BrowserEngine20Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {browserNavigationAllowed} from '../../entry/src/main/ets/core/pang/tools/chatBrowser';

test('ArkWeb navigation accepts its initial document and public HTTPS, leaving external schemes closed',()=>{
  assert.equal(browserNavigationAllowed('about:blank'),true);
  assert.equal(browserNavigationAllowed('https://example.test/doc?q=1#intro'),true);
  for(const target of ['','not a URL','http://example.test','file:///sample','customapp://open',
    'https://127.0.0.1','https://device.local','https://user@example.test/'])
    assert.equal(browserNavigationAllowed(target),false);
});
