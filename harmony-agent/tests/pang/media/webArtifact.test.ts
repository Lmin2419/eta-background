// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{Artifact,ArtifactWebActivity}.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {CARD_LIMIT,CARD_POLICY,LocalCardDocument,cardPage,encodeCardPage,externalCardLink,readOnlyCardPage,webArtifact}
  from '../../../entry/src/main/ets/core/pang/media/webArtifact';

test('explicit complete HTML and SVG fences become cards, original source remains available',()=>{
  const html=' <!DOCTYPE html>\n<html lang="en"><title> Example </title><body>test</body></html>\n';
  assert.deepEqual(webArtifact(' htm ',html),{kind:'html',title:'Example',body:html.trim()});
  const svg='<svg viewBox="0 0 1 1"><title>示例</title><circle r=".5"/></svg>';
  assert.deepEqual(webArtifact('SVG',svg),{kind:'svg',title:'示例',body:svg});
  for(const label of [null,'','text','xml','markdown','svg','html info'])assert.equal(webArtifact(label,html),null);
  assert.equal(webArtifact('html','<html>unfinished'),null);
  assert.equal(webArtifact('svg','<svgx></svg>'),null);
  assert.equal(webArtifact('html','https://example.invalid/'),null);
  const limit='<html>'+'a'.repeat(CARD_LIMIT-13)+'</html>';
  assert.equal(webArtifact('html',limit)?.body.length,CARD_LIMIT);
  assert.equal(webArtifact('html',limit+' '),null);
});
test('only inline script and styling are enabled before the first character of supplied content',()=>{
  const body='<html><body><script>document.title="demo"</script></body></html>';
  const page=cardPage('html',body);
  assert.ok(page.indexOf(CARD_POLICY)>0&&page.indexOf(CARD_POLICY)<page.indexOf(body));
  assert.ok(page.endsWith(body));assert.match(page,/no-referrer/);
  const rules=CARD_POLICY.split('; ');
  for(const kind of ['default-src','media-src','connect-src','object-src','frame-src','form-action','base-uri','worker-src','font-src','manifest-src']){
    assert.ok(rules.includes(kind+" 'none'"));
  }
  assert.ok(rules.includes("script-src 'unsafe-inline'"));
  assert.ok(rules.includes('img-src data:'));
  assert.throws(()=>cardPage('html','text'));
});
test('each request hook admits only the exact initial document once per view and never after close',()=>{
  for(const resource of [false,true]){
    const doc=new LocalCardDocument('ZXhhbXBsZQ=='),initial=doc.url;
    assert.equal(doc.consume(initial+'x',true,'GET',false,false,resource),false);
    assert.equal(doc.consume(initial,false,'GET',false,false,resource),false);
    assert.equal(doc.consume(initial,true,'POST',false,false,resource),false);
    assert.equal(doc.consume(initial,true,'GET',true,false,resource),false);
    assert.equal(doc.consume(initial,true,'GET',false,true,resource),false);
    assert.equal(doc.consume(initial,true,'GET',false,false,resource),true);
    assert.equal(doc.consume(initial,true,'GET',false,false,resource),false);
    doc.close();
    assert.equal(doc.consume(initial,true,'GET',false,false,!resource),false);
  }
});
test('external links require an explicit main frame gesture and validated HTTP(S) authority',()=>{
  const url='https://example.invalid/help';
  assert.equal(externalCardLink(url,true,true,false),true);
  assert.equal(externalCardLink(url,false,true,false),false);
  assert.equal(externalCardLink(url,true,false,false),false);
  assert.equal(externalCardLink(url,true,true,true),false);
  for(const blocked of ['about:blank','file:///sample','data:text/plain,example','app://local','https://example.invalid:0/',
    'https://example.invalid/path\n','https://sample@example.invalid/','https://example.invalid\\path',url+'a'.repeat(2048)]){
    assert.equal(externalCardLink(blocked,true,true,false),false);
  }
});
test('chat viewer uses its own nonpersistent ArkWeb instance without the browser controller or native proxies',()=>{
  const file='entry/src/main/ets/ui/pang/media/WebArtifactCard.ets';
  const code=readFileSync(file,'utf8');
  for(const option of ['incognitoMode:true','.fileAccess(false)','.blockNetwork(true)','.enableAutoFill(false)',
    '.geolocationAccess(false)','.databaseAccess(false)','.domStorageAccess(false)','.onlineImageAccess(false)',
    '.onLoadIntercept(','.onInterceptRequest(','.onPermissionRequest(','.onShowFileSelector(','.onScreenCaptureRequest(']){
    assert.ok(code.includes(option),option);
  }
  assert.doesNotMatch(code,/BrowserHost|javaScriptProxy|registerJavaScriptProxy|runJavaScript|\.loadUrl\(/);
  assert.ok(code.includes('.bindContentCover(this.visible,this.viewer,'));
  assert.doesNotMatch(code,/\$\$this/);
  const markdown=readFileSync('entry/src/main/ets/ui/eta/markdown/MarkdownContent.ets','utf8');
  assert.match(markdown,/WebArtifactCard\(\{/);assert.match(markdown,/this\.ordinaryCode\(\)/);
});

test('an engine without isolation can display only an inert exact copy of each card source',()=>{
  const html='<html><title>Example &amp; test</title><body><button onclick="this.textContent=2">1</button></body></html>';
  const svg='<svg viewBox="0 0 100 100"><title>示例</title><circle r="40"/></svg>';
  for(const [language,body] of [['html',html],['svg',svg]]){
    const page=readOnlyCardPage(language,body);
    assert.ok(page.includes("default-src 'none'"));
    assert.ok(!page.includes('unsafe-inline'));
    const source=page.split('<pre wrap>')[1].split('</pre>')[0];
    assert.doesNotMatch(source,/[<>]/);
    assert.equal(source.replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&amp;/g,'&'),body);
    assert.ok(cardPage(language,body).endsWith(body));
  }
  assert.throws(()=>readOnlyCardPage('html','not a web page'));
  const view=readFileSync('entry/src/main/ets/ui/pang/media/WebArtifactCard.ets','utf8');
  assert.ok(view.includes("typeof methods.blockNetwork==='function'"));
  assert.ok(view.includes('.javaScriptAccess(false).fileAccess(false).domStorageAccess(false).mixedMode(MixedMode.None)'));
  assert.ok(view.includes('!this.alive||url!==this.document?.url'));
  assert.ok(view.includes(".id('artifact-read-only-source')"));
  assert.ok(view.includes('PangCodeCopyButton({text:this.body,started:true})'));
});

test('local HTML and SVG URL bytes are exact UTF-8 without platform encoders, including split triples and surrogates',async()=>{
  const html='<html><title>é 首页</title><body>🌍 </body></html>';
  const svg='<svg viewBox="0 0 10 10"><title>折線</title><text>α β</text></svg>';
  for(const page of [cardPage('html',html),readOnlyCardPage('html',html),cardPage('svg',svg),readOnlyCardPage('svg',svg),
    'a','ab','abc','字'.repeat(8191)+'😀'+'\ud800'+'b\udc00','x'.repeat(8192)+'α'.repeat(8192)+'\u0000',
    '<html>'+'语'.repeat(CARD_LIMIT-13)+'</html>']){
    const encoded=await encodeCardPage(page,()=>true);
    assert.equal(encoded,Buffer.from(page,'utf8').toString('base64'));
    assert.equal(new LocalCardDocument(encoded).url,'data:text/html;base64,'+encoded);
  }
  await assert.rejects(encodeCardPage('',()=>true),/EMPTY_DOCUMENT/);
});

test('closing a local artifact between work slices discards all partial URL data',async()=>{
  let alive=true,slices=0;
  const loading=encodeCardPage('正在生成'.repeat(9000),()=>{slices++;return alive;});
  alive=false;
  assert.equal(await loading,'');
  assert.ok(slices>=2);
  assert.equal(await encodeCardPage('closed',()=>false),'');
});
