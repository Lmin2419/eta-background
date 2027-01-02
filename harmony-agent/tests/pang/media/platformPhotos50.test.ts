import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import * as photos from '../../../entry/src/main/ets/core/pang/chat/chatImage';

function source(file:string){
  return transpileModule(readFileSync('entry/src/main/ets/platform/pang/media/'+file+'.ets','utf8'),
    {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
}
const generated=source('GeneratedGallery'),chat=source('ChatGallery');
const src='file:///sandbox/generated-images/page.png',second='file:///sandbox/generated-images/page2.png';
const dst='file://photos/first',other='file://photos/second';
function gallery(){
  const calls:string[]=[];
  const state={targets:[dst],deny:false,short:false,size:100,openedSize:undefined as number|undefined,emptyAfterStart:false,failCopy:false,releaseFailure:'',imageRelease:'',width:5};
  const modules:Record<string,object>={
    '@kit.CoreFileKit':{fileIo:{
      OpenMode:{READ_ONLY:1,NOFOLLOW:2,WRITE_ONLY:4,TRUNC:8},
      lstat:async()=>({isFile:()=>true,size:state.size}),
      async open(path:string){calls.push('open');return {fd:path};},
      async close(){calls.push('close');},async access(){return false;},
      async copyFile(){calls.push('copy');if(state.failCopy)throw Error('copy failed');},
      async fsync(){calls.push('sync');},
      async stat(path:string){return {size:state.emptyAfterStart?0:path===dst&&state.short?1:state.openedSize??state.size};}
    },fileUri:{FileUri:class {constructor(readonly uri:string){} get path(){return this.uri.slice(7);}},
      getUriFromPath:(path:string)=>'file://'+path}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=> 'ticket',Base64Helper:class {async decode(){return new Uint8Array();}}}},
    '@kit.ImageKit':{image:{createImageSource:()=>({getImageInfo:async()=>({mimeType:'image/png',size:{width:state.width,height:8}}),
      release:()=>{calls.push('release image');
        if(state.imageRelease==='sync')throw Error('closed');
        if(state.imageRelease==='async')return Promise.reject(Error('closed'));
        return Promise.resolve();
      }})}},
    '@kit.MediaLibraryKit':{photoAccessHelper:{PhotoType:{IMAGE:1},getPhotoAccessHelper:()=>({
      async showAssetsCreationDialog(){calls.push('consent');if(state.deny)throw Error('declined');return state.targets;},
      release(){
        calls.push('release gallery');
        if(state.releaseFailure==='sync')throw Error('gallery cleanup');
        if(state.releaseFailure==='async')return Promise.reject(Error('gallery cleanup'));
        return Promise.resolve();
      }
    })}},
    '../../ShareDevice':{imageOutputPort:()=>({share:async()=>{calls.push('share');}})},
    '../../../core/pang/chat/chatImage':photos
  };
  const p={} as {
    saveGenerated:(context:object,uris:string[])=>Promise<number>;
    shareGenerated:(context:object,uri:string)=>Promise<void>;
    saveChatPhoto:(context:object,uri:string)=>Promise<boolean>;
  };
  for(const code of [generated,chat])runInNewContext(code,{exports:p,require:(id:string)=>{
    assert.ok(Object.hasOwn(modules,id),id);return modules[id];
  }});
  const context={filesDir:'/sandbox',cacheDir:'/tmp'};
  return {state,calls,save:(uris:string[]=[src])=>p.saveGenerated(context,uris),share:()=>p.shareGenerated(context,src),
    single:(uri=src)=>p.saveChatPhoto(context,uri)};
}
test('Opening an image does not create or share files. Empty local images and data URLs do not open a consent dialog',async()=>{
  const {state,calls,save,share,single}=gallery();
  state.size=0;
  assert.equal(await save([]),0);assert.equal(await save(),0);
  await assert.rejects(share(),/Missing/);await assert.rejects(single(),/invalid/);
  await assert.rejects(single('data:image/png;base64,'),/invalid/);
  assert.deepEqual(calls,[]);
});
test('Empty and denied system dialogs are distinct outcomes and do not open destinations',async()=>{
  const {state,calls,save,single}=gallery();
  state.targets=[];assert.equal(await save(),-1);assert.equal(await single(),false);
  state.deny=true;await assert.rejects(save(),/declined/);await assert.rejects(single(),/declined/);
  assert.equal(calls.filter(x=>x==='release gallery').length,4);
  assert.ok(!calls.includes('open'));
});
test('Invalid picker results cannot overwrite a duplicate destination or cause a silent cancellation',async()=>{
  const {state,calls,save,single}=gallery();
  state.targets=[dst,dst];
  await assert.rejects(save([src,second]),/Unexpected/);await assert.rejects(single(),/Unexpected/);
  state.targets=[''];await assert.rejects(save(),/Unexpected/);await assert.rejects(single(),/Unexpected/);
  assert.ok(!calls.includes('open'));
});
test('A short copy counts only complete images. A disappearing source cannot count as a successful empty photo',async()=>{
  const {state,calls,save,single}=gallery();
  state.short=true;state.targets=[dst,other];assert.equal(await save([src,second]),1);
  state.short=false;state.targets=[dst];state.emptyAfterStart=true;
  await assert.rejects(single(),/incomplete/);assert.equal(await save(),0);
  state.emptyAfterStart=false;state.failCopy=true;
  await assert.rejects(single(),/copy failed/);assert.equal(await save(),0);
  state.failCopy=false;assert.equal(await single(),true);assert.equal(await save(),1);
  assert.equal(calls.filter(x=>x==='open').length,calls.filter(x=>x==='close').length);
});

test('A failure code returned instead of a photo URI never opens any destination, including a valid sibling',async()=>{
  for(const invalid of ['   ','-3006','-2004','-203','file://','  '+dst,src]){
    const {state,calls,save,single}=gallery();
    state.targets=[invalid];
    await assert.rejects(single(),/Unexpected/);
    await assert.rejects(save(),/Unexpected/);
    state.targets=[dst,invalid];
    await assert.rejects(save([src,second]),/Unexpected/);
    assert.ok(!calls.includes('open'));
    assert.equal(calls.filter(call=>call==='release gallery').length,3);
  }
});

test('A source emptied or replaced while the user considers permission leaves the destination untouched',async()=>{
  for(const newSize of [0,23,131]){
    const {state,calls,save,single}=gallery();
    state.openedSize=newSize;
    await assert.rejects(single(),/incomplete/);
    assert.equal(await save(),0);
    assert.deepEqual(calls.filter(call=>call==='open'||call==='close'||call==='copy'),['open','close','open','close']);
  }
});

test('a failed photo still permits a horizontal swipe back to an available neighbour, never a page past the edge',()=>{
  assert.equal(photos.adjacentPhoto(0,3,320,-80,7,0),1);
  assert.equal(photos.adjacentPhoto(1,3,320,80,7,0),0);
  assert.equal(photos.adjacentPhoto(1,3,720,-20,3,-780),2);
  assert.equal(photos.adjacentPhoto(2,3,720,-150,8,-780),undefined);
  assert.equal(photos.adjacentPhoto(0,3,320,120,20,0),undefined);
  assert.equal(photos.adjacentPhoto(1,3,320,55,20,0),undefined);
  assert.equal(photos.adjacentPhoto(1,3,320,80,180,0),undefined);
});

for(const failure of ['sync','async']){
  test('Album cleanup '+failure+' errors preserve written, cancelled and denied outcomes for single and batch pictures',async()=>{
    const {state,calls,save,single}=gallery();
    state.releaseFailure=failure;
    assert.equal(await save(),1);assert.equal(await single(),true);
    state.targets=[];assert.equal(await save(),-1);assert.equal(await single(),false);
    state.deny=true;await assert.rejects(save(),/declined/);await assert.rejects(single(),/declined/);
    assert.equal(calls.filter(call=>call==='release gallery').length,6);
    assert.equal(calls.filter(call=>call==='copy').length,2);
  });
}

test('unreadable image dimensions cannot request album access and source cleanup preserves a valid decision',async()=>{
 for(const failure of ['sync','async']){
   const {state,calls,single}=gallery();
   state.imageRelease=failure;state.width=0;
   await assert.rejects(single(),/bad image/);
   assert.deepEqual(calls,['release image']);
   state.width=5;state.targets=[];assert.equal(await single(),false);
   state.targets=[dst];assert.equal(await single(),true);
   assert.equal(calls.filter(x=>x==='consent').length,2);
   assert.equal(calls.filter(x=>x==='release image').length,3);
 }
});
