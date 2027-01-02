// Android LongImageGalleryActions.kt and EtaRenderDiagnostics.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import ts from 'typescript';
import { AlbumPort,saveArticle } from '../../../entry/src/main/ets/core/pang/data/gallerySave49';
import { ImageOutputPort,outputLongImage } from '../../../entry/src/main/ets/core/pang/data/longImageOutput';
import * as documents from '../../../entry/src/main/ets/core/pang/chat/conversationShare';
import * as writer from '../../../entry/src/main/ets/core/eta/markdownExportWriter';
import * as metrics from '../../../entry/src/main/ets/core/diagnostic/renderMetrics';

function adapter<T>(name:string,ports:Record<string,unknown>):T{
  const source=readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8');
  const js=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText;
  const exports={};
  new Function('exports','require',js)(exports,(key:string)=>{
    if(!(key in ports))throw Error('unknown platform dependency '+key);
    return ports[key];
  });
  return exports as T;
}
const pixel={width:1,height:1,data:new Uint8ClampedArray([128,128,128,255])};
const png=Uint8Array.from(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64')).buffer;
interface Device {
  imageOutputPort(context:object):ImageOutputPort;
  articleAlbum(context:object):AlbumPort;
}
function setup(){
  const calls:string[]=[],files=new Map<string,number>();
  const options={uri:'source',target:'new',png:png as ArrayBuffer,short:4,deny:false,empty:false,
    failCopy:false,failRollback:false,throwShare:false,dir:false,releaseMode:"normal"};
  async function close(path:string){calls.push('close '+path);}
  const fs={
    OpenMode:{READ_ONLY:0,WRITE_ONLY:1,TRUNC:2,CREATE:4},
    access:async()=>options.dir,mkdir:async()=>{calls.push('mkdir');options.dir=true;},
    listFile:async()=>[],unlink:async(path:string)=>{calls.push('unlink');files.delete(path.startsWith('cache/')?'cache/long-images/test.png':path);},
    open:async(path:string,mode:number)=>{
      const fd=path==='source'?'cache/long-images/test.png':path;
      const key=fd.startsWith('cache/')?'cache/long-images/test.png':fd;
      if(mode&2)files.set(key,0);
      return {fd:key};
    },
    stat:async(fd:string)=>({size:files.get(fd)??0}),
    write:async(fd:string,body:ArrayBuffer)=>{
      calls.push('write');
      const n=Math.min(options.short,body.byteLength);
      if(n>0)files.set(fd,(files.get(fd)??0)+n);
      return n;
    },
    copyFile:async(from:string,to:string)=>{
      calls.push('copy');
      files.set(to,(files.get(from)??0)-(options.failCopy?1:0));
    },
    fsync:async()=>{calls.push('sync');},close:async(file:{fd:string})=>close(file.fd)
  };
  const helper={
    PhotoType:{IMAGE:0},MediaAssetChangeRequest:{deleteAssets:async(_:object,targets:string[])=>{
      calls.push('rollback '+targets.join(','));if(options.failRollback)throw Error('declined');
      for(const file of targets)files.delete(file);
    }},
    getPhotoAccessHelper:()=>({
      showAssetsCreationDialog:async()=>{
        calls.push('dialog');
        if(options.deny)throw Error('access denied');
        return options.empty?[]:[options.target];
      },
      release:()=>{
        calls.push('release album');
        if(options.releaseMode==='sync')throw Error('already disconnected');
        if(options.releaseMode==='rejected')return Promise.reject(Error('cleanup failed'));
        if(options.releaseMode==='empty')return undefined;
        return Promise.resolve();
      }
    })
  };
  const kit=adapter<Device>('ShareDevice',{
    './Utf8':adapter('Utf8',{'@kit.ArkTS':{util:{TextEncoder}}}),
    '../core/eta/markdownExportWriter':writer,
    '../core/pang/chat/conversationShare':documents,
    '@kit.ArkTS':{util:{generateRandomUUID:()=> 'test'}},
    '@kit.CoreFileKit':{fileIo:fs,fileUri:{getUriFromPath:()=>options.uri}},
    '@kit.ImageKit':{image:{
      PixelMapFormat:{RGBA_8888:0},
      createPixelMap:async()=>({release:async()=>{calls.push('release map');}}),
      createImagePacker:()=>({packToData:async()=>options.png,release:async()=>{calls.push('release packer');}})
    }},
    '@kit.MediaLibraryKit':{photoAccessHelper:helper},
    '../../../default/ets/platform/ShareService':{showPngShare:async()=>{
      calls.push('chooser');if(options.throwShare)throw Error('unavailable');
    }}
  });
  const context={cacheDir:'cache'};
  const save=()=>saveArticle(1,()=>pixel,kit.articleAlbum(context),()=>true,()=>false);
  const share=()=>outputLongImage(pixel,true,()=>true,kit.imageOutputPort(context));
  return {options,calls,files,save,share,single:kit.imageOutputPort(context)};
}

test('Opening a long image creates no album entries. First save makes a private directory and finishes short writes',async()=>{
  const x=setup();assert.equal(x.calls.length,0);
  assert.deepEqual(await x.save(),{state:'saved',pages:1,cleanupComplete:true});
  assert.equal(x.files.get('new'),png.byteLength);
  assert.equal(x.calls.filter(v=>v==='write').length,Math.ceil(png.byteLength/4));
  assert.equal(x.calls.filter(v=>v==='mkdir').length,1);
  assert.equal(x.calls.filter(v=>v==='unlink').length,1);
  assert.deepEqual([...x.files.keys()],['new']);
  assert.ok(x.calls.includes('release map')&&x.calls.includes('release packer'));
  assert.ok(x.calls.includes('release album')&&x.calls.includes('close new'));
});
test('An empty encoder, a missing URI and invalid write counts never open a system chooser or leave a private PNG',async()=>{
  for(const failure of ['empty encoder','empty URI','zero write','invalid count']){
    const x=setup();
    if(failure==='empty encoder')x.options.png=new ArrayBuffer(0);
    if(failure==='empty URI')x.options.uri='';
    if(failure==='zero write')x.options.short=0;
    if(failure==='invalid count')x.options.short=Number.NaN;
    assert.equal(await x.share(),'failed');
    assert.equal(x.calls.includes('chooser'),false);
    assert.equal(x.calls.includes('unlink'),failure!=='empty encoder',failure);
    assert.equal(x.files.size,0);
    if(failure==='invalid count')assert.equal(x.calls.includes('sync'),false);
  }
});
test('Album cancellation and permission denial release the helper and staged file without copying',async()=>{
  for(const deny of [true,false]){
    const x=setup();x.options.deny=deny;x.options.empty=!deny;
    assert.equal((await x.save()).state,deny?'failed':'cancelled');
    assert.equal(x.calls.includes('copy'),false);
    assert.deepEqual(x.calls.slice(-2),['release album','unlink']);
  }
});
test('Whitespace returned as an album grant is never copied or submitted for deletion',async()=>{
  const x=setup();x.options.target='   ';
  assert.deepEqual(await x.save(),{state:'failed',cleanupComplete:false,pages:0});
  assert.equal(x.calls.some(action=>action==='copy'||action.startsWith('rollback')),false);
  assert.equal(x.files.size,0);
});
test('Short album copy rolls back the new target only. Failed rollback leaves an explicit incomplete receipt',async()=>{
  for(const fail of [true,false]){
    const x=setup();x.options.failCopy=true;x.options.failRollback=fail;
    assert.deepEqual(await x.save(),{state:'failed',cleanupComplete:!fail,pages:0});
    assert.ok(x.calls.includes('rollback new'));
    assert.equal(x.files.has('new'),fail);
    assert.ok(x.calls.includes('close new'));
  }
  const x=setup();x.options.throwShare=true;
  assert.equal(await x.share(),'failed');assert.equal(x.calls.at(-1),'unlink');
});

interface Timing {
  renderDevice():string;
  RenderTiming:new(ui:object,update:(hz:number,stats:metrics.FrameWindowStats)=>void,fail:(why:string)=>void)=>
    {start():void;onFrame(timestamp:number):void;stop():void};
}
function timing(){
  const seen:string[]=[],hz:number[]=[];
  const cfg={time:1,refresh:60,deny:false,clockFails:false,subscriptionFails:false};
  const display={getDefaultDisplaySync:()=>{if(cfg.deny)throw Error('denied');return {refreshRate:cfg.refresh};}};
  const systemDateTime={TimeType:{ACTIVE:0},getUptime:()=>{if(cfg.clockFails)throw Error('time');return cfg.time;}};
  const api=adapter<Timing>('RenderTiming',{
    '@kit.ArkUI':{display,FrameCallback:class {}},
    '@kit.BasicServicesKit':{systemDateTime,deviceInfo:{manufacture:'',productModel:'',osFullName:'',sdkApiVersion:0}},
    '../core/diagnostic/renderMetrics':metrics
  });
  let draw=()=>{};
  const ui={postFrameCallback:()=>{},getUIObserver:()=>({
    on:(_:string,callback:()=>void)=>{if(cfg.subscriptionFails)throw Error('unsupported');draw=callback;seen.push('on');},
    off:()=>{seen.push('off');}
  })};
  const timer=new api.RenderTiming(ui,(rate)=>hz.push(rate),s=>seen.push(s));
  return {api,timer,cfg,seen,hz,draw:()=>draw()};
}
test('Render sampling starts on demand, stops on exit and does not report a made-up device version',()=>{
  const x=timing();assert.deepEqual(x.seen,[]);assert.equal(x.api.renderDevice(),'HarmonyOS');
  x.timer.start();x.timer.start();x.timer.onFrame(0);x.cfg.time+=1000000;x.draw();
  x.timer.stop();x.timer.stop();x.draw();assert.deepEqual(x.hz,[60]);assert.deepEqual(x.seen,['on','off']);
});
test('Missing frame timestamps, backward clocks, unavailable displays and rejected frame subscriptions fail closed',()=>{
  for(const problem of ['bad time','negative delta','empty display','denied','clock error','subscribe']){
    const x=timing();x.cfg.subscriptionFails=problem==='subscribe';x.timer.start();
    if(problem==='bad time')x.cfg.time=Number.NaN;
    if(problem==='denied')x.cfg.deny=true;
    if(problem==='empty display')x.cfg.refresh=0;
    if(problem==='clock error')x.cfg.clockFails=true;
    x.timer.onFrame(0);if(problem==='negative delta')x.cfg.time=0;
    x.draw();x.draw();x.timer.stop();assert.deepEqual(x.hz,[],problem);
    assert.ok(x.seen.some(line=>line.startsWith('render ')),problem);
    assert.equal(x.seen.filter(line=>line==='off').length,problem==='subscribe'?0:1);
  }
});

test('Gallery retains the exact system receipt even if the helper is already closed',async()=>{
  for(const mode of ['sync','rejected','empty']){
    const x=setup();x.options.releaseMode=mode;
    assert.deepEqual(await x.save(),{state:'saved',pages:1,cleanupComplete:true},mode);
    assert.equal(x.files.get('new'),png.byteLength);
    assert.equal(x.calls.filter(v=>v==='release album').length,1);
    const partial=setup();partial.options.releaseMode=mode;partial.options.failCopy=true;
    assert.deepEqual(await partial.save(),{state:'failed',pages:0,cleanupComplete:true},mode);
    assert.deepEqual(partial.calls.filter(v=>v.startsWith('rollback')),['rollback new']);
  }
});
test('Helper disposal cannot replace approval, cancellation or the original error on one image',async()=>{
  for(const mode of ['sync','rejected','empty']){
    const x=setup();x.options.releaseMode=mode;
    assert.equal(await x.single.choose('source'),'new');
    x.options.empty=true;
    assert.equal(await x.single.choose('source'),'');
    x.options.deny=true;
    await assert.rejects(x.single.choose('source'),/access denied/);
    assert.equal(x.calls.filter(v=>v==='release album').length,3);
  }
});
