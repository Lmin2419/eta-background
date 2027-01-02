// Exercise the real platform adapter methods with local failing SDK stand-ins.
// No ArkWeb instance, document picker or network connection is created.
import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {transpileModule,ModuleKind,ScriptTarget} from 'typescript';
import {deflateSync,inflateSync} from 'node:zlib';
import {crc32} from '../../../entry/src/main/ets/core/backup';
import {BrowserTools} from '../../../entry/src/main/ets/core/browser';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import * as panel from '../../../entry/src/main/ets/core/eta/browser/browserPanelState';
import * as skillSource from '../../../entry/src/main/ets/core/eta/skills/skillSource';
import * as skillUtf8 from '../../../entry/src/main/ets/core/eta/skills/skillUtf8';
import * as strip from '../../../entry/src/main/ets/core/eta/browser/browserStrip';
import {SKILL_LIMITS} from '../../../entry/src/main/ets/core/eta/skills/skillTypes';

function adapter<T>(name:'BrowserHost'|'ImportSkill',ports:Record<string,unknown>):T{
  const source=readFileSync(new URL('../../../entry/src/main/ets/platform/'+name+'.ets',import.meta.url),'utf8');
  const code=transpileModule(source,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const target={};
  runInNewContext(code,{exports:target,require:(id:string)=>{
    assert.ok(Object.hasOwn(ports,id),'unexpected framework adapter');
    return ports[id];
  },setTimeout,clearTimeout});
  return target as T;
}

interface Host {
  attached:boolean;
  activate(id:string):void;
  release(id:string):void;
  navigate(url:string):Promise<void>;
  script(code:string):Promise<string>;
  snapshot():Promise<string>;
}
test('ArkWeb errors discard native payloads, avoid replay and release every image on capture failure',async()=>{
  let loads=0,scripts=0,releases=0,packerClosed=0;
  const formats:string[]=[];
  const fail=()=>{throw Error('private fixture detail');};
  class Controller {
    static enableWholeWebPageDrawing(){}
    loadUrl(){loads++;fail();}
    async runJavaScript(){scripts++;fail();}
    webPageSnapshot(_args:object,cb:(error:null,value:object)=>void){
      cb(null,{status:true,imagePixelMap:{
        getImageInfo:async()=>({pixelFormat:9}),
        release:async()=>{releases++;}
      }});
    }
  }
  const {BrowserHost}=adapter<{BrowserHost:new()=>Host}>('BrowserHost',{
    '@kit.ArkWeb':{webview:{WebviewController:Controller}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=> 'preview'}},
    '@kit.ImageKit':{image:{PixelMapFormat:{},createImagePacker:()=>({
      packToData:async(_pixel:object,options:{format:string})=>{formats.push(options.format);fail();},
      release:async()=>{packerClosed++;}
    })}},
    '../core/browser':{BrowserTools:class {invalidate(){}}},
    '../core/eta/browser/browserStrip':strip,'../core/eta/browser/browserPanelState':panel
  });
  const host=new BrowserHost();
  host.activate('fixture');
  host.attached=true;
  await assert.rejects(host.navigate('https://page.invalid/'),{message:'BROWSER_NAVIGATION_FAILED'});
  await assert.rejects(host.script('fixture'),{message:'BROWSER_ACTION_FAILED'});
  await assert.rejects(host.snapshot(),{message:'BROWSER_CAPTURE_FAILED'});
  host.release('fixture');
  assert.deepEqual([loads,scripts,releases,packerClosed],[1,1,1,1]);
  assert.deepEqual(formats,['image/png']);
});

for(const stage of ['open','stat','read','close','short'] as const){
  test('selected Skill '+stage+' error never submits a review or includes a document URI',async()=>{
    let closes=0,reviewed=false;
    const check=(name:string)=>{if(stage===name)throw Error('fixture://private-document');};
    const io={
      OpenMode:{READ_ONLY:1,NOFOLLOW:2},
      open:async()=>{check('open');return {fd:1};},
      stat:async()=>{check('stat');return {size:128};},
      read:async()=>{check('read');return stage==='short'?0:128;},
      close:async()=>{closes++;check('close');}
    };
    const picker={DocumentSelectOptions:class{},DocumentViewPicker:class {async select(){return ['fixture://private-document'];}}};
    const {importSkill}=adapter<{importSkill:(context:object)=>Promise<void>}>('ImportSkill',{
      '@kit.ArkTS':{util:{}},'@kit.CoreFileKit':{fileIo:io,picker},
      '../core/eta/skills/skillTypes':{SKILL_LIMITS},
      '../core/eta/skills/skillSource':skillSource,
      '../core/eta/skills/skillUtf8':skillUtf8,
      './OfflineQrReader':{readQrImage:async()=>assert.fail('failed file must never reach image decoding')},
      '../core/pang/tools/userSkills':{readSkill:()=>{reviewed=true;}},
      './pang/media/ChatAttachmentStore':{DocumentCodec:class{}}
    });
    await assert.rejects(importSkill({}),{message:'SKILL_FILE_UNAVAILABLE'});
    assert.equal(closes,stage==='open'?0:1);
    assert.equal(reviewed,false);
  });
}

