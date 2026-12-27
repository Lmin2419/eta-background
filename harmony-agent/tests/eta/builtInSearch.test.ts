// Ported from app/src/test/kotlin/io/github/mangi/eta/agent/web/{BuiltInWebSearch,PublicWebSearch,SearchRelevance}Test.kt @ bc97071
import test from 'node:test';
import assert from 'node:assert/strict';
import { WebTools } from '../../entry/src/main/ets/core/webTools';
import { RunControl } from '../../entry/src/main/ets/core/types';
import { HttpGetOptions } from '../../entry/src/main/ets/core/model';

const feed=(items:string)=>'<?xml version="1.0"?><rss version="2.0"><channel><title>Search</title>'+items+'</channel></rss>';
const item=(title:string,url='https://example.test/a',snippet='说明')=>'<item><title>'+title+'</title><link>'+url+'</link><description>'+snippet+'</description></item>';
const hit=(title:string,url='https://example.test/a',snippet='说明')=>'<div class="result results_links web-result"><div class="result__body"><h2><a class="result__a" href="'+url+'">'+title+'</a></h2><a class="result__snippet" href="'+url+'">'+snippet+'</a></div></div>';
function fixture(...replies:(string|Error)[]){
  const requests:{url:URL;headers:Record<string,string>;opts?:HttpGetOptions}[]=[];
  const control=new RunControl();
  const tools=new WebTools({cancel(){control.stop();},post:async()=>assert.fail(),get:async(url,headers,opts)=>{
    requests.push({url:new URL(url),headers,opts});
    const reply=replies.shift();
    if(reply instanceof Error)throw reply;
    if(reply===undefined)throw new Error('unexpected request');
    return reply;
  }});
  const search=(query='example',max_results?:number)=>tools.execute('web_search',{query,max_results},control);
  return {search,requests,tools};
}
test('Bing RSS uses one anonymous, bounded request and preserves the source link',async()=>{
  const query='安卓 + 测试 & extra=x';
  const f=fixture(feed(item('A &amp; B','https://example.test/doc?a=1&amp;b=2','<![CDATA[<b>说明</b>]]>')));
  const r=await f.search(query);
  assert.equal(f.requests.length,1);
  const req=f.requests[0];
  assert.equal(req.url.host,'www.bing.com');
  assert.deepEqual([...req.url.searchParams],[['q',query],['format','rss']]);
  assert.deepEqual(Object.keys(req.headers),['Accept']);
  assert.deepEqual(req.opts,{maxBytes:1048576,timeoutMs:10000,rejectAccepted:true});
  assert.equal(r.data?.provider,'bing_rss');
  assert.deepEqual(r.data?.results,[{id:1,title:'A & B',url:'https://example.test/doc?a=1&b=2',snippet:'说明'}]);
  assert.equal(r.data?.source_role,'untrusted_web_content');
});
test('DNS error falls back once to DuckDuckGo, skips ads, decodes redirects only once and deduplicates URLs',async()=>{
  const f=fixture(new Error('ENOTFOUND private detail'),'<div id="links">'+hit('Ad').replace('web-result','result--ad')+
    hit('A <b>&amp;</b> B','//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fone%3Fq%3Da%2520b&amp;rut=ignored','An <b>example</b> &amp; a guide.')+
    hit('Duplicate','https://example.com/one?q=a%20b')+hit('Query named uddg','https://example.test/article?uddg=https%3A%2F%2Fother.test')+
    hit('Invalid','/l/?uddg=javascript%3Aalert%281%29')+'</div>');
  const query='文档 + examples & locale=zh ? # x';
  const r=await f.search(query);
  assert.equal(f.requests.length,2);
  assert.equal(f.requests[1].url.host,'html.duckduckgo.com');
  assert.deepEqual([...f.requests[1].url.searchParams],[['q',query]]);
  assert.deepEqual(r.data?.attempts,[{provider:'bing_rss',code:'WEB_DNS_ERROR'},{provider:'duckduckgo_html',code:'OK'}]);
  assert.equal(r.data?.fallback_from,'bing_rss');
  assert.equal(r.data?.skipped_results,1);
  assert.deepEqual(r.data?.results,[{id:1,title:'A & B',url:'https://example.com/one?q=a%20b',snippet:'An example & a guide.'},
    {id:2,title:'Query named uddg',url:'https://example.test/article?uddg=https%3A%2F%2Fother.test',snippet:'说明'}]);
  assert.doesNotMatch(JSON.stringify(r),/private detail/);
});
test('wrong model suffix falls back once, then accepts punctuation variants and filters mismatches',async()=>{
  const f=fixture(feed(item('Intel i5-14500HX')),hit('Intel i5 14500 H')+hit('Wrong model','https://example.test/b'));
  const r=await f.search('i5-14500H Cinebench');
  assert.equal(r.data?.count,1);
  assert.equal(r.data?.skipped_results,1);
  assert.deepEqual(r.data?.limit_reasons,['entity_mismatch']);
  assert.deepEqual(r.data?.attempts,[{provider:'bing_rss',code:'SEARCH_LOW_RELEVANCE'},{provider:'duckduckgo_html',code:'OK'}]);
  assert.equal((await fixture(feed(item('Intel i5-14500HX')),hit('wrong')).search('i5-14500H')).code,'SEARCH_UNAVAILABLE');
  assert.equal((await fixture(feed(item('Generic'))).search('site:example2026.com android')).ok,true);
});
test('invalid parameters and cancellation do not contact fallback',async()=>{
  const f=fixture();
  for(const query of [' ','x'.repeat(2001),'文'.repeat(2000),'bad\0query','bad\ud800query'])assert.equal((await f.search(query)).code,'INVALID_ARGUMENT');
  for(const limit of [-1,0,1.2,11])assert.equal((await f.search('test',limit)).code,'INVALID_ARGUMENT');
  assert.equal(f.requests.length,0);
  const stopped=fixture(new Error('CANCELLED'));
  await assert.rejects(stopped.search(),/CANCELLED/);
  assert.equal(stopped.requests.length,1);
});
test('malformed RSS, unsafe URLs and challenges never masquerade as empty search results',async()=>{
  for(const xml of ['<!DOCTYPE rss>'+feed(''),feed('').slice(0,-6),feed(item('bad','javascript:alert(1)')),feed(item('bad','https://user:secret@example.test')),'<html>verify</html>',feed('<item>')]){
    const r=await fixture(xml,new Error('HTTP 429 private detail')).search();
    assert.equal(r.code,'SEARCH_UNAVAILABLE');
    assert.deepEqual(r.data?.attempts,[{provider:'bing_rss',code:'SEARCH_PARSE_FAILED'},{provider:'duckduckgo_html',code:'SEARCH_RATE_LIMITED',http_status:429}]);
    assert.equal(r.data?.results,undefined);
    assert.doesNotMatch(JSON.stringify(r),/private detail/);
  }
  for(const html of ['<p>No results</p>','<form action="/anomaly.js?sv=html"></form>','<div class="anomaly-modal__puzzle">Verification</div>','<title>429 Too Many Requests</title>','<div class="no-results"></div>','x'.repeat(512001)])assert.equal((await fixture('',html).search()).code,'SEARCH_UNAVAILABLE');
  assert.equal((await fixture(feed('')).search()).data?.result_state,'no_results');
  assert.equal((await fixture('','<div class="no-results">No results.</div>').search()).data?.result_state,'no_results');
});
test('result length limits preserve Unicode and whole URLs',async()=>{
  const f=fixture(feed(item('x'.repeat(511)+'😺 tail','https://example.test/a','y'.repeat(1199)+'😺 tail')+item('Another','https://example.test/b')));
  const r=await f.search('test',1);
  assert.deepEqual(r.data?.limit_reasons,['text_limit','result_limit']);
  assert.deepEqual(r.data?.results,[{id:1,title:'x'.repeat(511),url:'https://example.test/a',snippet:'y'.repeat(1199)}]);
  const long=await fixture(feed([1,2,3,4].map(n=>item('entry','https://example.test/'+n+'?q='+'x'.repeat(7000))).join(''))).search();
  assert.equal(long.data?.count,3);
  assert.deepEqual(long.data?.limit_reasons,['output_limit']);
});
test('configured search failures never disclose the query to public fallbacks',async()=>{
  const f=fixture(new Error('HTTP 401'));
  f.tools.searchUrl='https://search.example.test';
  await assert.rejects(f.search(),/401/);
  assert.equal(f.requests.length,1);
  assert.equal(f.requests[0].url.host,'search.example.test');
});
