// Ported from agent/web/{BuiltInWebSearch,PublicWebSearch,SearchRelevance}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {parseWebSearch} from '../../entry/src/main/ets/core/builtInSearch';
import {toolDefaults} from '../../entry/src/main/ets/core/pang/tools/toolSettings';
import {WebTools} from '../../entry/src/main/ets/core/webTools';
import {RunControl} from '../../entry/src/main/ets/core/types';

const rss='https://www.bing.com/search',html='https://html.duckduckgo.com/html/';
const page=(body:string)=>'<div id="links">'+body+'</div>';
const result=(title:string,url='https://example.test/a',snippet='')=>
  '<div class="web-result"><h2><a class="result__a" href="'+url+'">'+title+'</a></h2><div class="result__snippet">'+snippet+'</div></div>';
const duck=(body:string,count=5,url=html,control=new RunControl(),query='example')=>
  parseWebSearch(page(body),query,'duckduckgo_html',count,control,url);
const feed=(items:string)=>'<rss><channel><title>Search</title>'+items+'</channel></rss>';
const item=(title:string,url='https://example.test/a')=>'<item><title>'+title+'</title><link>'+url+'</link><description>说明</description></item>';
const bing=(data:string,count=5,url=rss)=>parseWebSearch(data,'example','bing_rss',count,new RunControl(),url);
type Dict=Record<string,unknown>;
const hits=(data:Dict)=>data.results as {id:number;title:string;url:string;snippet:string}[];
const attempts=(data:Dict)=>data.attempts as {code:string;http_status?:number}[];
function search(...replies:(string|Error)[]){
  const urls:URL[]=[],timeouts:number[]=[];
  const web=new WebTools({cancel(){},post:async()=>assert.fail(),get:async(url,headers,opts)=>{
    assert.equal(headers.Authorization,undefined);urls.push(new URL(url));timeouts.push(opts?.timeoutMs||0);
    const response=replies.shift();
    if(response instanceof Error)throw response;
    return response||'';
  }});
  const run=(query='example',max_results=5)=>web.execute('web_search',{query,max_results},new RunControl());
  return {urls,run,timeouts};
}

test('irrelevantModelResultsFallBackOnceAndNeverBecomeSuccessfulEvidence',async()=>{
  const f=search(feed(item('Chrome 浏览器扫码')),page(result('Intel i5-14500H')));
  const response=await f.run('i5-14500H Cinebench 跑分');
  assert.equal(response.ok,true);assert.equal(f.urls.length,2);assert.equal(response.data?.provider,'duckduckgo_html');
  assert.equal(attempts(response.data!)[0].code,'SEARCH_LOW_RELEVANCE');assert.doesNotMatch(JSON.stringify(response),/Chrome/);
});
test('allSourcesWithWrongModelReturnFailureRatherThanNoResults',async()=>{
  const response=await search(feed(item('Intel i5-14500HX')),page(result('Intel i5-14500HX'))).run('i5-14500H');
  assert.equal(response.ok,false);assert.equal(response.code,'SEARCH_UNAVAILABLE');
  assert.deepEqual(attempts(response.data!).map(a=>a.code),['SEARCH_LOW_RELEVANCE','SEARCH_LOW_RELEVANCE']);
  assert.equal(response.data?.results,undefined);
});
test('bingReturnsOriginalSourcesWithoutContactingFallback',async()=>{
  const query='安卓 + 测试 & extra=x',f=search(feed(item('指南','https://example.test/doc')));
  const response=await f.run(query);
  assert.equal(response.ok,true);assert.equal(response.data?.provider,'bing_rss');assert.equal(response.data?.fallback_from,undefined);
  assert.deepEqual(f.urls.map(url=>url.host),['www.bing.com']);assert.equal(f.urls[0].searchParams.get('q'),query);
  assert.equal(f.urls[0].searchParams.get('format'),'rss');assert.ok(f.timeouts[0]<=10000&&f.timeouts[0]>0);
  assert.equal(hits(response.data!)[0].url,'https://example.test/doc');
});
test('dnsFailureFallsBackOnceAndReportsSourceWithoutLeakingExceptionText',async()=>{
  const f=search(Error('ENOTFOUND private-query-and-key'),page(result('资料')));
  const response=await f.run();
  assert.equal(response.ok,true);assert.equal(response.data?.provider,'duckduckgo_html');assert.equal(response.data?.fallback_from,'bing_rss');
  assert.equal(attempts(response.data!)[0].code,'WEB_DNS_ERROR');assert.equal(f.urls.length,2);
  assert.doesNotMatch(JSON.stringify(response),/private-query-and-key/);
});
test('malformedOrChallengedSearchNeverBecomesAnEmptySuccess',async()=>{
  const response=await search('<html>Verify you are human</html>',Error('HTTP 429 private-server-body')).run();
  assert.equal(response.ok,false);assert.equal(response.code,'SEARCH_UNAVAILABLE');assert.equal(response.data?.results,undefined);
  const events=attempts(response.data!);assert.equal(events.length,2);assert.equal(events[0].code,'SEARCH_PARSE_FAILED');assert.equal(events[1].http_status,429);
  assert.doesNotMatch(JSON.stringify(response),/private-server-body/);
});
test('cancellationAndInvalidParametersDoNotContactFallback',async()=>{
  const f=search(Error('WEB_CANCELLED'));
  assert.equal((await f.run(' ')).code,'INVALID_ARGUMENT');assert.equal(f.urls.length,0);
  assert.equal((await f.run()).code,'WEB_CANCELLED');assert.equal(f.urls.length,1);
});
test('configuredProviderDoesNotSendQueriesOrKeysToPublicFallbacks',async()=>{
  const config=toolDefaults();config.deepKey='private-key';config.search.backend='deepseek';
  const calls:string[]=[];
  const web=new WebTools({cancel(){},get:async()=>assert.fail(),post:async url=>{calls.push(new URL(url).host);throw Error('HTTP 401 private-key');}},config);
  const response=await web.execute('web_search',{query:'fixture'},new RunControl());
  assert.equal(response.code,'SEARCH_AUTH_FAILED');assert.deepEqual(calls,['api.deepseek.com']);assert.doesNotMatch(JSON.stringify(response),/private-key/);
});
test('parserRejectsEntitiesWrongHostAndInvalidItemsAndBoundsOutput',()=>{
  const valid=feed(item('第一条')+item('重复')+item('第二条','https://example.test/b'));
  const data=bing(valid,1,'https://cn.bing.com/search');
  assert.equal(hits(data).length,1);assert.deepEqual(data.limit_reasons,['result_limit']);
  for(const body of ['<!DOCTYPE rss [<!ENTITY x SYSTEM "file:///secret">]>'+valid,feed(item('bad','javascript:alert(1)')),
    feed(item('bad','https://user:secret@example.test/')),'<html>no results</html>',valid.slice(0,-6)]){
    assert.throws(()=>bing(body),/SEARCH_PARSE_FAILED/);
  }
  assert.throws(()=>bing(valid,5,'https://notbing.com/search'),/SEARCH_PARSE_FAILED/);
});

