// Ported from ui/components/ChatImageCacheTest.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {ChatImageCache,imageSamplingFactor,IMAGE_CACHE_BYTES,THUMBNAIL_PX as px} from '../../../entry/src/main/ets/core/pang/media/chatImageCache';

test('thirty large pictures are sampled and the oldest thumbnail leaves the cache without recycling a live frame',async()=>{
  const cache=new ChatImageCache<{name:string}>();
  const sample=imageSamplingFactor(2048,1536,px);assert.equal(sample,4);
  const bytes=512*384*4;
  for(let index=0;index<30;index++){
    const name='fixture-'+index,pixels={name};
    const result=await cache.open(name,px,()=>true,async()=>({pixels,bytes}));
    assert.equal(result?.pixels,pixels);assert.equal(cache.get(name,px)?.pixels,pixels);
    assert.ok(cache.bytes<=IMAGE_CACHE_BYTES);if(!index)assert.equal(cache.bytes,bytes+name.length);
  }
  assert.equal(cache.get('fixture-0',px),undefined);
  const live=cache.get('fixture-29',px)!;cache.clear();assert.equal(cache.bytes,0);
  assert.equal(live.pixels.name,'fixture-29');assert.equal(live.shared,true);
});
test('phone screenshots preserve their short edge while a long stitched screenshot still fits',()=>{
  for(const [w,h] of [[1080,2400],[1440,3200],[1968,2184],[2400,1080],[4000,3000]]){
    const sample=imageSamplingFactor(w,h,px);
    assert.ok(Math.min(w,h)/sample>=360);assert.ok(Math.max(w,h)/sample<=1600);
  }
  assert.ok(20000/imageSamplingFactor(1080,20000,px)<=1600);
  assert.equal(imageSamplingFactor(1080,2400,1600),2);
  assert.throws(()=>imageSamplingFactor(Infinity,2400,px));
});
test('preview pixels, long data URLs and transient desktop frames are owned only by the viewer',async()=>{
  const cache=new ChatImageCache<number>();
  for(const [source,size,bytes] of [['photo',2560,80],['x'.repeat(2*1024*1024+1),px,90],['dsh-image:p',px,8],['too-big',1600,IMAGE_CACHE_BYTES]] as const){
    const result=await cache.open(source,size,()=>true,async()=>({pixels:3,bytes}));
    assert.equal(result?.shared,false);assert.equal(cache.bytes,0);
  }
  const source='data:image/png;base64,'+'a'.repeat(1000000);
  await cache.open(source,px,()=>true,async()=>({pixels:1,bytes:4096}));
  assert.equal(cache.bytes,source.length+4096);
  const reused=await cache.open(source,px,()=>true,async()=>assert.fail('decoded twice'));
  assert.equal(reused?.pixels,1);assert.equal(cache.get(source,1600),undefined);
});
test('two native decodes at a time, removed queued requests never start and stale work cannot refill a cleared cache',async()=>{
  const cache=new ChatImageCache<number>();
  let release=()=>{},active=true;
  const gate=new Promise<void>(resolve=>{release=resolve;}),started:number[]=[];
  const jobs=[0,1,2,3].map(i=>cache.open('card-'+i,px,()=>i!==2||active,async()=>{
    started.push(i);await gate;return {pixels:i,bytes:12};
  }));
  assert.deepEqual(started,[0,1]);active=false;cache.clear();release();
  const result=await Promise.all(jobs);
  assert.deepEqual(started,[0,1,3]);assert.equal(result[2],undefined);
  assert.equal(result[0]?.shared,false);assert.equal(cache.bytes,0);
});

import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {transpileModule,ScriptTarget,ModuleKind} from 'typescript';
import * as cache from '../../../entry/src/main/ets/core/pang/media/chatImageCache';

test('ImageKit receives sampled dimensions, releases native sources on refusal and never opens a URL',async()=>{
  const source=readFileSync('entry/src/main/ets/platform/pang/media/ChatImagePixels.ets','utf8');
  const code=transpileModule(source,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  let count=0,closed=0,released=0,files=0,frames=0,bytes=12345,denied=false;
  const ports:Record<string,object>={
    '../../../core/pang/media/chatImageCache':cache,
    '@kit.CoreFileKit':{fileIo:{OpenMode:{READ_ONLY:1,NOFOLLOW:2},
      async open(_uri:string,mode:number){assert.equal(mode,3);if(denied)throw Error();files++;return {fd:3};},
      async close(){closed++;}}},
    '@kit.ArkTS':{util:{Base64Helper:class{async decode(){return new Uint8Array([2]);}}}},
    '@kit.ImageKit':{image:{createImageSource(){
      count++;
      return {async getImageInfo(){return {size:{width:1080,height:2400}};},
        async createPixelMap({desiredSize}:{desiredSize:{width:number;height:number}}){
          assert.equal(desiredSize.width,540);assert.equal(desiredSize.height,1200);
          return {getPixelBytesNumber:()=>bytes,async release(){frames++;}};
        },async release(){released++;}};
    }}}
  };
  const api={} as {decodeChatImage(uri:string,limit:number,active:()=>boolean):Promise<{pixels:object;bytes:number}>;
    releaseChatPixels(pixels:object):Promise<void>};
  runInNewContext(code,{exports:api,require:(key:string)=>ports[key]});
  const load=(url:string)=>api.decodeChatImage(url,px,()=>true);
  const local='file://private/fixture.png';
  await assert.rejects(load('https://example.org/secret'));assert.equal(count,0);
  denied=true;await assert.rejects(load(local));assert.equal(count,0);denied=false;
  const image=await load(local);assert.equal(image.bytes,12345);assert.equal(frames,0);
  await api.releaseChatPixels(image.pixels);assert.equal(frames,1);
  bytes=0;await assert.rejects(load(local));await assert.rejects(load('data:image/png;base64,YQ=='));
  assert.equal(released,3);assert.equal(frames,3);assert.equal(count,3);
  assert.equal(files,2);assert.equal(closed,2);
});

test('off-screen image attachment keeps its name and action independently of PixelMap visibility',()=>{
  const strip=readFileSync('entry/src/main/ets/ui/pang/media/ChatAttachmentStrip.ets','utf8');
  const start=strip.indexOf('ChatImagePixels({');
  const tile=strip.slice(strip.lastIndexOf('Button({type:ButtonType.Normal})',start),strip.indexOf('AttachmentReceipt({'));
  assert.match(tile,/^Button\(\{type:ButtonType.Normal\}\)\{\s*ChatImagePixels\(/);
  assert.match(tile,/ChatImagePixels\(\{source:.*label:attachmentLabel\(key\)\}\)/);
  assert.match(tile,/\.accessibilityGroup\(true\)\.accessibilityText\(attachmentLabel\(key\)\)/);
  assert.match(tile,/\.accessibilityDescription\(\$r\('app.string.chat_view_image'\)\)/);
  assert.match(tile,/\.onClick\(.*this\.readPage\(key,/);
  const viewer=readFileSync('entry/src/main/ets/ui/pang/media/ChatImagePixels.ets','utf8');
  assert.match(viewer,/Image\(this.pixels\?\?this.source\).*\.id\(this.controlId\)/);
  assert.match(viewer,/if\(next\)this.show\(\);else this.drop\(\)/);
});
