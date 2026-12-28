// Ported from agent/web/WebResponseDecoderTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {decodeWebResponse,WEB_MAX_BYTES} from '../../entry/src/main/ets/core/eta/web/webResponseDecoder';
import {extractWebPage} from '../../entry/src/main/ets/core/eta/web/webPageContent';
const decode=(raw:Uint8Array,type='',cut=false)=>decodeWebResponse(raw,type,cut,
  (bytes,label,fatal,stream)=>new TextDecoder(label,{fatal}).decode(bytes,{stream}));
const gbk=(prefix:string)=>Buffer.concat([Buffer.from(prefix),Buffer.from([0xd6,0xd0,0xce,0xc4])]);
test('bomOverridesHttpCharsetAndHtmlMeta',()=>{
  const text='<meta charset="GBK">中文',bytes=Buffer.from('\ufeff'+text);
  for(const header of ['GBK','not-a-charset'])assert.deepEqual(decode(bytes,'text/html; charset='+header),{text,charset:'UTF-8',contentType:'text/html',lossy:false});
});
test('httpCharsetOverridesConflictingHtmlMetaForChineseContent',()=>{
  const prefix='<meta charset="UTF-8">';
  assert.deepEqual(decode(gbk(prefix),'text/html; charset=GBK'),{text:prefix+'中文',charset:'GBK',contentType:'text/html',lossy:false});
});
test('htmlMetaSupportsCharsetAndHttpEquivDeclarations',()=>{
  for(const tag of ['<meta charset="GBK">',"<meta http-equiv='Content-Type' content='text/html; charset=GBK'>"]){
    assert.deepEqual(decode(gbk(tag),'text/html'),{text:tag+'中文',charset:'GBK',contentType:'text/html',lossy:false});
  }
});
test('statefulHtmlEncodingIsNotRejectedBecauseItUsesEscapeBytes',()=>{
  const prefix='<html><meta charset="ISO-2022-JP">';
  const bytes=Buffer.from(prefix+'\x1b$B$"\x1b(B','latin1');
  assert.deepEqual(decode(bytes),{text:prefix+'あ',charset:'ISO-2022-JP',contentType:'text/html',lossy:false});
});
test('missingContentTypeRecognizesHtmlAfterUtf8OrUtf16Bom',()=>{
  const text='<main>中文网页😀</main>';
  for(const bytes of [Buffer.from('\ufeff'+text),Buffer.from('\ufeff'+text,'utf16le'),Buffer.from('\ufeff'+text,'utf16le').swap16()]){
    const doc=decode(bytes);assert.equal(doc.contentType,'text/html');assert.equal(doc.text,text);
    assert.equal(extractWebPage(doc.text,doc.contentType,'https://example.test').content,'中文网页😀');
  }
});
test('absentMimeDistinguishesHtmlFragmentsFromPlainTextAndExplicitMimeWins',()=>{
  const html='<article>文本</article>';
  assert.equal(decode(Buffer.from(html)).contentType,'text/html');
  for(const raw of ['普通文本\n第二行','<binary>文字范例'])assert.equal(decode(Buffer.from(raw)).contentType,'text/plain');
  assert.equal(decode(Buffer.from(html),'text/plain').text,html);
  assert.equal(decode(Buffer.from(html),'text/plain').contentType,'text/plain');
});
test('utf8DownloadCutDropsOnlyIncompleteTrailingCharacterWithoutLossyFlag',()=>{
  for(let n=1;n<4;n++){
    const doc=decode(Buffer.from('prefix😀').subarray(0,-n),'text/plain',true);
    assert.equal(doc.text,'prefix');assert.equal(doc.lossy,false);
  }
});
test('utf16DownloadCutNeverLeaksHalfCodeUnitOrSurrogate',()=>{
  for(let n=1;n<4;n++){
    const doc=decode(Buffer.from('\ufeffprefix😀','utf16le').subarray(0,-n),'text/plain',true);
    assert.equal(doc.text,'prefix');assert.equal(doc.lossy,false);
  }
});
test('gbkCutAndMalformedCompleteResponseHaveDifferentLossyStatus',()=>{
  const bytes=Uint8Array.of(65,0xd6),type='text/plain; charset=GBK';
  assert.equal(decode(bytes,type,true).text,'A');assert.equal(decode(bytes,type,true).lossy,false);
  assert.equal(decode(bytes,type).text,'A�');assert.equal(decode(bytes,type).lossy,true);
});
test('genuineMalformedBytesAreMarkedLossyEvenWhenDownloadIsAlsoTruncated',()=>{
  const doc=decode(Uint8Array.of(65,0xc3,40,66,0xe4),'text/plain',true);
  assert.equal(doc.text,'A�(B');assert.equal(doc.lossy,true);
  const malformed=decode(Uint8Array.of(65,0xe4),'text/plain');
  assert.equal(malformed.lossy,true);assert.equal(malformed.text,'A�');
});
test('binarySignaturesWithoutMimeDoNotBecomePlainText',()=>{
  for(const signature of ['%PDF-','GIF89a','GIF87a','PK\x03\x04','\x1f\x8b','\x89PNG\r\n\x1a\n','\xff\xd8\xff']){
    assert.throws(()=>decode(Buffer.from(signature,'latin1')),/BINARY_CONTENT/);
  }
  assert.throws(()=>decode(Uint8Array.of(65,0,66),'text/plain'),/BINARY_CONTENT/);
});
test('unsupportedMimeOrCharsetHasAnExplicitFailure',()=>{
  for(const type of ['application/pdf','image/png','application/octet-stream'])assert.throws(()=>decode(Buffer.from('sample'),type),/UNSUPPORTED_CONTENT_TYPE/);
  assert.throws(()=>decode(Buffer.from('text'),'text/plain; charset=no-such-encoding'),/UNSUPPORTED_CHARSET/);
});
test('jsonBomIsRemovedButOriginalSpacingIsPreserved',()=>{
  const text='{ "text": "中文" }';
  const decoded=decode(Buffer.from('\ufeff'+text),'application/problem+json');
  assert.equal(decoded.text,text);assert.equal(decoded.contentType,'application/problem+json');assert.equal(decoded.lossy,false);
});
test('emptyBodyAndDecodeBudgetAreHandledWithoutUnboundedAllocation',()=>{
  assert.equal(decode(new Uint8Array()).text,'');
  assert.throws(()=>decode(new Uint8Array(WEB_MAX_BYTES+1),'text/plain'),/WEB_DECODE_LIMIT/);
});