test('visible ArkWeb capture starts at 1280x800 then follows the active canvas without mixing owners',async()=>{
  const requests:{width:string;height:string}[]=[];
  let releaseCount=0,packersReleased=0;
  const formats:string[]=[];
  let finish:()=>void=()=>assert.fail('missing capture');
  class Controller {
    static enableWholeWebPageDrawing(){}
    webPageSnapshot(args:{size:{width:string;height:string}},cb:(error:null,value:object)=>void){
      requests.push(args.size);
      finish=()=>cb(null,{status:true,imagePixelMap:{
        getImageInfo:async()=>({pixelFormat:9}),release:async()=>{releaseCount++;}
      }});
    }
  }
  const {BrowserHost}=adapter<{BrowserHost:new()=>Host&{setViewport(w:number,h:number):void}}>('BrowserHost',{
    '@kit.ArkWeb':{webview:{WebviewController:Controller}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=> 'preview',
      Base64Helper:class{async encodeToString(){return 'fixture';}}}},
    '@kit.ImageKit':{image:{PixelMapFormat:{},createImagePacker:()=>({
      packToData:async(_pixel:object,options:{format:string})=>{
        formats.push(options.format);
        return new ArrayBuffer(1);
      },release:async()=>{packersReleased++;}
    })}},
    '../core/browser':{BrowserTools:class {invalidate(){}}},
    '../core/eta/browser/browserStrip':strip,'../core/eta/browser/browserPanelState':panel
  });
  const first=new BrowserHost(),next=new BrowserHost();
  first.activate('first');
  first.attached=true;
  const beforeRotation=first.snapshot();
  first.setViewport(420,720);
  finish();
  await assert.rejects(beforeRotation,/截图期间网页已变化/);
  const beforeSwitch=first.snapshot();
  next.activate('next');
  next.attached=true;
  next.setViewport(780,664);
  finish();
  await assert.rejects(beforeSwitch,/截图期间网页已变化/);
  first.release('first');
  const visible=next.snapshot();
  finish();
  assert.equal(await visible,'data:image/png;base64,fixture');
  assert.deepEqual(requests.map(({width,height})=>[width,height]),[
    ['1280px','800px'],['420px','720px'],['780px','664px']
  ]);
  assert.equal(releaseCount,3);
  assert.equal(packersReleased,3);
  assert.deepEqual(formats,['image/png','image/png','image/png']);
  next.release('next');
});

test('ArkWeb keeps the original viewport and pixel map while a folded layout reports a transient subpixel size',async()=>{
  const requests:string[]=[];
  let releases=0,encodes=0,packersReleased=0;
  const viewport={width:1700,height:2600};
  const pixel={
    getImageInfo:async()=>({pixelFormat:9,size:viewport}),
    release:async()=>{releases++;}
  };
  class Controller {
    static enableWholeWebPageDrawing(){}
    webPageSnapshot({size}:{size:{width:string;height:string}},callback:(error:null,value:object)=>void){
      requests.push(size.width+' x '+size.height);
      callback(null,{status:true,imagePixelMap:pixel});
    }
  }
  const {BrowserHost}=adapter<{BrowserHost:new()=>Host&{setViewport(w:number,h:number):void}}>('BrowserHost',{
    '@kit.ArkWeb':{webview:{WebviewController:Controller}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=> 'preview',
      Base64Helper:class{async encodeToString(value:Uint8Array){return Buffer.from(value).toString('base64');}}}},
    '@kit.ImageKit':{image:{PixelMapFormat:{},createImagePacker:()=>({
      packToData:async(source:object,settings:{format:string})=>{
        assert.equal(source,pixel);
        assert.equal(settings.format,'image/png');
        encodes++;
        return Uint8Array.of(64,128,192,128).buffer;
      },release:async()=>{packersReleased++;}
    })}},
    '../core/browser':{BrowserTools:class {invalidate(){}}},
    '../core/eta/browser/browserStrip':strip,'../core/eta/browser/browserPanelState':panel
  });
  const host=new BrowserHost();
  host.activate('page');
  host.attached=true;
  host.setViewport(viewport.width,viewport.height);
  const capture=host.snapshot();
  host.setViewport(0.2,2600);
  host.setViewport(1700,0.001);
  host.setViewport(0,0);
  const image=await capture;
  assert.equal(image,'data:image/png;base64,QIDAgA==');
  assert.deepEqual(requests,['1700px x 2600px']);
  assert.deepEqual([encodes,releases],[1,1]);
  assert.equal(packersReleased,1);
  host.release('page');
  await assert.rejects(host.snapshot(),/关闭/);
  assert.equal(requests.length,1);
});

