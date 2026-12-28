// Exercise the real platform adapter methods with local failing SDK stand-ins.
// No ArkWeb instance, document picker or network connection is created.
import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {transpileModule,ModuleKind,ScriptTarget} from 'typescript';
import * as panel from '../../../entry/src/main/ets/core/eta/browser/browserPanelState';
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
    '../core/eta/browser/browserPanelState':panel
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
      Base64Helper:class{encodeToStringSync(){return 'fixture';}}}},
    '@kit.ImageKit':{image:{PixelMapFormat:{},createImagePacker:()=>({
      packToData:async(_pixel:object,options:{format:string})=>{
        formats.push(options.format);
        return new ArrayBuffer(1);
      },release:async()=>{packersReleased++;}
    })}},
    '../core/browser':{BrowserTools:class {invalidate(){}}},
    '../core/eta/browser/browserPanelState':panel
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
      Base64Helper:class{encodeToStringSync(value:Uint8Array){return Buffer.from(value).toString('base64');}}}},
    '@kit.ImageKit':{image:{PixelMapFormat:{},createImagePacker:()=>({
      packToData:async(source:object,settings:{format:string})=>{
        assert.equal(source,pixel);
        assert.equal(settings.format,'image/png');
        encodes++;
        return Uint8Array.of(64,128,192,128).buffer;
      },release:async()=>{packersReleased++;}
    })}},
    '../core/browser':{BrowserTools:class {invalidate(){}}},
    '../core/eta/browser/browserPanelState':panel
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
