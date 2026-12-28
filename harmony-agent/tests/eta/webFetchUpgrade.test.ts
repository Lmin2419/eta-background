// Ported from agent/web/{WebFetchUpgrade,ScraplingProtocol,ScraplingRuntimeCancellation}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {WebTools} from '../../entry/src/main/ets/core/webTools';
import {RunControl} from '../../entry/src/main/ets/core/types';
import {RenderPage,RenderRequest,RenderedPage,panelRenderer,decodeRenderedPage,readRenderLine,safeRenderError} from '../../entry/src/main/ets/core/eta/web/renderedWeb';

const url='https://site.test/page',shell='<html><div id="root"></div><script src="/bundle.js"></script></html>';
const rendered=(text='动态正文'):RenderedPage=>({finalUrl:url,text,title:'Dynamic title',truncated:false,challengeDetected:false});
type Dict=Record<string,unknown>;
function fixture(text=shell,status=200,challengeDetected=false,upgrade:RenderPage=async()=>rendered()){
  let native=0,upgrades=0,now=0;
  const control=new RunControl();
  const tools=new WebTools({post:async()=>assert.fail(),get:async()=>assert.fail(),cancel(){},webGet:async target=>{
    native++;
    return {status,finalUrl:target,contentType:'text/html',charset:'UTF-8',text:target===url?text:'<main>Static page</main>',
      lossy:false,truncated:false,challengeDetected};
  }},undefined,async request=>{upgrades++;return upgrade(request);},()=>now);
  const run=(args:Dict={url},owner=control)=>tools.execute('web_fetch',args,owner);
  return {tools,control,run,advance:(ms:number)=>{now+=ms;},counts:()=>[native,upgrades]};
}
test('staticReadNeverInvokesAnUpgrade',async()=>{
  const f=fixture('<main>正文</main>');
  const result=await f.run();
  assert.equal(result.ok,true);assert.equal(result.data?.read_route,'http');assert.deepEqual(f.counts(),[1,0]);
});
test('shellUpgradesOnceAndRetainsTheRenderedSnapshotForPagination',async()=>{
  const f=fixture(shell,200,false,async request=>{
    assert.equal(request.reason,'WEB_JAVASCRIPT_REQUIRED');assert.equal(request.url,url);
    assert.ok(request.timeoutMillis>=1&&request.timeoutMillis<=35000);
    return rendered('网'.repeat(4000));
  });
  const first=(await f.run({url,max_chars:1000})).data!;
  assert.equal(first.read_route,'browser');assert.equal(first.result_state,'partial');
  const next=await f.run({document_id:first.document_id,offset_chars:first.next_offset_chars});
  assert.equal(next.ok,true);assert.equal(next.data?.timing_ms,undefined);
  assert.equal(next.data?.text,'网'.repeat(3000));assert.deepEqual(f.counts(),[1,1]);
});
test('verification responses stay blocked without a browser retry or document publication',async()=>{
  const f=fixture('private error body',403,true);
  const result=await f.run();assert.equal(result.ok,false);assert.equal(result.code,'WEB_CHALLENGE');
  assert.equal(result.data?.document_id,undefined);assert.doesNotMatch(JSON.stringify(result),/private error body/);
  assert.deepEqual(f.counts(),[1,0]);
  const blocked=fixture(shell,200,false,async()=>({...rendered('verification'),challengeDetected:true}));
  assert.equal((await blocked.run()).code,'WEB_CHALLENGE');assert.deepEqual(blocked.counts(),[1,1]);
});
test('noUpgradeForNotFoundRateLimitOrLogin',async()=>{
  for(const [status,body,code] of [[404,'','WEB_NOT_FOUND'],[429,'','WEB_RATE_LIMITED'],[401,'','WEB_LOGIN_REQUIRED'],
    [200,'<title>Sign in</title><input type="password">','WEB_LOGIN_REQUIRED']] as const){
    const f=fixture(body,status);
    assert.equal((await f.run()).code,code);assert.deepEqual(f.counts(),[1,0]);
  }
});
test('unavailableEnhancementIsNotRetriedOrReportedAsAReadablePage',async()=>{
  const f=fixture(shell,200,false,async()=>{throw Error('WEB_ENHANCEMENT_UNAVAILABLE');});
  assert.equal((await f.run()).code,'WEB_ENHANCEMENT_UNAVAILABLE');assert.deepEqual(f.counts(),[1,1]);
});
test('generic403IsNotAssumedToBeCloudflareOrLogin',async()=>{
  const f=fixture('denied',403);assert.equal((await f.run()).code,'WEB_ACCESS_DENIED');assert.deepEqual(f.counts(),[1,0]);
});
test('renderedTextKeepsTitleWithoutInventingAnHttpStatus',async()=>{
  const f=fixture(),result=await f.run();
  assert.equal(result.ok,true);assert.equal(result.data?.http_status,undefined);assert.equal(result.data?.title,'Dynamic title');
  const blocked=fixture(shell,200,false,async()=>({...rendered(),title:'Just a moment...'}));
  assert.equal((await blocked.run()).code,'WEB_CHALLENGE');
});
test('oneDynamicPageDoesNotPromoteOtherPathsOnTheSameSiteToBrowser',async()=>{
  const f=fixture();assert.equal((await f.run()).ok,true);
  assert.equal((await f.run({url:url+'2'})).data?.read_route,'http');
  assert.deepEqual(f.counts(),[2,1]);
});
test('provenRouteExpiresAndIsNeverSharedAcrossRuns',async()=>{
  const f=fixture();
  assert.equal((await f.run()).ok,true);assert.equal((await f.run()).ok,true);assert.deepEqual(f.counts(),[1,2]);
  f.advance(301000);assert.equal((await f.run()).ok,true);assert.deepEqual(f.counts(),[2,3]);
  assert.equal((await f.run({url},new RunControl())).ok,true);assert.deepEqual(f.counts(),[3,4]);
});
test('lateOrCancelledUpgradeCannotPublishASnapshot',async()=>{
  const late=fixture(shell,200,false,async()=>{late.advance(46000);return rendered();});
  const cancelled=fixture(shell,200,false,async()=>{cancelled.tools.cancel();return rendered();});
  for(const [f,code] of [[late,'WEB_TIMEOUT'],[cancelled,'WEB_CANCELLED']] as const){
    const result=await f.run();assert.equal(result.ok,false);assert.equal(result.code,code);assert.equal(result.data?.document_id,undefined);
  }
});

