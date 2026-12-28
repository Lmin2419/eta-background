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