// Android BrowserScreenshotTest @ bc970716 uses this exact viewport and RGBA pattern.
// Here the visible canvas itself is the preview. Only the explicitly requested model
// image crosses the adapter. No second off-screen browser or JPEG thumbnail is used.
function pngChunk(kind:string,body:Buffer):Buffer{
  const chunk=Buffer.alloc(body.length+12);
  chunk.writeUInt32BE(body.length);
  chunk.write(kind,4,4,'ascii');
  body.copy(chunk,8);
  chunk.writeUInt32BE(crc32(chunk.subarray(4,-4)),chunk.length-4);
  return chunk;
}
function screenshotPng(width:number,height:number,rgba:Buffer):Buffer{
  const header=Buffer.alloc(13);
  header.writeUInt32BE(width);header.writeUInt32BE(height,4);
  header.set([8,6],8); // 8 bits per channel, RGBA.
  const stride=width*4;
  const rows=Buffer.alloc((stride+1)*height);
  for(let y=0;y<height;y++)rgba.copy(rows,y*(stride+1)+1,y*stride,(y+1)*stride);
  return Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),pngChunk('IHDR',header),
    pngChunk('IDAT',deflateSync(rows)),pngChunk('IEND',Buffer.alloc(0))]);
}
test('modelScreenshotRetainsViewportPixelsWhilePreviewStaysIndependent',async()=>{
  const width=1700,height=2600,stride=width*4;
  const background=Buffer.from([64,128,192,128]);
  const red=Buffer.from([255,0,0,255]);
  const original=Buffer.alloc(stride*height,background);
  for(let y=100;y<200;y++)original.fill(red,y*stride+100*4,y*stride+200*4);
  let draws=0,encoded=0,released=0,closed=0;
  function draw(){
    draws++;
    const rgba=Buffer.from(original);
    return {
      rgba,getImageInfo:async()=>({pixelFormat:9,size:{width,height}}),
      getBytesNumberPerRow:()=>stride,getPixelBytesNumber:()=>rgba.length,
      readPixelsToBuffer:async(out:ArrayBuffer)=>{new Uint8Array(out).set(rgba);},
      release:async()=>{rgba.fill(0);released++;}
    };
  }
  class Controller {
    static enableWholeWebPageDrawing(){}
    webPageSnapshot({size}:{size:{width:string;height:string}},callback:(error:null,value:object)=>void){
      assert.equal(size.width,'1700px');assert.equal(size.height,'2600px');
      callback(null,{status:true,imagePixelMap:draw()});
    }
  }
  const {BrowserHost}=adapter<{BrowserHost:new()=>Host&{tools:BrowserTools;setViewport(w:number,h:number):void}}>('BrowserHost',{
    '@kit.ArkWeb':{webview:{WebviewController:Controller}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=> 'preview',
      Base64Helper:class{async encodeToString(value:Uint8Array){return Buffer.from(value).toString('base64');}}}},
    '@kit.ImageKit':{image:{PixelMapFormat:{RGBA_8888:9},createImagePacker:()=>({
      packToData:async(pixel:ReturnType<typeof draw>,settings:{format:string})=>{
        assert.equal(settings.format,'image/png');
        assert.ok(pixel.rgba.equals(original));
        encoded++;
        return Uint8Array.from(screenshotPng(width,height,pixel.rgba)).buffer;
      },release:async()=>{closed++;}
    })}},
    '../core/browser':{BrowserTools},'../core/eta/browser/browserStrip':strip,'../core/eta/browser/browserPanelState':panel
  });
  const host=new BrowserHost();
  host.activate('visible');
  host.attached=true;
  host.setViewport(width,height);
  const capture=async()=>{
    const result=await host.tools.execute('browser_snapshot',{},new RunControl());
    assert.equal(result.ok,true);assert.equal(result.images?.length,1);
    const url=result.images?.[0].image_url?.url;
    assert.ok(url?.startsWith('data:image/png;base64,'));
    return url;
  };
  const first=await capture();
  assert.ok(first);
  host.setViewport(420,720);
  assert.deepEqual([draws,encoded,released,closed],[1,1,1,1]);
  const png=Buffer.from(first.slice('data:image/png;base64,'.length),'base64');
  assert.equal(png.subarray(0,8).toString('hex'),'89504e470d0a1a0a');
  assert.deepEqual([png.readUInt32BE(16),png.readUInt32BE(20)],[width,height]);
  assert.equal(png.toString('ascii',37,41),'IDAT');
  const bytes=inflateSync(png.subarray(41,41+png.readUInt32BE(33)));
  assert.equal(bytes.length,(stride+1)*height);
  const row=(y:number)=>bytes.subarray(y*(stride+1)+1,(y+1)*(stride+1));
  assert.ok(row(150).subarray(600,604).equals(red));
  assert.ok(row(20).subarray(80,84).equals(background));
  for(let y=0;y<height;y++)assert.ok(row(y).equals(original.subarray(y*stride,(y+1)*stride)),'row '+y);
  host.setViewport(width,height);
  assert.equal(await capture(),first);
  assert.deepEqual([draws,encoded,released,closed],[2,2,2,2]);
  host.release('visible');
});