const frame=(request_id:string)=>JSON.stringify({protocol:1,request_id,ok:true,title:'网页',url,content:'测试正文',truncated:false,challenge_detected:false});
test('rejectsAnotherRequestsResultInsteadOfReplayingOrReusingIt',()=>{
  assert.throws(()=>decodeRenderedPage(frame('old'),'current'),/SCRAPLING_PROTOCOL_ERROR/);
});
test('malformedIncompleteAndOversizedOutputCannotBecomePageContent',()=>{
  assert.throws(()=>decodeRenderedPage('not json','id'),/SCRAPLING_PROTOCOL_ERROR/);
  for(const raw of ['','truncated json',frame('id')+'\n'+frame('id')+'\n','x'.repeat(2*1024*1024+1)+'\n','文'.repeat(700000)+'\n'])
    assert.throws(()=>readRenderLine(raw),/SCRAPLING_PROTOCOL_ERROR/);
});
test('unicodeBodyAndChallengeMetadataRemainSeparate',()=>{
  const parsed=decodeRenderedPage(readRenderLine(frame('id')+'\n'),'id');
  assert.equal(parsed.text,'测试正文');assert.equal(parsed.challengeDetected,false);
});
test('unsafeErrorTextIsNotSurfacedAsAnErrorCode',()=>{
  assert.equal(safeRenderError('token=private'),'SCRAPLING_PROTOCOL_ERROR');assert.equal(safeRenderError('WEB_TIMEOUT'),'WEB_TIMEOUT');
});
function panel(){
  let reads=0,active=true,owner=true,address=url,approved=true;
  const request:RenderRequest={url,reason:'WEB_JAVASCRIPT_REQUIRED',timeoutMillis:1000,active:()=>active};
  const read=panelRenderer({
    available:()=>owner,currentUrl:()=>address,approve:async()=>approved,
    script:async code=>{
      reads++;
      const id=/request_id:"(web-read-\d+)"/.exec(code)![1];
      return JSON.stringify(frame(id)+'\n');
    }
  });
  return {read,request,reads:()=>reads,cancel:()=>{active=false;},revoke:()=>{owner=false;},navigate:()=>{address=url+'#done';},
    change:()=>{address=url+'-other';},deny:()=>{approved=false;}};
}
test('lazilyInitializedAfterOwnerCancellationRejectsEveryReadRouteBeforePreflight',async()=>{
  const f=panel();f.cancel();
  for(const reason of ['WEB_JAVASCRIPT_REQUIRED','WEB_ACCESS_DENIED','WEB_CHALLENGE'])
    await assert.rejects(f.read({...f.request,reason}),/WEB_CANCELLED/);
  assert.equal(f.reads(),0);
});
test('cancellation prevents even availability and URL checks before an ArkWeb read',async()=>{
  const read=panelRenderer({available:()=>assert.fail(),currentUrl:()=>assert.fail(),approve:async()=>assert.fail(),script:async()=>assert.fail()});
  await assert.rejects(read({url,reason:'WEB_JAVASCRIPT_REQUIRED',timeoutMillis:1,active:()=>false}),/WEB_CANCELLED/);
});
test('existingRuntimeObservesOwnerCancellationWithoutDependingOnOwnerCloseHook',async()=>{
  const f=panel();
  assert.equal((await f.read(f.request)).text,'测试正文');
  f.cancel();await assert.rejects(f.read(f.request),/WEB_CANCELLED/);assert.equal(f.reads(),1);
});
test('changing owner or URL while approval is pending, and denial all prevent script execution',async()=>{
  for(const action of ['revoke','change','deny'] as const){
    const f=panel();
    if(action==='deny')f.deny();
    const pending=f.read(f.request);
    if(action!=='deny')f[action]();
    await assert.rejects(pending,/WEB_ENHANCEMENT_UNAVAILABLE|DENIED/);assert.equal(f.reads(),0);
  }
});
test('stopping the run immediately aborts the active request, never a later request',async()=>{
  let stop=()=>{},aborts=0,ready=()=>{};
  const started=new Promise<void>(resolve=>{ready=resolve;});
  const web=new WebTools({cancel(){aborts++;stop();},get:()=>new Promise<string>((_,reject)=>{
    stop=()=>reject(Error('WEB_CANCELLED'));ready();
  }),post:async()=>assert.fail()});
  const control=new RunControl();
  const request=web.execute('web_fetch',{url},control);
  await started;control.stop();await assert.rejects(request,/CANCELLED/);
  control.stop();assert.equal(aborts,1);
  const completed=new RunControl();
  assert.equal((await web.execute('web_fetch',{},completed)).code,'INVALID_ARGUMENT');completed.stop();assert.equal(aborts,1);
});
