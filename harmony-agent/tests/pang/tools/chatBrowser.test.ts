import test from 'node:test';
import assert from 'node:assert/strict';
import { browserAddress,rememberSite,chatBrowser } from '../../../entry/src/main/ets/core/pang/tools/chatBrowser';
import { BrowserTools } from '../../../entry/src/main/ets/core/browser';
import { RunControl } from '../../../entry/src/main/ets/core/types';

test('browser retains six origins without URL tokens and rejects local addresses and external schemes',()=>{
  let sites:string[]=[];
  for(let i=0;i<8;i++)sites=rememberSite(sites,'https://site'+i+'.example/path?private=value');
  assert.equal(sites.length,6);assert.equal(sites[0],'https://site2.example');
  assert.doesNotMatch(JSON.stringify(sites),/private/);
  for(const url of ['http://bad.example','file:///path','https://127.0.0.1/','https://localhost','https://user@site.example/'])
    assert.throws(()=>browserAddress(url));
});
test('chat browser limits access to the current panel and confirms actions against a live observation',async()=>{
  let calls=0,allow=false,open=false;
  const tools=new BrowserTools({navigate:async()=>{},ready:()=>open,invalidate(){},script:async()=>{
    calls++;return calls===1?JSON.stringify({url:'https://site.example',nodes:[{id:0}]}):'ACCEPTED';
  }});
  assert.deepEqual(chatBrowser(tools,()=>open,async()=>false).definitions,[]);
  open=true;
  const panel=chatBrowser(tools,()=>open,async()=>allow),c=new RunControl();
  assert.equal(panel.definitions.length,5);
  const obs=await panel.device.execute('browser_read',{},c);
  const args={node_id:0,observation_id:obs.data?.observation_id};
  assert.equal((await panel.device.execute('browser_click',args,c)).code,'DENIED');assert.equal(calls,1);
  allow=true;
  assert.equal((await panel.device.execute('browser_click',args,c)).ok,true);assert.equal(calls,2);
  open=false;
  assert.equal((await panel.device.execute('browser_read',{},c)).code,'BROWSER_CLOSED');assert.equal(calls,2);
});
