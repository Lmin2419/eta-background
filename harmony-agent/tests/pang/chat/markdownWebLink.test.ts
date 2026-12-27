import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { safeMarkdownWebUrl,visibleMarkdownWebLink,currentMarkdownWebLink } from '../../../entry/src/main/ets/core/pang/chat/markdownWebLink';
import { renderSpans } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { inlineText } from '../../../entry/src/main/ets/core/eta/markdown/markdownInline';
import { MarkdownValueFixture,markdownLinkFixtureParagraphs } from '../../../entry/src/main/ets/core/pang/chat/markdownLinkPreviewFixture';

test('only bounded, unambiguous HTTP(S) destinations pass and exact source is preserved',()=>{
  for(const url of ['https://example.com','http://docs.example.com:8080/a?b=c#d','HTTPS://Example.COM/a%20b#part',MarkdownValueFixture.target]){
    assert.equal(safeMarkdownWebUrl(url),url,url);
  }
  for(const url of ['','mailto:fixture@example.invalid','file:///synthetic.txt','myapp://open','https:example.com',
    'https:///example.com','https://example.com@other.example.com','https://user:password@example.com',
    'https://%65xample.com','https://example.com\\path','https://example.com/a b','https://example.com/%00',
    'https://example.com/%gg','https://example.com/%5c','https://example.com/\u202eabc','https://x',
    'https://127.0.0.1','https://example.com:0','https://example.com:65536','https://-example.com',
    'https://example..com','https://example.com.','https://example.com/'+ 'a'.repeat(769)]){
    assert.equal(safeMarkdownWebUrl(url),null,url);
  }
});
test('actual parsed Markdown spans activate only visible non-code exact safe destinations; replacements fail closed',()=>{
  const value=inlineText(MarkdownValueFixture.markdown);
  const spans=renderSpans(value);
  const web=spans.find(span=>span.text==='Synthetic web link')!;
  const unsupported=spans.find(span=>span.text==='Unsupported mail link')!;
  assert.equal(visibleMarkdownWebLink(web),MarkdownValueFixture.target);
  assert.equal(visibleMarkdownWebLink(unsupported),null);
  assert.equal(visibleMarkdownWebLink({...web,visible:false}),null);
  assert.equal(visibleMarkdownWebLink({...web,code:true}),null);
  assert.equal(currentMarkdownWebLink(MarkdownValueFixture.target,spans),true);
  assert.equal(currentMarkdownWebLink(MarkdownValueFixture.target,[{...web,visible:false}]),false);
  assert.equal(currentMarkdownWebLink(MarkdownValueFixture.target,[{...web,url:'https://other.invalid'}]),false);
  assert.equal(currentMarkdownWebLink('https://other.invalid',spans),false);
  assert.equal(currentMarkdownWebLink(unsupported.url,spans),false);
});
test('only isolated fixture supplies the inert confirmation witness; production handoff revalidates the target',()=>{
  const base=new URL('../../../entry/src/main/',import.meta.url);
  const profile=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',base),'utf8')) as {src:string[]};
  assert.ok(!profile.src.includes('pages/PangMarkdownLinkPreview'));
  for(const page of ['Index.ets','FoundationPreview.ets','PangCodeViewportPreview.ets']){
    const text=readFileSync(new URL('ets/pages/'+page,base),'utf8');
    assert.ok(!text.includes('testOnlyOpenConfirmedLink'));
  }
  const text=readFileSync(new URL('ets/ui/eta/markdown/MarkdownText.ets',base),'utf8');
  assert.ok(text.includes('currentMarkdownWebLink(destination,this.spans)'));
  assert.ok(text.includes('onConfirm:()=>this.confirmLink(generation,destination)'));
  const platform=readFileSync(new URL('ets/platform/EtaTextActions.ets',base),'utf8');
  assert.ok(platform.includes('safeMarkdownWebUrl(url)'));
  assert.ok(platform.includes("action:'ohos.want.action.viewData',uri:safe"));
});

test('actual Markdown fixture has two distinct native Text contexts rather than one multiline shared Span hit box',()=>{
  const values=markdownLinkFixtureParagraphs();
  assert.equal(values.web.text,'Synthetic web link');
  assert.equal(values.unsupported.text,'Unsupported mail link');
  const web=renderSpans(values.web),unsupported=renderSpans(values.unsupported);
  assert.equal(web.length,1);assert.equal(unsupported.length,1);
  assert.equal(visibleMarkdownWebLink(web[0]),MarkdownValueFixture.target);
  assert.equal(visibleMarkdownWebLink(unsupported[0]),null);
  const wrapper=readFileSync(new URL('../../../entry/src/main/ets/pages/PangMarkdownLinkPreview.ets',import.meta.url),'utf8');
  assert.ok(wrapper.includes('MarkdownTextView({value:this.values.web,'));
  assert.ok(wrapper.includes('MarkdownTextView({value:this.values.unsupported,'));
});
