// Ported from agent/browser/{BrowserActionArguments,BrowserDocumentState,BrowserScriptReceipt,BrowserPayloadLimiter}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {BrowserTools} from '../../entry/src/main/ets/core/browser';
import {RunControl,UnknownToolOutcomeError} from '../../entry/src/main/ets/core/types';
import {BrowserDocumentState} from '../../entry/src/main/ets/core/eta/browser/browserReceipt';
import {limitBrowserPayload} from '../../entry/src/main/ets/core/eta/browser/browserPayload';

function offline(){
  return new BrowserTools({ready:()=>assert.fail('Accessed page'),navigate:async()=>assert.fail(),
    script:async()=>assert.fail(),invalidate(){}});
}
test('invalidCoordinatesFailBeforeClickCanAccessThePage',async()=>{
  for(const value of ['bad',{value:10},0.5,2147483648])for(const key of ['coordinate_x','coordinate_y']){
    const result=await offline().execute('browser_click',{coordinate_x:10,coordinate_y:20,[key]:value},new RunControl());
    assert.equal(result.ok,false);assert.equal(result.code,'INVALID_ARGUMENT');assert.match(result.message!,new RegExp(key));
  }
});
test('missingOrNonTextInputFailsBeforeTypeCanAccessThePage',async()=>{
  for(const args of [{},{text:null},{text:{value:'replacement'}}]){
    const result=await offline().execute('browser_input',{selector:'input',...args},new RunControl());
    assert.equal(result.ok,false);assert.equal(result.code,'INVALID_ARGUMENT');assert.match(result.message!,/text/);
  }
});

test('replacedDocumentRejectsLateDomAndPaintReceipts',()=>{
  const state=new BrowserDocumentState(),old=state.navigationStarted();
  assert.equal(state.markDomReady(old),true);
  const current=state.navigationStarted();
  assert.equal(state.markVisualReady(old),false);assert.equal(state.markDomReady(old),false);
  assert.equal(state.domReady,false);assert.equal(state.visualReady,false);
  assert.equal(state.markDomReady(current),true);assert.equal(state.markVisualReady(current),true);
});
test('paintBeforeDomCannotCertifyObservationAndInputInvalidatesPaintOnly',()=>{
  const state=new BrowserDocumentState(),generation=state.navigationStarted();
  assert.equal(state.markVisualReady(generation),false);state.markDomReady(generation);assert.equal(state.markVisualReady(generation),true);
  state.invalidateVisual();assert.equal(state.domReady,true);assert.equal(state.visualReady,false);assert.equal(state.generation,generation);
});

function receipt(timeout=8000){
  const control=new RunControl(),state=new BrowserDocumentState();
  let calls=0,finish:(result:string)=>void=()=>assert.fail();
  const pending=state.receipt(()=>{calls++;return new Promise<string>(resolve=>{finish=resolve;});},control,timeout);
  return {state,control,pending,finish,calls:()=>calls};
}
test('documentReplacementEndsMissingReceiptWithoutReplayOrWaitingEightSeconds',async()=>{
  const f=receipt();f.state.navigationStarted();await assert.rejects(f.pending,/DOCUMENT_CHANGED/);
  assert.equal(f.calls(),1);
});
test('lateReceiptFromOldDocumentIsNotSuccess',async()=>{
  const f=receipt();f.state.navigationStarted();f.finish('ACCEPTED');
  await assert.rejects(f.pending,/DOCUMENT_CHANGED/);assert.equal(f.calls(),1);
});
test('contextChangeAfterReceiptBeforeConsumptionStillCannotConfirmMutation',async()=>{
  const f=receipt();f.finish('ACCEPTED');f.state.navigationStarted();
  await assert.rejects(f.pending,/DOCUMENT_CHANGED/);
});
test('cancellationPropagatesAndCancelsPendingCallbackBeforeFurtherWork',async()=>{
  const f=receipt();f.control.stop();await assert.rejects(f.pending,/CANCELLED/);
  f.finish('late');await assert.rejects(f.state.receipt(async()=>assert.fail(),f.control),/CANCELLED/);assert.equal(f.calls(),1);
});
test('unavailableReceiptHasBoundedTimeoutAndLateCallbackIsIgnored',async()=>{
  const f=receipt(15);await assert.rejects(f.pending,/TIMEOUT/);f.finish('late');
  assert.equal(await f.state.receipt(async()=>'new result',f.control),'new result');assert.equal(f.calls(),1);
});
test('callbackFailureAndNormalCallbackRemainDistinct',async()=>{
  const state=new BrowserDocumentState(),control=new RunControl(),cause=Error('callback');
  await assert.rejects(state.receipt(async()=>{throw cause;},control),error=>error===cause);
  assert.equal(await state.receipt(async()=>'received',control),'received');
});
test('submitted action is not repeated after a page change while awaiting the receipt',async()=>{
  let calls=0,start=()=>{};
  const submitted=new Promise<void>(resolve=>{start=resolve;});
  const tools=new BrowserTools({ready:()=>true,navigate:async()=>{},invalidate(){},script:async()=>{
    if(++calls===1)return JSON.stringify({url:'https://example.test',nodes:[{id:0}]});
    start();return new Promise<string>(()=>{});
  }});
  const control=new RunControl();
  const observation=await tools.execute('browser_read',{},control);
  const args={observation_id:observation.data!.observation_id,node_id:0};
  const action=tools.execute('browser_click',args,control);
  await submitted;tools.invalidate();
  await assert.rejects(action,UnknownToolOutcomeError);
  await assert.rejects(tools.execute('browser_click',args,control),/过期/);assert.equal(calls,2);
});

