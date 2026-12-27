// Ported subset from app/src/test/kotlin/io/github/mangi/eta/agent/document/DocumentReader38Test.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import { AttachmentPreviewSelection,AttachmentPreviewCandidate,ATTACHMENT_PREFIX_BYTES } from '../../../entry/src/main/ets/core/attachment/selectedAttachmentPreview';
import { prepareSelectedText,SelectedTextBytes } from '../../../entry/src/main/ets/core/pang/media/selectedTextPreview';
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
