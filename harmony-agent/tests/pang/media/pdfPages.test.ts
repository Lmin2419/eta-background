import test from 'node:test';
import assert from 'node:assert/strict';
import {PdfSource,readPdf,renderSize} from '../../../entry/src/main/ets/core/pang/media/pdfPages';
import {AttachmentShelf,prepareAttachments} from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import {attachmentKey,attachmentAlias} from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import {RunControl} from '../../../entry/src/main/ets/core/types';
const jpeg='data:image/jpeg;base64,QUJD';
function source(texts:string[],log:string[]):PdfSource{
  return {count:texts.length,close(){log.push('close');},page(index){
    log.push('page'+index);
    return {text:()=>texts[index],release(){log.push('release');},async jpeg(budget:number){log.push('jpeg'+budget);return jpeg;}};
  }};
}
test('PDF text layers can be read by page, adjacent range and offset without rasterizing content',async()=>{
  const log:string[]=[];
  const result=await readPdf(source(['one','two','three'],log),{page:2,through:3},0,7,3670016);
  assert.equal(result.text,'P2\ntwo\n');assert.equal(result.next,7);
  const next=await readPdf(source(['one','two','three'],log),{page:2,through:3},7,12,3670016);
  assert.equal(next.text,'P3\nthree\n');
  assert.deepEqual(log,['page1','release','page2','release','close','page1','release','page2','release','close']);
});
test('PDF previews request bounded pages, cleanup also runs after failures',async()=>{
  const log:string[]=[];
  assert.deepEqual(renderSize(720,540),[1440,1080]);assert.throws(()=>renderSize(0,10));
  const result=await readPdf(source(['text'],log),{},0,900,-1);
  assert.equal(result.image,jpeg);assert.deepEqual(log,['page0','jpeg3670016','release','close']);
  await assert.rejects(readPdf(source(['text'],log),{page:2},0,900,0));
  assert.equal(log.at(-1),'close');
  const broken=source([''],log);
  broken.page=()=>({text:()=>'',jpeg:async()=>{throw Error('failed');},release(){log.push('release');}});
  await assert.rejects(readPdf(broken,{},0,900,10));
  assert.deepEqual(log.slice(-2),['release','close']);
});
test('vision receives at most two scanned document previews and a selected read_file page, no image data inside JSON',async()=>{
  const keys=[1,2,3].map(i=>attachmentKey('00000000-0000-0000-0000-00000000000'+i,'doc.pdf'));
  const log:string[]=[];
  const shelf:AttachmentShelf={select:async()=>[],thumbnail:()=>'',remove:async()=>{},
    read:async(_owner,_key,offset,budget,limit,q)=>readPdf(source(['',''],log),q||{},offset,budget,limit)};
  const vision=await prepareAttachments(shelf,'id',keys,true,true);
  assert.equal(vision.parts.filter(p=>p.type==='image_url').length,2);
  assert.doesNotMatch(vision.parts.at(-1)?.text||'',/base64/);
  const response=await vision.tools!.device.execute('read_file',{path:'/attachments/'+attachmentAlias(keys[0]),page:2},new RunControl());
  assert.equal(response.images?.[0].image_url?.url,jpeg);
  assert.doesNotMatch(JSON.stringify(response.data),/base64/);
  const plain=await prepareAttachments(shelf,'id',keys,false,false);
  assert.ok(!plain.parts.some(p=>p.type==='image_url'));assert.match(plain.parts[0].text||'',/扫描件/);
});
