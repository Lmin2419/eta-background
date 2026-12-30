// Verify the acceptance receivers with the production GeneratedGallery.ets.
// Only the native file handles, clipboard and photo/share destinations are local.
import {test,type TestContext} from 'node:test';
import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {compileFunction} from 'node:vm';
import {ScriptTarget,ModuleKind,transpileModule} from 'typescript';
import * as photos from '../../../entry/src/main/ets/core/pang/chat/chatImage';

interface Summary {getPrimaryText():string;getProperty():{shareOption:string};}
interface Receivers {
  SampleClipboard:new()=>{setData(data:Summary):Promise<void>};
  SampleAlbum:new(dir:string)=>{share(uri:string):Promise<void>};
}
interface Gallery {
  saveGenerated(context:{filesDir:string},uris:string[]):Promise<number>;
  shareGenerated(context:{filesDir:string},uri:string):Promise<void>;
}
function compile(path:string){
  const js=transpileModule(fs.readFileSync(path,'utf8'),{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
  }).outputText;
  return compileFunction(js,['exports','require'],{filename:path});
}
const receivers=compile('scripts/pang-ci/native/overlay/SampleOutputs.ets');
const adapter=compile('entry/src/main/ets/platform/pang/media/GeneratedGallery.ets');
function setup(t:TestContext){
  const filesDir=fs.mkdtempSync(join(tmpdir(),'sample-output-'));
  t.after(()=>fs.rmSync(filesDir,{recursive:true,force:true}));
  const modes=fs.constants;
  const fileIo={
    OpenMode:{READ_ONLY:modes.O_RDONLY,WRITE_ONLY:modes.O_WRONLY,READ_WRITE:modes.O_RDWR,CREATE:modes.O_CREAT,TRUNC:modes.O_TRUNC,NOFOLLOW:modes.O_NOFOLLOW},
    accessSync:fs.existsSync,statSync:fs.statSync,writeSync:fs.writeSync,
    openSync:(path:string,mode:number)=>({fd:fs.openSync(path,mode)}),
    closeSync:(handle:{fd:number})=>fs.closeSync(handle.fd),
    open:async(path:string,mode:number)=>({fd:fs.openSync(path.startsWith('file://')?path.slice(7):path,mode)}),
    close:async(handle:{fd:number})=>fs.closeSync(handle.fd),stat:async(fd:number)=>fs.fstatSync(fd),lstat:fs.promises.lstat,
    fsync:async(fd:number)=>fs.fsyncSync(fd),
    copyFile:async(from:number|string,to:number|string)=>fs.writeFileSync(to,fs.readFileSync(from))
  };
  const out={} as Receivers;
  const api={} as Gallery;
  const kit:Record<string,object>={
    '@kit.CoreFileKit':{fileIo,fileUri:{FileUri:class {constructor(private uri:string){}get path(){return this.uri.slice(7);}},
      getUriFromPath:(path:string)=>'file://'+path}},
    '@kit.BasicServicesKit':{pasteboard:{ShareOption:{LOCALDEVICE:'local'}}},
    '@kit.MediaLibraryKit':{photoAccessHelper:{PhotoType:{IMAGE:1},getPhotoAccessHelper:()=>album}},
    '../../ShareDevice':{imageOutputPort:()=>album},'../../../core/pang/chat/chatImage':photos
  };
  function load(id:string){assert.ok(kit[id],id);return kit[id];}
  receivers(out,load);
  const album=new out.SampleAlbum(filesDir);
  adapter(api,load);
  return {filesDir,api,clipboard:new out.SampleClipboard()};
}
test('probe copy handles refusal and retry and accepts only the local three-line report',async t=>{
  const {clipboard}=setup(t);
  const data=(text:string,mode='local')=>({getPrimaryText:()=>text,getProperty:()=>({shareOption:mode})});
  const report='系统离线识别\n连不上\nHarmonyOS API 26';
  await assert.rejects(clipboard.setData(data(report,'remote')),/invalid local/);
  await assert.rejects(clipboard.setData(data(report+'\nextra')),/invalid local/);
  await assert.rejects(clipboard.setData(data('first\nsecond\nHarmonyOS')),/invalid local/);
  await assert.rejects(clipboard.setData(data(report)),/clipboard unavailable/);
  await clipboard.setData(data(report));
  const screen=fs.readFileSync('entry/src/main/ets/ui/pang/media/SpeechSystemProbe.ets','utf8');
  assert.equal(screen.match(/pang_speech_probe_copy_failed/g)?.length,2);
  assert.ok(!screen.includes('eta_diagnostics_copy_failed'));
  for(const [locale,value] of [['base','复制失败，请重试'],['en_US','Copy failed. Please try again.'],['zh_Hant','複製失敗，請重試']]){
    const rows=JSON.parse(fs.readFileSync('entry/src/main/resources/'+locale+'/element/pang_probe49_string.json','utf8')).string;
    assert.equal(rows.find((row:{name:string})=>row.name==='pang_speech_probe_copy_failed').value,value);
  }
});
test('a real local generated PNG reaches both isolated receivers after cancellation and retry',async t=>{
  const {filesDir,api}=setup(t),context={filesDir};
  const path=join(filesDir,'generated-images','example.png'),uri='file://'+path;
  const saved=join(filesDir,'pang-trial-saved.png'),shared=join(filesDir,'pang-trial-shared.png');
  const event=()=>fs.readFileSync(join(filesDir,'pang-trial-image-event'),'utf8');
  const image=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64');
  fs.mkdirSync(join(filesDir,'generated-images'));
  assert.equal(await api.saveGenerated(context,[uri]),0);
  assert.equal(fs.existsSync(saved),false);
  fs.writeFileSync(path,image);
  assert.equal(await api.saveGenerated(context,[uri]),-1);
  assert.equal(event(),'cancelled');assert.equal(fs.existsSync(saved),false);
  assert.equal(await api.saveGenerated(context,[uri]),1);
  assert.equal(event(),'saved');assert.deepEqual(fs.readFileSync(saved),image);
  await assert.rejects(api.shareGenerated(context,uri),/share unavailable/);
  assert.equal(event(),'refused');assert.equal(fs.existsSync(shared),false);
  await api.shareGenerated(context,uri);
  assert.equal(event(),'shared');
  for(const full of [path,saved,shared])assert.deepEqual(fs.readFileSync(full),image);
  await assert.rejects(api.saveGenerated(context,[uri]),/duplicate output/);
  await assert.rejects(api.shareGenerated(context,uri),/duplicate share/);
  for(const full of [path,saved,shared])assert.deepEqual(fs.readFileSync(full),image);
});
