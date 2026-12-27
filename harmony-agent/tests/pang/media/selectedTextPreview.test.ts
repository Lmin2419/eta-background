// Ported subset from app/src/test/kotlin/io/github/mangi/eta/agent/document/DocumentReader38Test.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { AttachmentPreviewSelection,AttachmentPreviewCandidate,ATTACHMENT_PREFIX_BYTES } from '../../../entry/src/main/ets/core/attachment/selectedAttachmentPreview';
import { prepareSelectedText,prepareSelectedTextPages,SelectedTextBytes } from '../../../entry/src/main/ets/core/pang/media/selectedTextPreview';
function fixture(name:string,bytes:Uint8Array,mime=name.endsWith('.md')?'text/markdown':'text/plain'):SelectedTextBytes {
  const s=new AttachmentPreviewSelection(),g=s.begin();
  assert.equal(s.complete(g,[{displayName:name,mimeType:mime,sizeBytes:bytes.length,header:bytes.slice(0,ATTACHMENT_PREFIX_BYTES)}]),'accepted');
  return {candidate:s.snapshot()[0],bytes};
}
const utf8=(value:string)=>new Uint8Array(Buffer.from(value,'utf8'));
test('selected Chinese TXT CRLF and Markdown heading share Android line semantics',()=>{
  assert.deepEqual(prepareSelectedText(fixture('中文.txt',utf8('初夏\r\n风起'))),{displayName:'中文.txt',count:2,text:'L1 初夏\nL2 风起',outline:[],more:false});
  assert.deepEqual(prepareSelectedText(fixture('notes.md',utf8('# West coast\nRain'))),{displayName:'notes.md',count:2,text:'L1 # West coast\nL2 Rain',outline:['1 # West coast'],more:false});
});
test('UTF-8 BOM, CR/CRLF/LF, literal markdown, empty line and EOF numbering',()=>{
  const view=prepareSelectedText(fixture('notes.md',utf8('\ufeff# 甲\r\n\r### 不进目录\n## 乙 🐈\r')))!;
  assert.equal(view.count,4);assert.deepEqual(view.outline,['1 # 甲','4 ## 乙 🐈']);
  assert.equal(view.text,'L1 # 甲\nL2 \nL3 ### 不进目录\nL4 ## 乙 🐈');
});
test('bounded first 100 numbered lines and truthful more indication',()=>{
  const view=prepareSelectedText(fixture('long.txt',utf8('x\n'.repeat(101))))!;
  assert.equal(view.count,101);assert.equal(view.more,true);assert.equal(view.text.split('\n').length,100);
  assert.ok(view.text.endsWith('L100 x'));assert.ok(!view.text.includes('L101'));
});
test('reject incomplete, unsupported, mismatched or malformed inputs; never disclose bytes',()=>{
  const valid=fixture('local.txt',utf8('小文件')); const view=prepareSelectedText(valid)!;
  for(const change of [{displayName:'path/local.txt'},{mimeType:'text/csv'},{sizeBytes:valid.bytes.length+1},{status:'other'}]){
    assert.equal(prepareSelectedText({...valid,candidate:{...valid.candidate,...change} as AttachmentPreviewCandidate}),null);
  }
  assert.equal(prepareSelectedText({...valid,bytes:valid.bytes.slice(1)}),null);
  assert.equal(prepareSelectedText(fixture('large.txt',new Uint8Array(513).fill(65))),null);
  for(const bytes of [new Uint8Array([0xc0,0xaf]),new Uint8Array([0xe4,0xb8]),new Uint8Array([0xed,0xa0,0x80]),utf8('bad\u0085'),utf8('bad\u202e')]){
    assert.equal(prepareSelectedText(fixture('bad.txt',bytes)),null);
  }
  assert.equal('bytes' in view,false);assert.ok(Object.isFrozen(view));assert.ok(Object.isFrozen(view.outline));
  valid.bytes.fill(0);assert.equal(view.text,'L1 小文件');
});

test('bounded page receipt reaches final lines without rereading or retaining the selected bytes',()=>{
  const source='# Synthetic outline\n'+'x\n'.repeat(99)+'[literal](https://example.invalid)\nLast source line';
  const input=fixture('synthetic.md',utf8(source)),pages=prepareSelectedTextPages(input)!;
  assert.ok(source.length<ATTACHMENT_PREFIX_BYTES);
  assert.equal(pages.length,2);
  assert.equal(pages[0].first,1);assert.deepEqual(pages[0].slice,prepareSelectedText(input));
  assert.equal(pages[0].slice.count,102);assert.equal(pages[0].slice.more,true);
  assert.equal(pages[0].slice.text.split('\n').length,100);
  assert.equal(pages[1].first,101);assert.equal(pages[1].slice.count,102);assert.equal(pages[1].slice.more,false);
  assert.equal(pages[1].slice.text,'L101 [literal](https://example.invalid)\nL102 Last source line');
  assert.ok(Object.isFrozen(pages)&&pages.every(p=>Object.isFrozen(p)&&Object.isFrozen(p.slice)));
  input.bytes.fill(0);
  assert.equal(pages[1].slice.text,'L101 [literal](https://example.invalid)\nL102 Last source line');
  assert.equal('bytes' in pages[1],false);assert.equal('uri' in pages[1],false);
});

test('native renderer consumes only prepared pages and fixture remains preview-only',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const view=readFileSync(new URL('ets/ui/pang/media/SelectedTextDocumentViewer.ets',root),'utf8');
  assert.match(view,/Text\(line\)/);
  assert.match(view,/doc_line_number/);assert.match(view,/doc_previous/);assert.match(view,/doc_next/);
  assert.match(view,/this\.index=next;/);
  // Actual preview run 52078271344 showed Builder by-value enabled parameters
  // retained page one's state after the line content and counter had updated.
  assert.match(view,/\.enabled\(this\.index>0\)\.id\('pang-selected-text-prev'\)/);
  assert.match(view,/\.enabled\(this\.index\+1<this\.pages\.length&&this\.pages\[this\.index\]\?\.slice\.more===true\)/);
  assert.doesNotMatch(view,/@Builder private pageButton/);
  assert.doesNotMatch(view,/fileIo|Web\(|loadUrl|Markdown\(|fetch\(|upload|send\(|save\(|share\(/);
  const wrapper=readFileSync(new URL('ets/pages/PangSelectedPngPreview.ets',root),'utf8');
  assert.match(wrapper,/prepareSelectedTextPages\(\{candidate,bytes\}\)/);
  assert.match(wrapper,/bytes\.fill\(0\);\s*if\(pages\)/);
  assert.match(wrapper,/private closeText\(\):void\{this\.textShown=false;this\.selection\.clear\(\);this\.textPages=\[\];\}/);
  const registered=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')).src;
  assert.ok(!registered.includes('pages/PangSelectedPngPreview'));
});
