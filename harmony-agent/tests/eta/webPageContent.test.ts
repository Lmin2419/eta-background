// Ported from agent/web/{WebPageContentTest,WebReadQualityTest}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {extractWebPage,webPage} from '../../entry/src/main/ets/core/eta/web/webPageContent';
import {webReadProblem} from '../../entry/src/main/ets/core/eta/web/webReadQuality';
const url='https://example.com/news/story';
const html=(raw:string)=>extractWebPage(raw,'text/html; charset=utf-8',url);
const plain=(raw:string)=>extractWebPage(raw,'text/plain',url);

test('htmlSelectsMainContentAndPreservesArticleHeadingAndAuthor',()=>{
  const doc=html('<html><head><title>报道 &amp; 分析</title><style>.x{color:red}</style></head><body>'+
    '<header>站点导航</header><nav>登录 注册</nav><main><article><header><h1>报道标题</h1><p>作者甲</p></header>'+
    '<p>第一段正文 <a href="../source">原始资料</a>。</p><aside>广告推荐</aside><p hidden>不可见内容</p><p aria-hidden="true">隐藏说明</p>'+
    '<script>window.secret = "不要输出";</script><p>第二段正文。</p></article></main><footer>站点版权导航</footer></body></html>');
  assert.equal(doc.title,'报道 & 分析');
  for(const part of ['报道标题','作者甲','原始资料 [1]','第二段正文。'])assert.ok(doc.content.includes(part));
  assert.doesNotMatch(doc.content,/站点导航|登录 注册|广告推荐|不可见内容|隐藏说明|不要输出|站点版权导航|color:red/);
  assert.deepEqual(doc.links.map(link=>link.url),['https://example.com/source']);
  assert.equal(doc.truncated,false);
});
test('mainKeepsMultipleArticlesAndArticleIsUsedWithoutMain',()=>{
  const doc=html('<main><article>第一篇</article><article>第二篇</article></main>');
  assert.match(doc.content,/第一篇\s+第二篇/);
  assert.equal(html('<div>页面外侧内容</div><article>主体文章</article>').content,'主体文章');
});
test('bodyFallbackRetainsParagraphsEntitiesAndPreformattedCode',()=>{
  const doc=html('<p>甲 &lt; 乙 &amp; 丙</p><p>下一段<br>换行</p><pre>  first\n    second</pre><table><tr><td>列甲</td><td>列乙</td></tr></table>');
  for(const part of ['甲 < 乙 & 丙\n\n下一段\n换行','  first\n    second','列甲 | 列乙'])assert.ok(doc.content.includes(part));
});
test('htmlLinksResolveAgainstBaseAndDeduplicateWithoutExecutableSchemes',()=>{
  const doc=extractWebPage('<head><base href="https://reference.example/docs/"></head><main>'+
    '<a href="../spec?q=1&amp;x=2">资料</a><a href="../spec?q=1&amp;x=2">再次引用</a>'+
    '<a href="javascript:alert(1)">脚本入口</a><a href="data:text/plain,test">内联数据</a>'+
    '<a href="mailto:test@example.com">邮箱</a><a href="/other#part">章节</a></main>','application/xhtml+xml',url);
  assert.deepEqual(doc.links.map(link=>link.url),['https://reference.example/spec?q=1&x=2','https://reference.example/other#part']);
  for(const part of ['资料 [1]','再次引用 [1]','章节 [2]'])assert.ok(doc.content.includes(part));
});
test('textMarkdownAndJsonAreNotReformattedOrParsedAsHtml',()=>{
  for(const [mime,raw] of [['text/plain','a <test>\n\n  b'],['text/markdown','# title\n\n<main>'],['application/json','{ "k": "<p>" }']]){
    const doc=extractWebPage(raw,mime,url);
    assert.equal(doc.content,raw);assert.equal(doc.truncated,false);
  }
  assert.equal(extractWebPage('null','application/json',url).format,'json');
});
test('textLinkExtractionPreservesBalancedParenthesesAndSourceText',()=>{
  const raw='[资料](https://example.com/a_(b))，另见 https://example.com/c.';
  const doc=extractWebPage(raw,'text/markdown',url);
  assert.equal(doc.content,raw);assert.deepEqual(doc.links.map(link=>link.url),['https://example.com/a_(b)','https://example.com/c']);
});
test('pageCursorNeverSplitsSupplementaryCharacters',()=>{
  const doc=plain('ab😀cd\n'),one=webPage(doc,0,3),two=webPage(doc,one.nextOffsetChars,3),three=webPage(doc,two.nextOffsetChars,3);
  assert.equal(one.content,'ab');assert.equal(two.content,'😀c');assert.equal(one.content+two.content+three.content,doc.content);
  assert.equal(three.nextOffsetChars,doc.content.length);assert.equal(three.hasMore,false);
  assert.throws(()=>webPage(doc,3),/INVALID_CONTENT_OFFSET/);assert.throws(()=>webPage(doc,2,1),/CONTENT_PAGE_TOO_SMALL/);
});
test('sourceAndContentLimitsRemainVisibleAfterLastRetainedPage',()=>{
  const doc=extractWebPage('x'.repeat(512001),'text/plain',url,true);
  assert.equal(doc.content.length,200000);assert.deepEqual(doc.truncationReasons,['source_limit','input_limit','content_limit']);
  const last=webPage(doc,199995);assert.equal(last.hasMore,false);assert.equal(last.sourceTruncated,true);
});
test('contentLimitKeepsAnIntactUnicodePrefix',()=>{
  const prefix='a'.repeat(199999);
  for(const doc of [plain(prefix+'😀之后'),html('<article>'+prefix+'😀之后<p>后续</p></article>')]){
    assert.equal(doc.content,prefix);assert.equal(doc.truncated,true);
  }
});
test('linksHaveIndependentCountAndAggregateSizeBudgets',()=>{
  const many=html(Array.from({length:220},(_,i)=>'<a href="/'+i+'">link'+i+'</a> ').join(''));
  assert.equal(many.links.length,200);assert.equal(many.linksTruncated,true);
  const long=html(Array.from({length:100},(_,i)=>'<a href="/'+'x'.repeat(500)+'/'+i+'">链接'+i+'</a> ').join(''));
  assert.equal(long.linksTruncated,true);assert.ok(long.links.reduce((n,link)=>n+link.url.length+link.text.length,0)<=24000);
  assert.match(long.content,/链接99/);
});
test('htmlTitleHasAnIndependentBudgetAndCanUseHeadingFallback',()=>{
  const doc=html('<title>'+'x'.repeat(522)+'</title><main>正文</main>');
  assert.equal(doc.title?.length,512);assert.equal(doc.titleTruncated,true);assert.equal(doc.truncated,false);
  assert.equal(html('<article><h1>正文标题</h1>内容</article>').title,'正文标题');
});
test('malformedHtmlIsToleratedWithoutRunningScriptContent',()=>{
  const doc=html("<main><p>第一段<p>第二段<a href='/source'>来源<script>throw Error('秘密')");
  assert.match(doc.content,/第一段\s+第二段/);assert.doesNotMatch(doc.content,/秘密/);
  assert.deepEqual(doc.links.map(link=>link.url),['https://example.com/source']);
});
test('unsupportedBinaryMimeAndInvalidRangesHaveExplicitErrors',()=>{
  assert.throws(()=>extractWebPage('%PDF-1.7','application/pdf',url),/UNSUPPORTED_CONTENT_TYPE/);
  for(const offset of [-1,5])assert.throws(()=>webPage(plain('text'),offset),/INVALID_CONTENT_RANGE/);
});
test('cancellationFromCallerPropagatesDuringHtmlTraversal',()=>{
  let checks=0;
  assert.throws(()=>extractWebPage('<p>text</p>'.repeat(100),'text/html',url,false,()=>{if(++checks===8)throw Error('cancelled');}),/cancelled/);
  assert.equal(checks,8);
});
test('ordinaryArticlesAndShortAnswersAreNotChallengeOrJavaScriptPages',()=>{
  for(const text of [
    '<article><h1>Cloudflare and JavaScript</h1>Turnstile setup guide</article><script src="/analytics.js"></script>',
    '<main>42</main>','<main>A working result</main><script src="/app.js"></script>',
    '<title>404 error debugging guide</title><article>How to diagnose HTTP failures</article>',
    '<title>Login tutorial</title><article>Example form:</article><input type="password">'
  ])assert.equal(webReadProblem(200,html(text),text),'');
});
test('soft404AndLoginFormsAreNotReadableDocuments',()=>{
  const missing='<title>404: Page is not found</title><h1>404</h1>',login='<title>Sign in</title><input type="password">';
  assert.equal(webReadProblem(200,html(missing),missing),'WEB_NOT_FOUND');
  assert.equal(webReadProblem(200,html(login),login),'WEB_LOGIN_REQUIRED');
  assert.equal(webReadProblem(200,plain(' '),' '),'WEB_EMPTY_CONTENT');
  assert.equal(webReadProblem(403,html(''),'',true),'WEB_CHALLENGE');
});
