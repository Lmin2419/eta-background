// Ported from agent/browser/{BrowserEngine20,BrowserMergeContract,BrowserSessionRegistry}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {BrowserNavigation} from '../../../entry/src/main/ets/core/eta/browser/browserPanelState';
import {BrowserTools} from '../../../entry/src/main/ets/core/browser';
import {actions,pageSteps} from '../../../entry/src/main/ets/core/eta/browser/browserBatch';
import {chatBrowser} from '../../../entry/src/main/ets/core/pang/tools/chatBrowser';
import {chatBrowserActions} from '../../../entry/src/main/ets/core/pang/tools/chatBrowserActions';
import {chatToolNames} from '../../../entry/src/main/ets/core/foundation/chatTools';

const unused=()=>assert.fail('A browser operation reached the page before validation');
const click={action:'click',observation_id:'current',node_id:3};
const fill={...click,action:'fill',text:'PANG'};
const scroll={action:'scroll',direction:'up'};
const supported=[{action:'get_readable'},{action:'get_text'},{action:'get_page_info'},{action:'screenshot'},
  click,{...fill,action:'type'},fill,scroll];

function offline(){
  const tools=new BrowserTools({ready:unused,invalidate:unused,navigate:unused,script:unused});
  const single=chatBrowser(tools,()=>true,unused);
  return {single,batch:chatBrowserActions(tools,single,()=>true,unused,unused)};
}

test('catalogActionsMatchEngineActionsAndBatchStaysTopLevelOnly',()=>{
  const {single,batch}=offline();
  assert.deepEqual(chatToolNames([...single.definitions,...batch.definitions]),[
    'browser_snapshot','browser_open','browser_read','browser_click','browser_input','browser_readable','browser_scroll','browser_batch'
  ]);
  const schema=JSON.parse(JSON.stringify(batch.definitions)).find(
    (d:{function:{name:string}})=>d.function.name==='browser_batch').function.parameters;
  const list=schema.properties.actions;
  assert.deepEqual(list.items.properties.action.enum,supported.map(item=>item.action));
  assert.deepEqual(list.items.properties.action.enum,actions);
  assert.deepEqual(list.items.required,['action']);
  assert.equal(list.minItems,1);
  assert.equal(list.maxItems,8);
  assert.deepEqual(pageSteps(supported),supported);
  assert.throws(()=>pageSteps([{action:'batch',actions:[scroll]}]),/INVALID_ARGUMENT/);
});

test('an invalid late step rejects the entire batch before loading the page or approving an earlier action',async()=>{
  const {batch}=offline();
  const invalid=[
    {...click,node_id:0.5},{...click,observation_id:' '},{...fill,text:null},
    {...scroll,direction:'invalid'},{...scroll,amount:-1},{action:'get_readable',offset:'10'},
    ...['coordinate_x','coordinate_y'].flatMap(key=>['bad',{},0.5,2147483648].map(value=>({...click,[key]:value})))
  ];
  for(const step of invalid){
    const result=await batch.device.execute('browser_batch',{actions:[scroll,step]},new RunControl());
    assert.deepEqual(result,{ok:false,code:'INVALID_ARGUMENT'});
  }
});

test('a cancelled read cannot continue into a later operation or cancel the next visible page',async()=>{
  const firstRun=new RunControl(),nextRun=new RunControl();
  const url='https://fixture.test/';
  let firstCalls=0,nextCalls=0;
  let release!:(text:string)=>void;
  const pending=new Promise<string>(done=>{release=done;});
  let start!:()=>void;
  const running=new Promise<void>(done=>{start=done;});
  const ready=()=>true;
  const first=new BrowserTools({ready,invalidate(){},navigate:unused,
    script:async()=>{firstCalls++;start();return pending;}});
  const next=new BrowserTools({ready,invalidate(){},navigate:unused,
    script:async()=>{nextCalls++;return JSON.stringify({text:'next'});}});
  const adapter=(tools:BrowserTools)=>chatBrowserActions(tools,chatBrowser(tools,ready,unused),ready,unused,()=>url);
  const delivery=adapter(first).device.execute('browser_batch',{actions:[{action:'get_text'},scroll]},firstRun);
  await running;
  firstRun.stop();
  first.invalidate();
  const stopped=assert.rejects(delivery,/CANCELLED/);
  const result=await adapter(next).device.execute('browser_readable',{},nextRun);
  release(JSON.stringify({text:'late'}));
  await stopped;
  nextRun.check();
  assert.equal(result.ok,true);
  assert.equal(result.data?.text,'next');
  assert.deepEqual([firstCalls,nextCalls],[1,1]);
});

test('a main-frame failure ends loading without saving the error document while a retry can finish normally',()=>{
  const page=new BrowserNavigation();
  const previous='https://previous.test/',current='https://fixture.test/';
  page.begin(previous);
  page.begin(current);
  assert.equal(page.fail(previous,true),false);
  assert.equal(page.fail(current,false),false);
  assert.equal(page.fail(current,true),true);
  assert.equal(page.end(current,current),false);
  assert.equal(page.end(previous,previous),false);
  assert.equal(page.fail(current,true),false);
  page.begin(current);
  assert.equal(page.end(current,current),true);
  assert.equal(page.fail(current,true),false);
});
