// Exercise the ArkTS platform adapter itself with failing OS ports.
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import * as studio from '../../../entry/src/main/ets/core/pang/media/imageGen';

const code=transpileModule(readFileSync('entry/src/main/ets/platform/pang/media/ImageStudioPort.ets','utf8'),
  {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
const fail=()=>{throw Error('file://private-fixture');};
function adapter(fs:object={},extra:Record<string,object>={}){
  const modules:Record<string,object>={
    '@kit.CoreFileKit':{fileIo:{OpenMode:{READ_ONLY:1,CREATE:2,WRITE_ONLY:4,TRUNC:8,NOFOLLOW:16},...fs},
      picker:{DocumentViewPicker:class {async save(){return ['file://selected'];}}}},
    '@kit.ArkTS':{util:{Base64Helper:class {
      async decode(text:string){return new Uint8Array(Buffer.from(text,'base64'));}
      async encodeToString(bytes:Uint8Array){return Buffer.from(bytes).toString('base64');}
    }}}, '@kit.BasicServicesKit':{deviceInfo:{sdkApiVersion:23}},'@kit.ImageKit':{},'@kit.NetworkKit':{},
    '../../../core/pang/media/imageGen':studio,...extra
  };
  const target={} as {ImageStudioPort:new(context:object)=>studio.ImagePort};
  runInNewContext(code,{exports:target,require:(id:string)=>{assert.ok(Object.hasOwn(modules,id),id);return modules[id];}});
  return new target.ImageStudioPort({filesDir:'private'});
}
function disk(bytes:number[],size=3){
  const events:string[]=[],output:number[]=[];
  return {events,output,fs:{
    async open(path:string,mode:number){
      if(path==='file://selected'){events.push('writer');return {fd:2};}
      assert.ok(mode&16);events.push('reader');return {fd:1};
    },
    async stat(){return {size,isFile:()=>true};},
    async read(_fd:number,chunk:ArrayBuffer){
      if(!bytes.length)return 0;
      new Uint8Array(chunk)[0]=bytes.shift()!;return 1;
    },
    async write(_fd:number,chunk:ArrayBuffer){output.push(new Uint8Array(chunk)[0]);return 1;},
    async fsync(){events.push('synced');},
    async close(file:{fd:number}){events.push('close'+file.fd);}
  }};
}

test('gallery export honours short OS reads and writes and syncs before returning',async()=>{
  const d=disk([4,5,6]);
  assert.equal(await adapter(d.fs).export('photo'),true);
  assert.deepEqual(d.events,['reader','close1','writer','synced','close2']);
  assert.deepEqual(d.output,[4,5,6]);
});

test('a file that grew or shrank must not truncate the selected destination',async()=>{
  for(const bytes of [[4,5],[4,5,6,7]]){
    const d=disk(bytes);
    await assert.rejects(adapter(d.fs).export('photo'),/image read failed/);
    assert.deepEqual(d.events,['reader','close1']);
  }
});

test('native file failures are private and close both files even if sync fails',async()=>{
  const d=disk([4,5,6]),port=adapter({...d.fs,fsync:fail,unlink:fail});
  await assert.rejects(port.export('photo'),/image write failed/);
  assert.deepEqual(d.events,['reader','close1','writer','close2']);
  await assert.rejects(port.remove('photo'),/image removal failed/);
  await assert.rejects(adapter({open:fail}).reference('photo'),/image read failed/);
});

test('image generation cancelled during multipart conversion never starts the HTTP request',async()=>{
  const events:string[]=[];
  const http={RequestMethod:{POST:1},HttpDataType:{STRING:1},createHttp:()=>({
    destroy(){events.push('destroy');},
    async request(){events.push('request');return {responseCode:200,result:'{}'};}
  })};
  const port=adapter({}, {'@kit.NetworkKit':{http}});
  const pending=port.request({url:'https://example.invalid',headers:{},body:{},edit:'data:image/png;base64,AQID'});
  port.cancel();
  await assert.rejects(pending,/image request failed/);
  assert.deepEqual(events,['destroy']);
});

test('a native encoder error releases packer, pixels and source without exposing upstream data',async()=>{
  const events:string[]=[];
  const image={createImageSource:()=>({
    async getImageInfo(){return {mimeType:'image/png',size:{width:1,height:1}};},
    async createPixelMap(){return {async release(){events.push('pixels');}};},
    async release(){events.push('source');}
  }),createImagePacker:()=>({packToData:fail,async release(){events.push('packer');}})};
  await assert.rejects(adapter({}, {'@kit.ImageKit':{image}}).save('photo','AQID'),/image save failed/);
  assert.deepEqual(events,['packer','pixels','source']);
});

test('photo writes must report an integer count and a matching durable size',async()=>{
  for(const count of [NaN,0.5,0,-1,4]){
    const d=disk([4,5,6]);
    await assert.rejects(adapter({...d.fs,async write(){return count;}}).export('photo'),/image write failed/);
    assert.equal(d.events.at(-1),'close2');
  }
  const d=disk([4,5,6]);
  await assert.rejects(adapter({...d.fs,async stat(fd:number){
    return {size:fd===2?1:3,isFile:()=>true};
  }}).export('photo'),/image write failed/);
  assert.equal(d.events.at(-1),'close2');
});

test('built-in file picker rejects ambiguous, whitespace and empty paths before reading a private image',async()=>{
  for(const uris of [['file://'],['file:// '],['file://first','file://second']]){
    const d=disk([4,5,6]);
    const port=adapter(d.fs,{'@kit.CoreFileKit':{fileIo:d.fs,picker:{DocumentViewPicker:class {async save(){return uris;}}}}});
    await assert.rejects(port.export('photo'),/invalid uri/);
    assert.deepEqual(d.events,[]);
  }
});

test('zero byte data and encoders returning no PNG leave the gallery and output folder empty',async()=>{
  const actions:string[]=[];
  const image={createImageSource:()=>{actions.push('decode');return {
    async getImageInfo(){return {mimeType:'image/png',size:{width:100,height:100}};},
    async createPixelMap(){return {async release(){actions.push('pixels');}};},
    async release(){actions.push('source');}
  };},createImagePacker:()=>({async packToData(){return new ArrayBuffer(0);},async release(){actions.push('packer');}})};
  const port=adapter({async access(){actions.push('storage');return true;}},{'@kit.ImageKit':{image}});
  await assert.rejects(port.save('photo',''));
  assert.deepEqual(actions,[]);
  await assert.rejects(port.save('photo','AQID'),/image save failed/);
  assert.deepEqual(actions,['decode','packer','pixels','source']);
});

test('multipart uploads and the image decoder only receive the selected byte view',async()=>{
  const part=new Uint8Array([255,1,2,3,254]).subarray(1,4);
  const ark={util:{Base64Helper:class {async decode(){return part;}}}};
  const sent:number[][]=[];
  const http={RequestMethod:{POST:1},HttpDataType:{STRING:1},createHttp:()=>({
    destroy(){},async request(_url:string,options:{multiFormDataList:{data:ArrayBuffer}[]}){
      sent.push(Array.from(new Uint8Array(options.multiFormDataList[0].data)));
      return {responseCode:200,result:'{}'};
    }
  })};
  const image={createImageSource:(bytes:ArrayBuffer)=>{
    sent.push(Array.from(new Uint8Array(bytes)));
    return {async getImageInfo(){return {mimeType:'image/png',size:{width:32,height:32}};},async release(){}};
  }};
  const port=adapter({},{'@kit.ArkTS':ark,'@kit.NetworkKit':{http},'@kit.ImageKit':{image}});
  const url='data:image/png;base64,AQID';
  await port.request({url:'https://example.invalid',headers:{},body:{},edit:url});
  assert.equal(await port.prepareReference!(url),url);
  assert.deepEqual(sent,[[1,2,3],[1,2,3]]);
});

test('large and panoramic pictures use SDK file encoding when the default buffer is too small',async()=>{
  for(const width of [9000,5000]){
    const size={width,height:4000},actions:string[]=[];
    const image={createImageSource:()=>({
      async getImageInfo(){return {mimeType:'image/png',size};},
      async release(){actions.push('release');}
    }),createImagePacker:()=>({async packToFile(){actions.push('encode');},async release(){actions.push('packer');}})};
    const d=disk([4,5,6]);
    const port=adapter({...d.fs,async access(){return true;}},{'@kit.ImageKit':{image}});
    assert.deepEqual(await port.save('image','AQID'),size);
    assert.deepEqual(actions,['encode','packer','release']);
    assert.deepEqual(d.events,['reader','synced','close1']);
  }
});

test('system image preparation reports the uploaded reference dimensions, preserves PNG alpha and uses JPEG otherwise',async()=>{
  const url='data:image/png;base64,AQID';
  for(const variant of ['small','alpha','opaque','bad','broken map']){
    const events:string[]=[];
    const image={AlphaType:{OPAQUE:1,PREMUL:2,UNPREMUL:3},createImageSource:()=>({
      async getImageInfo(){
        return {mimeType:'image/png',size:variant==='small'?{width:720,height:960}:
          variant==='bad'?{width:0,height:720}:{width:3000,height:4000}};
      },
      async createPixelMap(){
        events.push('map');
        return {
          async getImageInfo(){if(variant==='broken map')throw Error('private image name');
            return {size:{width:1500,height:2000},alphaType:variant==='alpha'?2:1};},
          async release(){events.push('pixels released');}
        };
      },
      async release(){events.push('source released');}
    }),createImagePacker:()=>({
      async packToData(_pixels:object,options:{format:string;quality:number}){
        events.push(options.format+' '+options.quality);return new Uint8Array([1,2,3]).buffer;
      },
      async release(){events.push('packer released');}
    })};
    const port=adapter({}, {'@kit.ImageKit':{image}});
    const prepared=port.prepareReference!(url,(w,h)=>events.push(w+'x'+h));
    if(variant==='bad'||variant==='broken map'){
      await assert.rejects(prepared,/image reference failed/);
      assert.deepEqual(events,variant==='bad'?['source released']:['map','pixels released','source released']);
      continue;
    }
    assert.equal(await prepared,variant==='opaque'?url.replace('png','jpeg'):url);
    if(variant==='small')assert.deepEqual(events,['720x960','source released']);
    else{
      assert.ok(events.includes(variant==='alpha'?'image/png 100':'image/jpeg 90'));
      assert.ok(events.includes('1500x2000'));
      for(const item of ['source','pixels','packer'])assert.equal(events.filter(x=>x===item+' released').length,1);
    }
  }
});

test('the Android 4 MiB PNG fallback keeps its final JPEG and reports its actual dimensions',async()=>{
  const events:string[]=[];
  const image={AlphaType:{PREMUL:2,UNPREMUL:3},createImageSource:()=>({
    async getImageInfo(){return {mimeType:'image/png',size:{width:4096,height:4096}};},
    async createPixelMap(options:{desiredSize:{width:number;height:number}}){
      assert.equal(options.desiredSize.width,2048);assert.equal(options.desiredSize.height,2048);
      return {async getImageInfo(){return {size:options.desiredSize,alphaType:3};},async release(){events.push('pixels');}};
    },async release(){events.push('source');}
  }),createImagePacker:()=>({
    async packToData(_pixels:object,options:{format:string;quality:number}){
      events.push(options.format+' '+options.quality);return new ArrayBuffer(studio.IMAGE_REFERENCE_BYTES+1);
    },async release(){events.push('packer');}
  })};
  const ark={util:{Base64Helper:class {
    async decode(){return new Uint8Array([1,2,3]);}
    async encodeToString(bytes:Uint8Array){assert.equal(bytes.length,studio.IMAGE_REFERENCE_BYTES+1);return 'AAEC';}
  }}};
  const port=adapter({}, {'@kit.ImageKit':{image},'@kit.ArkTS':ark});
  assert.equal(await port.prepareReference!('data:image/png;base64,AQID',(w,h)=>events.push(w+'x'+h)),'data:image/jpeg;base64,AAEC');
  assert.deepEqual(events,['image/png 100','packer','image/jpeg 90','2048x2048','packer','pixels','source']);
});

test('cancel detaches a failed HTTP handle only once and rejects late generation data',async()=>{
  const events:string[]=[];
  let deliver:()=>void=()=>{throw Error('not sent');};
  const http={RequestMethod:{POST:1},HttpDataType:{STRING:1},createHttp:()=>({
    destroy(){events.push('destroy');throw Error('network cleanup');},
    request(){
      events.push('request');
      return new Promise(resolve=>{deliver=()=>resolve({responseCode:200,result:'{}'});});
    }
  })};
  const port=adapter({}, {'@kit.NetworkKit':{http}});
  const pending=port.request({url:'https://example.invalid',headers:{},body:{}});
  assert.doesNotThrow(()=>port.cancel());
  assert.doesNotThrow(()=>port.cancel());
  deliver();
  await assert.rejects(pending,/image request failed/);
  assert.deepEqual(events,['request','destroy']);
});

test('an HTTP handle cleanup error cannot replace generated data or the original download failure',async()=>{
  const events:string[]=[];
  const http={RequestMethod:{POST:1,GET:2},HttpDataType:{STRING:1,ARRAY_BUFFER:2},createHttp:()=>({
    destroy(){events.push('destroy');throw Error('network cleanup');},
    async request(_url:string,options:{method:number}){
      if(options.method===2)throw Error('download unavailable');
      return {responseCode:200,result:'{}'};
    }
  })};
  const port=adapter({}, {'@kit.NetworkKit':{http}});
  assert.equal(await port.request({url:'https://example.invalid',headers:{},body:{}}),'{}');
  await assert.rejects(port.download('https://images.example.com/sample.png'),/^Error: download failed$/);
  port.cancel();
  assert.deepEqual(events,['destroy','destroy']);
});

test('cancelling or refusing the document save dialog does not read or write an image',async()=>{
  const d=disk([4,5,6]);
  let declined=false;
  const picker={DocumentViewPicker:class {async save(){if(declined)throw Error('denied');return [];}}};
  const port=adapter(d.fs,{'@kit.CoreFileKit':{fileIo:d.fs,picker}});
  assert.equal(await port.export('photo'),false);
  declined=true;
  await assert.rejects(port.export('photo'),/denied/);
  assert.deepEqual(d.events,[]);
});

test('only a missing gallery file counts as already removed, never denial, stat failure or invalid ID',async()=>{
 const missing=()=>{throw Object.assign(Error('not found'),{code:13900002});};
 const absent=adapter({stat:missing,unlink:missing});
 assert.equal(await absent.missing!('photo'),true);await absent.remove('photo');
 assert.equal(await adapter({stat:async()=>({size:0})}).missing!('photo'),false);
 for(const code of [13900013,13900005,undefined]){
   const failure=()=>{throw Object.assign(Error('private path'),{code});};
   const blocked=adapter({stat:failure,unlink:failure});
   await assert.rejects(blocked.missing!('photo'),/image lookup failed/);
   await assert.rejects(blocked.remove('photo'),/image removal failed/);
 }
 await assert.rejects(absent.missing!('../outside'),/image lookup failed/);
 await assert.rejects(absent.remove('../outside'),/image removal failed/);
});

test('ImageKit cleanup never changes an encoded PNG or turns a valid reference into a failed request',async()=>{
  for(const sync of [false,true]){
    const events:string[]=[];
    const release=(name:string)=>()=>{
      events.push(name);
      if(sync)throw Error('closed source path');
      return Promise.reject(Error('closed source path'));
    };
    const small={width:20,height:10},large={width:4000,height:3000};
    let size=small,bad=false;
    const image={AlphaType:{PREMUL:2,UNPREMUL:3},createImageSource:()=>({
      async getImageInfo(){if(bad)throw Error('decode failed');return {mimeType:'image/png',size};},
      async createPixelMap(){return {async getImageInfo(){return {size:small,alphaType:2};},release:release('pixels')};},
      release:release('source')
    }),createImagePacker:()=>({
      async packToData(){events.push('encode');return new Uint8Array([4,5,6]).buffer;},
      async packToFile(){events.push('file');},release:release('packer')
    })};
    const d=disk([]);
    const port=adapter({...d.fs,async access(){return true;}},{'@kit.ImageKit':{image}});
    assert.deepEqual(await port.save('photo','AQID'),small);assert.deepEqual(d.output,[4,5,6]);
    assert.deepEqual(events.splice(0),['encode','packer','pixels','source']);
    assert.equal(await port.prepareReference!('data:image/png;base64,AQID'),'data:image/png;base64,AQID');
    assert.deepEqual(events.splice(0),['source']);
    size=large;
    assert.deepEqual(await port.save('large','AQID'),large);
    assert.deepEqual(events.splice(0),['file','packer','source']);
    assert.equal(await port.prepareReference!('data:image/png;base64,AQID'),'data:image/png;base64,BAUG');
    assert.deepEqual(events.splice(0),['encode','packer','pixels','source']);
    assert.equal(d.events.filter(x=>x==='synced').length,2);
    bad=true;
    await assert.rejects(port.save('bad','AQID'),/image save failed/);
    await assert.rejects(port.prepareReference!('data:image/png;base64,AQID'),/image reference failed/);
    assert.deepEqual(events,['source','source']);
  }
});

test('a decoder returning no bytes cannot create an image source, a gallery entry or a request',async()=>{
  let calls=0;
  const image={createImageSource(){calls++;return {getImageInfo:fail,release:async()=>{}};}};
  const ark={util:{Base64Helper:class {async decode(){return new Uint8Array();}}}};
  const port=adapter({}, {'@kit.ImageKit':{image},'@kit.ArkTS':ark});
  await assert.rejects(port.save('photo','AQID'),/image save failed/);
  await assert.rejects(port.prepareReference!('data:image/png;base64,AQID'),/image reference failed/);
  assert.equal(calls,0);
});