test('full-screen takeover revokes an in-flight read and blocks AI until the user returns control',async()=>{
  let loads=0,scripts=0,finish:(value:string)=>void=()=>{};
  class Controller {
    static enableWholeWebPageDrawing(){}
    loadUrl(){loads++;}
    runJavaScript():Promise<string>{scripts++;return new Promise(resolve=>{finish=resolve;});}
  }
  interface ManagedHost extends Host {
    ready():boolean;frameReady():boolean;setPaused(paused:boolean):void;onAgentUse?:()=>void;
  }
  const {BrowserHost}=adapter<{BrowserHost:new()=>ManagedHost}>('BrowserHost',{
    '@kit.ArkWeb':{webview:{WebviewController:Controller}},
    '@kit.ArkTS':{},'@kit.ImageKit':{},
    '../core/browser':{BrowserTools:class {invalidate(){}}},
    '../core/eta/browser/browserStrip':strip,'../core/eta/browser/browserPanelState':panel
  });
  const host=new BrowserHost();let badges=0;
  host.activate('owner');host.attached=true;host.onAgentUse=()=>{badges++;};
  const pending=host.script('read');host.setPaused(true);finish('old');
  await assert.rejects(pending);assert.equal(host.ready(),false);assert.equal(host.frameReady(),true);
  await assert.rejects(host.navigate('https://example.com'));await assert.rejects(host.script('read'));
  await assert.rejects(host.snapshot());
  assert.deepEqual([loads,scripts,badges],[0,1,1]);
  host.setPaused(false);await host.navigate('https://example.com');
  assert.deepEqual([loads,scripts,badges],[1,1,2]);host.release('owner');
  host.setPaused(false);assert.equal(host.frameReady(),false);
});

test('ArkWeb never forwards an empty image or empty encoded result, and always releases both buffers',async()=>{
  const calls:string[]=[];
  let emptyPng=true;
  class Controller {
    static enableWholeWebPageDrawing(){}
    webPageSnapshot(_args:object,cb:(error:null,value:object)=>void){
      cb(null,{status:true,imagePixelMap:{
        getImageInfo:async()=>({pixelFormat:3,size:{width:1,height:1}}),
        release:async()=>{calls.push('pixels');}
      }});
    }
  }
  const {BrowserHost}=adapter<{BrowserHost:new()=>Host}>('BrowserHost',{
    '@kit.ArkWeb':{webview:{WebviewController:Controller}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=> 'preview',Base64Helper:class {
      async encodeToString(){calls.push('encode');return '';}
    }}},
    '@kit.ImageKit':{image:{PixelMapFormat:{},createImagePacker:()=>({
      packToData:async()=>new ArrayBuffer(emptyPng?0:2),
      release:async()=>{calls.push('packer');}
    })}},
    '../core/browser':{BrowserTools:class {invalidate(){}}},
    '../core/eta/browser/browserStrip':strip,'../core/eta/browser/browserPanelState':panel
  });
  const host=new BrowserHost();host.activate('empty-render');host.attached=true;
  try{
    await assert.rejects(host.snapshot(),{message:'BROWSER_CAPTURE_FAILED'});
    emptyPng=false;
    await assert.rejects(host.snapshot(),{message:'BROWSER_CAPTURE_FAILED'});
    assert.deepEqual(calls,['packer','pixels','encode','packer','pixels']);
  }finally{host.release('empty-render');}
});

test('An unavailable preview stays out of the turn and reports a readable error for the user',async()=>{
  for(const empty of ['', 'data:image/png;base64,', null]){
    const browser=new BrowserTools({
      navigate:async()=>{},script:async()=>'',ready:()=>true,invalidate:()=>{},
      snapshot:async()=>{if(empty===null)throw Error('BROWSER_CAPTURE_FAILED');return empty;}
    });
    await assert.rejects(browser.execute('browser_snapshot',{},new RunControl()),{message:'网页截图不可用'});
  }
});