test('limits multibyte text by utf8 bytes without splitting surrogate pairs',()=>{
  const source='网页🙂'.repeat(4000);
  const page=limitBrowserPayload({ok:true,action:'get_readable',offset:120,text:source,returned_chars:source.length,truncated:false},2048);
  assert.ok(Buffer.byteLength(JSON.stringify(page))<=2048);
  const text=String(page.text);assert.ok(text.length>0);assert.equal(page.payload_truncated,true);
  assert.equal(page.next_offset,120+text.length);assert.doesNotMatch(text,/[\ud800-\udbff]$/);
});
test('drops trailing element descriptions until payload fits',()=>{
  const elements=Array.from({length:40},(_,i)=>({selector:'#item-'+i,text:'很长的元素说明'.repeat(40)}));
  const page=limitBrowserPayload({ok:true,action:'find_elements',element_count:elements.length,elements},2048);
  assert.ok(Buffer.byteLength(JSON.stringify(page))<=2048);assert.ok((page.elements as unknown[]).length<40);
  assert.equal(page.elements_truncated,true);assert.equal(page.element_count,(page.elements as unknown[]).length);assert.equal(elements.length,40);
});
test('oversizedFeedbackCannotDiscardUncertainFailureIdentity',()=>{
  const input={ok:false,action:'batch',code:'ACTION_TIMEOUT',operationMayHaveRun:true,automatic_replay:false,completed_count:1,
    failed_index:1,remaining_count:2,responses:[{body:'x'.repeat(20000)}],steps:[{feedback:'x'.repeat(20000)}]};
  const result=limitBrowserPayload(input);
  assert.ok(Buffer.byteLength(JSON.stringify(result))<=12288);assert.equal(result.step_feedback_truncated,true);
  for(const key of ['ok','code','operationMayHaveRun','automatic_replay','completed_count','failed_index','remaining_count'] as const)
    assert.equal(result[key],input[key]);
});
test('browser_read pages beyond 18k and returns exactly the original multi-byte text',async()=>{
  const text='网页🙂'.repeat(6600),control=new RunControl();
  const env={window:{},location:{href:'https://example.test/'},document:{querySelectorAll:()=>[],title:'页面',body:{innerText:text}}};
  const tools=new BrowserTools({ready:()=>true,navigate:async()=>{},invalidate(){},script:async code=>vm.runInNewContext(code,env)});
  let body='',offset=0;
  do{
    const result=await tools.execute('browser_read',{offset},control);
    const page=result.data!.page as Record<string,unknown>;
    assert.ok(Buffer.byteLength(JSON.stringify(page))<=12288);
    assert.equal(page.offset,offset);assert.ok(Number(page.next_offset)>offset);
    body+=page.text;offset=Number(page.next_offset);
    if(!page.has_more)break;
  }while(offset<text.length);
  assert.equal(body,text);
});
test('final page does not get stuck at the Android document boundary inside a surrogate pair',async()=>{
  const env={window:{},location:{href:'https://example.test/'},document:{querySelectorAll:()=>[],title:'Title',body:{innerText:'a'.repeat(199999)+'😀'}}};
  const tools=new BrowserTools({ready:()=>true,navigate:async()=>{},invalidate(){},script:async code=>vm.runInNewContext(code,env)});
  const response=await tools.execute('browser_read',{offset:199990},new RunControl());
  const page=response.data?.page as Record<string,unknown>;
  assert.equal(page.text,'a'.repeat(9));assert.equal(page.has_more,false);assert.equal(page.source_truncated,true);
});
