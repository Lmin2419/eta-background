import test from 'node:test';
import assert from 'node:assert/strict';
import { AttachmentPreviewSelection, SelectedAttachmentMetadata } from '../entry/src/main/ets/core/attachment/selectedAttachmentPreview';
const fill=(n:number, bytes:number[])=>{const v=new Uint8Array(Math.min(n,512));v.set(bytes);return v;};
const png=(name='fixture.png',size=32):SelectedAttachmentMetadata=>({displayName:name,mimeType:'image/png',sizeBytes:size,header:fill(size,[137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,16,0,0,0,8])});
const txt=(name='fixture.txt',size=12):SelectedAttachmentMetadata=>({displayName:name,mimeType:'text/plain',sizeBytes:size,header: new Uint8Array(Math.min(size,512)).fill(65)});
test('only explicitly supplied local metadata becomes inert candidate, no prefix/path in result',()=>{
 const s=new AttachmentPreviewSelection(), g=s.begin(), p=png();assert.equal(s.complete(g,[p,txt()]),'accepted');
 const v=s.snapshot();assert.equal(v.length,2);assert.deepEqual(v[0],{id:'local-preview-1-0',displayName:'fixture.png',mimeType:'image/png',sizeBytes:32,status:'preflight-only'});
 assert.equal('header' in v[0],false);assert.ok(Object.isFrozen(v[0]));assert.ok(Object.isFrozen(v));p.header[0]=0;assert.equal(s.snapshot()[0].displayName,'fixture.png');
});
test('picker cancellation clears metadata and stale generations cannot restore choices',()=>{
 const s=new AttachmentPreviewSelection(),g=s.begin();s.clear();assert.equal(s.complete(g,[png()]),'stale');
 const a=s.begin(),b=s.begin();assert.equal(s.complete(a,[png()]),'stale');assert.equal(s.complete(b,[]),'cancelled');assert.deepEqual(s.snapshot(),[]);
 const c=s.begin();assert.equal(s.complete(c,[png()]),'accepted');assert.equal(s.complete(c,[txt()]),'stale');s.remove(s.snapshot()[0].id);assert.deepEqual(s.snapshot(),[]);
});
test('safe display filename and MIME/signature must agree; paths or corrupt binary fail whole batch',()=>{
 const s=new AttachmentPreviewSelection();
 for(const item of [png('../fixture.png'),png('file:///fixture.png'),png('bad\u202e.png'),{...png(),mimeType:'image/jpeg'}, {...png(),header:new Uint8Array(32)}, {...txt(),header:new Uint8Array(12)}]){
  const g=s.begin();assert.equal(s.complete(g,[txt(),item]),'rejected');assert.deepEqual(s.snapshot(),[]);
 }
});
test('individual, aggregate, image count, prefix-length and count limits',()=>{
 const s=new AttachmentPreviewSelection();
 for(const items of [[txt('one.txt',4_000_001)],[txt('one.txt',4_000_000),txt('two.txt',4_000_000),txt('three.txt',4_000_000),txt('four.txt',4_000_000)],
 [png(),png(),png()],[...Array(6)].map((_,i)=>txt('x'+i+'.txt')),[{...txt(),header:new Uint8Array(1)}],[{...txt(),sizeBytes:NaN}]]){
  assert.equal(s.complete(s.begin(),items),'rejected');assert.deepEqual(s.snapshot(),[]);
 }
});
test('PDF/JPEG/WebP preflight magic, text types; no claim of full file validity',()=>{
 const s=new AttachmentPreviewSelection();
 const cases:SelectedAttachmentMetadata[]=[
 {displayName:'a.pdf',mimeType:'application/pdf',sizeBytes:12,header:fill(12,[37,80,68,70,45,49,46,55])},
 {displayName:'b.JPG',mimeType:'image/jpeg',sizeBytes:6,header:fill(6,[255,216,255,224])},
 {displayName:'c.webp',mimeType:'image/webp',sizeBytes:16,header:fill(16,[82,73,70,70,8,0,0,0,87,69,66,80,86,80,56,32])},
 {...txt('d.md'),mimeType:'text/markdown'}, {...txt('e.csv'),mimeType:'text/csv'}];
 assert.equal(s.complete(s.begin(),cases),'accepted');assert.ok(s.snapshot().every(x=>x.status==='preflight-only'));
 const wrong={...cases[2],sizeBytes:17,header:fill(17,[82,73,70,70,8,0,0,0,87,69,66,80,86,80,56,32])};assert.equal(s.complete(s.begin(),[wrong]),'rejected');
});
test('PNG oversized pixel dimensions and unknown formats rejected',()=>{
 const s=new AttachmentPreviewSelection(),bad=png();bad.header[16]=1;
 assert.equal(s.complete(s.begin(),[bad]),'rejected');
 assert.equal(s.complete(s.begin(),[{...txt(),displayName:'fixture.zip',mimeType:'application/zip'}]),'rejected');
});
