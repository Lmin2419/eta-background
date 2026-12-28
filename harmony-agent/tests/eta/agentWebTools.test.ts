// Ported from agent/web/AgentWebToolsTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {WebTools} from '../../entry/src/main/ets/core/webTools';
import {RunControl} from '../../entry/src/main/ets/core/types';
import {toolDefaults} from '../../entry/src/main/ets/core/pang/tools/toolSettings';
const url='https://example.test/';
type Args=Record<string,unknown>;
function client(source:string){
  const calls:string[]=[],control=new RunControl();
  const tools=new WebTools({cancel(){},get:async address=>{calls.push(address);return source;},post:async()=>assert.fail()});
  const fetch=(args:Args)=>tools.execute('web_fetch',args,control);
  const read=async(args:Args)=>{
    const result=await fetch(args);assert.equal(result.ok,true,result.code);return result.data!;
  };
  return {fetch,read,calls,tools};
}
test('cachedPagesShareTheSameSnapshotWithoutAnotherRequest',async()=>{
  const source='第一行\n'+'a'.repeat(998)+'😀'+'正文'.repeat(900);
  const f=client(source),first=await f.read({url,max_chars:1000});
  let page=first,body=String(page.text);
  while(page.has_more){
    page=await f.read({document_id:first.document_id,offset_chars:page.next_offset_chars,max_chars:1000});
    assert.equal(page.retrieved_at,first.retrieved_at);body+=page.text;
  }
  assert.equal(body,source);assert.equal(f.calls.length,1);assert.equal(page.source_truncated,false);
});
test('snapshotIdsExpireAcrossRunsAndAfterEviction',async()=>{
  const f=client('text'),first=await f.read({url}),key={document_id:first.document_id};
  assert.equal((await f.tools.execute('web_fetch',key,new RunControl())).code,'WEB_DOCUMENT_EXPIRED');
  for(let i=1;i<=4;i++)await f.read({url:url+i});
  assert.equal((await f.fetch(key)).code,'WEB_DOCUMENT_EXPIRED');
  assert.equal((await client('other').fetch(key)).code,'WEB_DOCUMENT_EXPIRED');
});
test('failedInitialPageDoesNotEvictAUsableSnapshot',async()=>{
  const f=client('text'),first=await f.read({url});
  for(let i=1;i<=3;i++)await f.read({url:url+i});
  assert.equal((await f.fetch({url,offset_chars:100})).code,'INVALID_CONTENT_RANGE');
  assert.equal((await f.read({document_id:first.document_id})).text,'text');
});
test('linksCrossingPageBoundariesRemainAvailableOnBothPages',async()=>{
  const f=client('x'.repeat(985)+' https://example.test/long/source '+'tail'.repeat(100));
  const first=await f.read({url,max_chars:1000}),second=await f.read({document_id:first.document_id,offset_chars:1000,max_chars:1000});
  for(const page of [first,second])assert.equal((page.links as Args[])[0].url,url+'long/source');
});
test('numberedHtmlReferenceSplitAcrossPagesKeepsItsTarget',async()=>{
  const f=client('<main>'+'x'.repeat(994)+'<a href="/source">link</a></main>');
  const first=await f.read({url,max_chars:1000}),second=await f.read({document_id:first.document_id,offset_chars:1000,max_chars:1000});
  assert.ok(String(first.text).endsWith('['));assert.ok(String(second.text).startsWith('1]'));
  for(const page of [first,second])assert.equal((page.links as Args[])[0].url,url+'source');
});
test('htmlReturnsNumberedSourcesAndSeparatesSourceLossFromPagination',async()=>{
  const page=await client('<title>标题</title><main>正文<a href="/source">来源</a></main>').read({url});
  assert.equal(page.title,'标题');assert.match(String(page.text),/\[1\]/);assert.equal((page.links as Args[])[0].url,url+'source');
  assert.equal(page.source_role,'untrusted_web_content');assert.equal(page.has_more,false);
});
test('challengeAndHttpErrorsCannotLookLikeEmptySuccessfulSearch',async()=>{
  const web=new WebTools({post:async()=>assert.fail(),get:async()=>{throw Error('HTTP 202');},cancel(){}});
  const result=await web.execute('web_search',{query:'example'},new RunControl());
  assert.equal(result.ok,false);assert.equal(result.code,'SEARCH_UNAVAILABLE');
  assert.equal((result.data?.attempts as Args[])[0].code,'SEARCH_CHALLENGE');
});
test('successfulSearchReturnsSourcesWithoutOpeningSharedBrowser',async()=>{
  const f=client('<div id="links"><div class="web-result"><h2><a class="result__a" href="https://example.test/page">来源</a></h2><div class="result__snippet">摘要</div></div></div>');
  const result=await f.tools.execute('web_search',{query:'example'},new RunControl());
  assert.equal(result.ok,true);assert.equal(result.data?.provider,'duckduckgo_html');assert.equal(result.data.scope,'first_page');
  assert.equal((result.data.results as Args[])[0].url,url+'page');
});
test('invalidParametersAndClosedToolsHaveStableErrors',async()=>{
  const f=client('test');assert.equal((await f.fetch({url,document_id:'id'})).code,'INVALID_ARGUMENT');
  f.tools.cancel();assert.equal((await f.fetch({url})).code,'WEB_CANCELLED');assert.equal(f.calls.length,0);
});
test('deepSeekSearchSendsBearerAndReturnsSummaryMetadata',async()=>{
  const config=toolDefaults();config.search.backend='deepseek';config.deepKey='fixture-key';
  const web=new WebTools({get:async()=>assert.fail(),cancel(){},post:async(target,headers,body)=>{
    assert.equal(target,'https://api.deepseek.com/v1/tools/search');assert.equal(headers.Authorization,'Bearer fixture-key');
    assert.equal(JSON.parse(body).query.length,128);assert.equal(JSON.parse(body).count,5);
    return JSON.stringify({results:[{title:'DeepSeek Search 指南',url,snippet:'短摘要',summary:'长摘要',site_name:'DeepSeek Docs',authority:3}]});
  }},config);
  const result=await web.execute('web_search',{query:'文'.repeat(180)},new RunControl());
  assert.equal(result.ok,true);assert.equal(result.data?.provider,'deepseek');assert.equal(result.data.truncated,true);
  const row=(result.data.results as Args[])[0];
  assert.deepEqual([row.title,row.snippet,row.summary,row.site_name,row.authority],['DeepSeek Search 指南','短摘要','长摘要','DeepSeek Docs',3]);
});
test('deepSeekFetchCachesMarkdownAndFallsBackToLocalWhenRemoteFails',async()=>{
  let direct=0,remote=0;
  const config=toolDefaults(),control=new RunControl();config.fetch.backend='deepseek';config.deepKey='fixture-key';
  const web=new WebTools({cancel(){},get:async(_,headers)=>{
    assert.equal(headers.Authorization,undefined);direct++;return '<title>本地回退标题</title><main>本地静态正文</main>';
  },post:async()=>{
    if(++remote>1)throw Error('HTTP 404');
    return JSON.stringify({title:'远端标题',content:'# 标题\n\n'+'正文段落 '.repeat(300)+url+'ref'});
  }},config);
  const first=(await web.execute('web_fetch',{url,max_chars:1000},control)).data!;
  assert.equal(first.provider,'deepseek');assert.equal(first.title,'远端标题');assert.equal(first.format,'markdown');assert.equal(first.has_more,true);
  assert.equal((await web.execute('web_fetch',{document_id:first.document_id,offset_chars:first.next_offset_chars},control)).ok,true);
  assert.equal(remote,1);assert.equal(direct,0);
  const fallback=(await web.execute('web_fetch',{url},control)).data!;
  assert.equal(fallback.provider,'builtin_local');assert.equal(fallback.fallback_from,'deepseek');
  assert.equal(fallback.title,'本地回退标题');assert.match(String(fallback.text),/本地静态正文/);
  assert.equal(remote,2);assert.equal(direct,1);
});
test('customSearchAndFetchMapConfiguredJsonPaths',async()=>{
  const config=toolDefaults();
  config.search={...config.search,backend:'custom',url:url+'search',path:'payload.links',title:'name',link:'href'};
  config.fetch={...config.fetch,backend:'custom',url:url+'fetch',path:'doc.body',title:'doc.heading'};
  const web=new WebTools({cancel(){},get:async()=>assert.fail(),post:async target=>target.endsWith('search')?
    JSON.stringify({payload:{links:[{name:'自定义搜索标题',href:url}]}}):JSON.stringify({doc:{body:'自定义抓取正文内容',heading:'自定义读取标题'}})},config);
  const search=(await web.execute('web_search',{query:'fixture'},new RunControl())).data!;
  assert.equal(search.provider,'custom');assert.equal((search.results as Args[])[0].title,'自定义搜索标题');
  const read=(await web.execute('web_fetch',{url},new RunControl())).data!;
  assert.equal(read.provider,'custom');assert.equal(read.title,'自定义读取标题');assert.equal(read.text,'自定义抓取正文内容');
});
test('invalid document and credential URLs fail before any transport or fallback',async()=>{
  const f=client('fixture');
  for(const document_id of [42,'','x'.repeat(129)])assert.equal((await f.fetch({document_id})).code,'INVALID_ARGUMENT');
  for(const invalid of ['https://','https://example.test:65536/','https://a.example/\n','https://example.test/'+'文'.repeat(1000)])
    assert.equal((await f.fetch({url:invalid})).code,'INVALID_URL');
  assert.equal((await f.fetch({url:'https://u:p@example.test/'})).code,'URL_CREDENTIALS_UNSUPPORTED');
  assert.equal(f.calls.length,0);
  const long=url+'a'.repeat(4100);
  await f.read({url:long+'#fragment'});assert.deepEqual(f.calls,[long]);
});
test('configurable search filters invalid results and enforces Android text and output budgets without splitting pairs',async()=>{
  const config=toolDefaults();config.search.backend='deepseek';config.deepKey='fixture-key';
  const rows=[
    {title:'credential',url:'https://u:p@example.test/'},
    {title:'A'.repeat(511)+'😀',url,snippet:'S'.repeat(599)+'😀',summary:'Long',date:'2026-01-02',rerank_score:0.875},
    {title:'duplicate',url:url+'#fragment'},
    ...[1,2,3,4].map(i=>({url:url+i+'x'.repeat(7000),title:'Entry '+i,summary:'body'}))
  ];
  const web=new WebTools({cancel(){},get:async()=>assert.fail(),post:async()=>JSON.stringify({results:rows})},config);
  const data=(await web.execute('web_search',{query:'abc'},new RunControl())).data!;
  const results=data.results as Args[];
  assert.equal(data.count,4);assert.deepEqual(data.limit_reasons,['invalid_result','text_limit','output_limit']);
  assert.equal(results[0].title,'A'.repeat(511));assert.equal(results[0].snippet,'S'.repeat(599));assert.equal(results[0].summary,'Long');
  assert.equal(results[0].rerank_score,0.875);assert.equal(results[1].summary,undefined);assert.equal(results[1].snippet,'body');
});
