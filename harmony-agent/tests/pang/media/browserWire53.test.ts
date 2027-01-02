// Ported from agent/browser/BrowserWireTest.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {browserEvaluation,browserTitle,sameDocumentUrl,invalidBrowserArgument} from '../../../entry/src/main/ets/core/eta/browser/browserWire';
import {BrowserNavigation} from '../../../entry/src/main/ets/core/eta/browser/browserPanelState';
import {BrowserTools} from '../../../entry/src/main/ets/core/browser';
import {RunControl} from '../../../entry/src/main/ets/core/types';

test('BrowserWire handles both coordinates as a pair before touching a page',async()=>{
  const tools=new BrowserTools({ready:()=>assert.fail(),script:()=>assert.fail(),navigate:()=>assert.fail(),invalidate(){}});
  for(const action of ['browser_click','browser_input']){
    for(const pair of [{coordinate_x:4},{coordinate_y:2},{coordinate_x:4,coordinate_y:3.5}]){
      assert.equal((await tools.execute(action,{...pair,text:'ok'},new RunControl())).code,'INVALID_ARGUMENT');
    }
    assert.equal(invalidBrowserArgument(action,{coordinate_x:4,coordinate_y:3,text:'ok'}),undefined);
  }
});
test('BrowserWire accepts plain and quoted receipts, preserves known failures and strips page-controlled messages',async()=>{
  const encode=(value:unknown)=>JSON.stringify(JSON.stringify({ok:true,value}));
  assert.deepEqual(browserEvaluation(encode([1])),{ok:true,data:{items:[1]}});
  assert.deepEqual(browserEvaluation(encode(false)),{ok:true,data:{value:false}});
  assert.deepEqual(browserEvaluation(encode(null)),{ok:true,data:{}});
  for(const bad of ['null','','false','{','{"ok":false,"error":"from page","message":"private"}'])
    assert.deepEqual(browserEvaluation(bad),{ok:false,code:'SCRIPT_FAILED'});
  let raw='{"ok":false,"code":"STALE_ELEMENT","message":"private"}';
  const tools=new BrowserTools({ready:()=>true,script:async()=>raw,navigate:()=>assert.fail(),invalidate(){}});
  const read=()=>tools.execute('browser_read',{},new RunControl());
  assert.deepEqual(await read(),{ok:false,code:'STALE_ELEMENT'});
  raw=encode({url:'https://example.org/',nodes:[],title:'\u0000First   last\u009f\n'});
  assert.equal(((await read()).data?.page as {title:string}).title,'First last');
  assert.equal(browserTitle('x'.repeat(159)+'🐱').length,159);
  assert.equal(browserTitle('x'.repeat(200)).length,160);
});
test('same document anchor callbacks finish and fail the right load without accepting a previous query',()=>{
  const base='https://example.org',a=base+'?q=a',b=base+'?q=b';
  assert.ok(sameDocumentUrl(base+'#a',base+'#b'));assert.equal(sameDocumentUrl(a,b),false);
  const nav=new BrowserNavigation();nav.begin(a+'#old');
  assert.equal(nav.end(b,b),false);assert.equal(nav.fail(b,true),false);
  assert.equal(nav.end(a,a+'#new'),true);assert.equal(nav.loading,false);
  nav.begin(b+'#heading');assert.equal(nav.fail(b,true),true);assert.equal(nav.end(b,b),false);
});