test('queryIsEncodedAsOneParameterAndResultLimitIsLocal',async()=>{
  const query='文档 + examples & locale=zh ? # x',urls:string[]=[];
  for(const limit of [1,3,10]){
    const f=search(Error('HTTP 403'),page(result('example')));
    await f.run(query,limit);const url=f.urls[1];urls.push(url.toString());
    assert.equal(url.protocol,'https:');assert.equal(url.host,'html.duckduckgo.com');assert.equal(url.pathname,'/html/');
    assert.deepEqual([...url.searchParams.entries()],[['q',query]]);
  }
  assert.equal(new Set(urls).size,1);
});
test('queryAndUrlBudgetsAreValidatedBeforeHttp',async()=>{
  const f=search();
  for(const text of [' ','x'.repeat(2001),'文'.repeat(2000),'bad\u0000query','bad\ud800query'])
    assert.equal((await f.run(text)).code,'INVALID_ARGUMENT');
  for(const count of [0,11])assert.equal((await f.run('example',count)).code,'INVALID_ARGUMENT');
  assert.equal(f.urls.length,0);
});
test('parsesOrganicResultsAndDecodesRedirectOnlyOnce',()=>{
  const data=duck(result('A <b>&amp;</b> B','//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fone%3Fq%3Da%2520b&amp;rut=ignored','An <b>example</b> &amp; a guide.')+
    result('Plain link','http://example.test/plain'));
  assert.equal(data.provider,'duckduckgo_html');assert.equal(data.scope,'first_page');assert.equal(data.truncated,false);
  assert.deepEqual(hits(data),[{id:1,title:'A & B',url:'https://example.com/one?q=a%20b',snippet:'An example & a guide.'},
    {id:2,title:'Plain link',url:'http://example.test/plain',snippet:''}]);
});
test('onlyProviderRedirectsAreUnwrappedAndIdenticalUrlsAreDeduplicated',()=>{
  const url='https://example.test/article',param='?uddg=https%3A%2F%2Fother.test';
  const data=duck(result('First','/l/?uddg='+encodeURIComponent(url))+result('Duplicate',url)+result('Query named uddg',url+param)+
    result('Similar host','https://notduckduckgo.com/l/'+param));
  assert.deepEqual(hits(data).map(row=>row.url),[url,url+param,'https://notduckduckgo.com/l/'+param]);assert.equal(data.truncated,false);
});
test('discardsNonHttpLinksAndMarksPartialParsing',()=>{
  const invalid=['javascript:alert(1)','data:text/plain,example','file:///data/example','mailto:example@example.test',
    '/l/?uddg=javascript%3Aalert%281%29','/l/?rut=missing-target','/y.js?ad_domain=example.test',
    'https://user:password@example.test/','https://example.test/'+'x'.repeat(8192)];
  const data=duck(result('Valid')+invalid.map(url=>result('Invalid',url)).join(''),10);
  assert.deepEqual(hits(data).map(row=>row.title),['Valid']);assert.equal(data.skipped_results,invalid.length);
  assert.equal(data.truncated,true);assert.deepEqual(data.limit_reasons,['invalid_result']);
});
test('advertisementsAndNavigationAreNotSearchResults',()=>{
  const ad='<div class="result result--ad"><h2><a class="result__a" href="https://example.test/ad">Ad</a></h2></div>';
  const data=duck(ad+result('Organic')+'<a href="https://example.test/navigation">Navigation</a>');
  assert.deepEqual(hits(data).map(row=>row.title),['Organic']);
});
test('observedChallengeMarkupProducesExplicitFailure',()=>{
  for(const body of ['<form id="challenge-form" action="//duckduckgo.com/anomaly.js"></form>','<form action="/anomaly.js?sv=html"></form>',
    '<div class="anomaly-modal__puzzle">Verification</div>'])assert.throws(()=>duck(body),/SEARCH_CHALLENGE/);
});
test('rateLimitHeadingsAreNotConfusedWithResultSnippets',()=>{
  assert.throws(()=>duck('<title>429 Too Many Requests</title><h1>Too Many Requests</h1>'),/SEARCH_RATE_LIMITED/);
  assert.equal(hits(duck(result('Rate limit exceeded','https://example.test/rate','No results found or CAPTCHA may indicate throttling.'))).length,1);
});
test('emptyResultsRequireAnExplicitDomNotice',()=>{
  const empty=duck('<div class="result result--no-result"><div class="no-results">No results found for example.</div></div>');
  assert.deepEqual(hits(empty),[]);assert.equal(empty.truncated,false);
  for(const body of ['','<p>No results found</p>','<div class="no-results"></div>',result('Broken','javascript:void(0)')])
    assert.throws(()=>duck(body),/SEARCH_PARSE_FAILED/);
});
test('resultAndTextLimitsAreReportedWithoutSplittingUnicode',()=>{
  const data=duck(result('x'.repeat(511)+'😺 tail','https://example.test/first','y'.repeat(1199)+'😺 tail')+
    result('Second','https://example.test/second')+result('Third','https://example.test/third'),2);
  assert.equal(hits(data).length,2);assert.equal(hits(data)[0].title.length,511);assert.equal(hits(data)[0].snippet.length,1199);
  assert.equal(data.truncated,true);assert.deepEqual(data.limit_reasons,['text_limit','result_limit']);
});
test('combinedOutputBudgetKeepsUrlsWhole',()=>{
  const data=duck([1,2,3,4].map(i=>result('Entry '+i,'https://example.test/'+i+'?q='+'x'.repeat(7000))).join(''),10);
  assert.equal(hits(data).length,3);assert.equal(data.truncated,true);assert.deepEqual(data.limit_reasons,['output_limit']);
  for(const row of hits(data))assert.equal(new URL(row.url).searchParams.get('q')?.length,7000);
});
test('rejectsUnexpectedOriginsOversizedHtmlAndPropagatesCancellation',()=>{
  assert.throws(()=>duck(result('ok'),5,'https://notduckduckgo.com/html/'),/SEARCH_PARSE_FAILED/);
  assert.throws(()=>duck('x'.repeat(512001)),/SEARCH_RESPONSE_TOO_LARGE/);
  const control=new RunControl(),reason=Error('cancelled');let checks=0;
  control.check=()=>{if(++checks===3)throw reason;};
  assert.throws(()=>duck(result('Example'),5,html,control),e=>e===reason);
});
test('modelSuffixesCannotMatchDifferentProducts',()=>{
  const data=duck(result('Intel Core i5-14500HX')+result('Intel Core i5-14500H benchmarks','https://example.test/b'),5,html,new RunControl(),'i5-14500H Cinebench');
  assert.deepEqual(hits(data).map(row=>row.title),['Intel Core i5-14500H benchmarks']);
  assert.equal(data.truncated,true);assert.equal(data.skipped_results,1);
});
test('punctuationVariantsAreAcceptedWithoutSemanticGuessing',()=>{
  const run=(body:string,query:string)=>duck(body,5,html,new RunControl(),query);
  assert.equal(hits(run(result('Xeon E3 1231 v3 benchmark'),'E3-1231v3 PassMark')).length,1);
  for(const query of ['安卓 系统推荐','site:example2026.com android'])assert.equal(hits(run(result('Meaningful answer phrased differently'),query)).length,1);
  assert.deepEqual(hits(run('<div class="no-results">No results</div>','i5-14500H')),[]);
});
