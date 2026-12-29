import test from 'node:test';
import assert from 'node:assert/strict';
import { browserDisplayHost,clearBrowserData,userBrowserTarget } from '../../../entry/src/main/ets/core/eta/browser/browserStage';

test('browser address field distinguishes explicit URLs, user searches and unsafe destinations',()=>{
  assert.equal(userBrowserTarget(' www.example.com/story?q=42 '),'https://www.example.com/story?q=42');
  assert.equal(browserDisplayHost('https://www.example.com/story?q=42'),'example.com');
  assert.equal(browserDisplayHost('file:///bad'),'');
  assert.equal(userBrowserTarget(' 冬季 插画 '),'https://www.google.com/search?q='+encodeURIComponent('冬季 插画'));
  for(const text of ['','  ','file:///tmp','http://bad.example','localhost','localhost:9123','https://user:password@site.example','127.0.0.1:9100','custom:page'])assert.throws(()=>userBrowserTarget(text));
});
test('clearing shared browser data closes pages first and reports failures without silently leaving other data behind',async()=>{
  for(const fail of ['','close','cookies','storage','cache','sites']){
    const calls:string[]=[];
    function record(name:string){calls.push(name);if(name===fail)throw Error('denied');}
    const ok=await clearBrowserData({closePages:()=>record('close'),clearCookies:async()=>record('cookies'),clearStorage:()=>record('storage'),
      clearCache:()=>record('cache'),clearSites:()=>record('sites')});
    assert.deepEqual(calls,['close','cookies','storage','cache','sites']);assert.equal(ok,!fail);
  }
});
