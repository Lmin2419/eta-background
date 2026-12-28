// Ported from agent/browser/{BrowserScreenshot,BrowserSessionRegistry}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {BrowserNavigation} from '../../../entry/src/main/ets/core/eta/browser/browserPanelState';
import {BrowserTools} from '../../../entry/src/main/ets/core/browser';
import {RunControl,UnknownToolOutcomeError} from '../../../entry/src/main/ets/core/types';
import {chatBrowser} from '../../../entry/src/main/ets/core/pang/tools/chatBrowser';

const url='https://fixture.test/';

test('uncertainActionTimeoutDoesNotStopOrPretendToFinishPendingNavigation',async()=>{
  const navigation=new BrowserNavigation();
  const destination=url+'result';
  let scripts=0,approvals=0;
  let finish!:(text:string)=>void;
  const receipt=new Promise<string>(done=>{finish=done;});
  const tools=new BrowserTools({
    ready:()=>true,navigate:async()=>assert.fail('unexpected navigation'),invalidate(){},
    script:async()=>{
      if(++scripts===1)return JSON.stringify({url,nodes:[{id:0,tag:'BUTTON'}]});
      navigation.begin(destination);
      return receipt;
    }
  });
  const selected=chatBrowser(tools,()=>true,async()=>{approvals++;return true;});
  const control=new RunControl();
  const observation=await selected.device.execute('browser_read',{},control);
  const args={observation_id:observation.data?.observation_id,node_id:0};
  // Wait for the production deadline. No mocked stop, port failure or retry.
  await assert.rejects(selected.device.execute('browser_click',args,control),UnknownToolOutcomeError);
  assert.equal(navigation.end(url,url),false);
  finish('ACCEPTED');
  assert.equal(navigation.end(destination,destination),true);
  assert.deepEqual([scripts,approvals],[2,1]);
  await assert.rejects(tools.execute('browser_click',args,control),/观察过期/);
  assert.equal(scripts,2);
});

test('a cancelled read waiting for the run to resume cannot reach the page',async()=>{
  const unused=()=>assert.fail('The pending read must never reach a browser port');
  const tools=new BrowserTools({ready:unused,navigate:unused,script:unused,invalidate:unused});
  const control=new RunControl();
  control.pause();
  const read=tools.execute('browser_read',{},control);
  control.stop();
  await assert.rejects(read,/CANCELLED/);
});

test('model screenshot uses an independent copy of the active visible image and drops a cancelled result',async()=>{
  let image='data:image/png;base64,Zmlyc3Q=';
  let deliveries=0;
  const first=image;
  const second=new RunControl();
  const unused=()=>assert.fail('A capture cannot navigate, scroll or run a script');
  const tools=new BrowserTools({ready:()=>true,navigate:unused,script:unused,invalidate:unused,snapshot:async()=>{
    if(++deliveries===2)second.stop();
    return image;
  }});
  const result=await tools.execute('browser_snapshot',{},new RunControl());
  image='data:image/png;base64,c2Vjb25k';
  await assert.rejects(tools.execute('browser_snapshot',{},second),/CANCELLED/);
  assert.equal(result.images?.[0].image_url?.url,first);
  assert.equal(deliveries,2);
});
