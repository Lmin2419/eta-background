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
