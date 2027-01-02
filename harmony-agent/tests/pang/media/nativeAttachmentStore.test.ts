// Run the platform adapter itself. The fixtures are SDK results and temporary
// streams only, never real photo grants, storage paths or user files.
import * as issues from '../../../entry/src/main/ets/core/pang/media/documentIssue';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import * as batch from '../../../entry/src/main/ets/core/pang/media/attachmentBatch';
import * as keys from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import * as attachments from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import type { OfficeCodec } from '../../../entry/src/main/ets/core/pang/media/officeReader';

const code = transpileModule(readFileSync('entry/src/main/ets/platform/pang/media/ChatAttachmentStore.ets','utf8'),
  {compilerOptions:{target: ScriptTarget.ES2022, module: ModuleKind.CommonJS}}).outputText;
const utf8Code=transpileModule(readFileSync('entry/src/main/ets/platform/Utf8.ets','utf8'),
  {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
const utf8={};
runInNewContext(utf8Code,{exports:utf8,require:(id:string)=>{
  assert.equal(id,'@kit.ArkTS');
  return {util:{TextEncoder:class {encodeInto(text:string){return text?new TextEncoder().encode(text):undefined;}}}};
}});
const uuid='aaaabbbb-cccc-dddd-eeee-ffffffffffff';
const fail=()=>{throw Error('file://private-fixture');};
function adapter(ports:Record<string,object>={},report:(stage:string)=>void=()=>{}){
  const modules:Record<string,object>={
    '@kit.ArkTS':{util:{generateRandomUUID:()=>uuid}}, '@kit.CameraKit':{}, '@kit.MediaLibraryKit':{},
    '@kit.ImageKit':{}, '@kit.BasicServicesKit':{}, '@kit.CoreFileKit':{}, '../../PdfDevice':{},
    '../../Utf8':utf8,
    '../../../core/pang/media/documentIssue':issues,
    '../../../core/pang/media/attachmentBatch':batch, '../../../core/pang/media/attachmentKeys':keys,
    '../../../core/pang/media/chatAttachments':attachments, '../../../core/pang/media/tableReader':{},
    '../../../core/pang/media/officeReader':{}, ...ports
  };
  const target={} as {
    ChatAttachmentStore:new(context:object,report:(stage:string)=>void)=>Required<attachments.AttachmentShelf>;
    DocumentCodec:new()=>OfficeCodec;
  };
  runInNewContext(code,{exports:target, require:(id:string)=>{
    assert.ok(Object.hasOwn(modules,id),id);
    return modules[id];
  }});
  return {shelf:new target.ChatAttachmentStore({filesDir:'private',cacheDir:'temporary',resourceManager:{getStringByNameSync:(key:string)=>key}},report),codec:new target.DocumentCodec()};
}
const stat=async()=>({size:3,isFile:()=>true});

test('a growing document cannot be published as the original prefix and its reader is closed',async()=>{
  let reads=0, closes=0;
  const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{
    OpenMode:{},stat,open:async()=>({fd:1}),read:async()=>++reads===1?3:1,close:async()=>{closes++;}
  }}});
  await assert.rejects(shelf.read('a',keys.attachmentKey(uuid,'fixture.txt'),0,80,0),{message:'附件不可用，请重新选择'});
  assert.equal(reads,2);
  assert.equal(closes,1);
});

test('short writes, a failed sync and failed private cleanup close both descriptors and surface no URI',async()=>{
  let opens=0, writes=0, reads=0, unlinks=0;
  const closed:number[]=[];
  const {shelf}=adapter({'@kit.CoreFileKit':{
    fileUri:{FileUri:class {name='fixture.txt';}},
    fileIo:{OpenMode:{},stat,access:async()=>true,open:async()=>({fd:++opens}),read:async()=>++reads===1?3:0,
      write:async(_fd:number,buffer:ArrayBuffer)=>{assert.equal(buffer.byteLength,3-writes);writes++;return 1;},
      fsync:async()=>fail(),close:async(file:{fd:number})=>{closed.push(file.fd);},unlink:async()=>{unlinks++;fail();}}
  }});
  await assert.rejects(shelf.receive('a',[{uri:'file://fixture',image:false}]),batch.AttachmentCleanupError);
  assert.equal(writes,3);
  assert.deepEqual(closed,[2,1]);
  assert.equal(unlinks,1);
});

test('empty JPEG output, bad dimensions and empty base64 never become a chat image; disposal errors keep good bytes',async()=>{
 for(const kind of ['empty','size','text','sync','async']){
  const released:string[]=[];
  const release=(name:string)=>()=>{
    released.push(name);
    if(kind==='sync')throw Error('source closed');
    if(kind==='async')return Promise.reject(Error('source closed'));
    return Promise.resolve();
  };
  const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{stat}},'@kit.ImageKit':{image:{
    createImageSource:()=>({
      getImageInfo:async()=>({size:{width:kind==='size'?-2:80,height:80}}),
      createPixelMap:async()=>({release:release('pixels')}),
      release:release('source')}),
    createImagePacker:()=>({packToData:async()=>new ArrayBuffer(kind==='empty'?0:3),release:release('packer')})
  }},'@kit.ArkTS':{util:{Base64Helper:class {async encodeToString(){return kind==='text'?'':'AQID';}}}}});
  const result=shelf.read('a',keys.attachmentKey(uuid,'fixture.jpg'),0,80,200);
  if(kind==='sync'||kind==='async')assert.equal((await result).image,'data:image/jpeg;base64,AQID');
  else await assert.rejects(result,{message:'附件不可用，请重新选择'});
  assert.deepEqual(released,kind==='size'?['source']:['packer','pixels','source']);
 }
});

test('the private copy is published only after exact reads, writes, sync and an image size check',async()=>{
  for(const kind of ['bad read','fraction','too much','bad write','short file','empty size','good']){
    let opened=0,reads=0,writes=0,removed=0,released=0,synced=0;
    const {shelf}=adapter({'@kit.CoreFileKit':{
      fileUri:{FileUri:class {name='image.jpg';}},
      fileIo:{OpenMode:{},stat:async(fd:number)=>({size:fd===2&&kind==='short file'?1:3,isFile:()=>true}),
        access:async()=>true,open:async()=>({fd:++opened}),
        read:async()=>++reads===1?(kind==='bad read'?-1:kind==='fraction'?1.5:kind==='too much'?4:3):0,
        write:async()=>{writes++;return kind==='bad write'?8:1;},fsync:async()=>{synced++;},
        close:async()=>{},unlink:async()=>{removed++;}}
    },'@kit.ImageKit':{image:{createImageSource:()=>({
      getImageInfo:async()=>({size:{width:kind==='empty size'?0:3,height:2}}),
      release(){released++;throw Error('release');}
    })}}});
    const result=shelf.receive('a',[{uri:'file://fixture',image:true}]);
    if(kind==='good'){
      const saved=await result;
      assert.equal(saved.length,1);assert.ok(keys.isChatImage(saved[0]));
      assert.equal(synced,1);assert.equal(removed,0);assert.equal(writes,3);
    }else{
      await assert.rejects(result,(error:Error)=>!!error.message&&!error.message.includes('file://fixture'));
      assert.equal(removed,1);
      if(['bad read','fraction','too much'].includes(kind))assert.equal(writes,0);
    }
    assert.equal(released,['empty size','good'].includes(kind)?1:0);
  }
});

test('an encoder exception releases the packer, pixels and source in that order',async()=>{
  const released:string[]=[];
  const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{stat}},'@kit.ImageKit':{image:{
    createImageSource:()=>({
      getImageInfo:async()=>({size:{width:80,height:80}}),
      createPixelMap:async()=>({release:async()=>released.push('pixels')}),
      release:async()=>released.push('source')}),
    createImagePacker:()=>({packToData:async()=>fail(),release:async()=>released.push('packer')})
  }}});
  await assert.rejects(shelf.read('a',keys.attachmentKey(uuid,'fixture.jpg'),0,80,200),{message:'附件不可用，请重新选择'});
  assert.deepEqual(released,['packer','pixels','source']);
});

test('cancelling portrait selection preserves the old picture while SDK errors stay private',async()=>{
  let choices=0;
  const {shelf}=adapter({'@kit.MediaLibraryKit':{photoAccessHelper:{
    PhotoSelectOptions:class {},PhotoViewMIMETypes:{IMAGE_TYPE:'image'},
    PhotoViewPicker:class {async select(options:{maxSelectNumber:number}){
      assert.equal(options.maxSelectNumber,1);
      if(++choices===1)return {photoUris:[]};
      return fail();
    }}
  }}});
  assert.equal(await shelf.portrait('a'),'');
  await assert.rejects(shelf.portrait('a'),{message:'图片选择失败，请重新选择'});
});

test('a ZIP view submits just its compressed member and ends every initialized stream',async()=>{
  let closed=0;
  const seen:number[][]=[];
  const {codec}=adapter({'@kit.BasicServicesKit':{zlib:{
    ReturnStatus:{OK:0,STREAM_END:1},CompressFlushMode:{FINISH:4},
    createZip:async()=>({
      inflateInit2:async()=>0,inflateEnd:async()=>{closed++;},
      // 真机上传进去的对象不会被改，解了多少只能从 getZStream 拿。
      getZStream:async()=>({totalIn:2,totalOut:3}),
      inflate:async(stream:{nextIn:ArrayBuffer})=>{
        seen.push([...new Uint8Array(stream.nextIn)]);
        if(seen.length===2)fail();
        return 1;
      }
    })
  }}});
  const view=new Uint8Array([0,1,2,3,4]).subarray(1,3);
  assert.equal((await codec.inflateRaw(view,3)).length,3);
  await assert.rejects(codec.inflateRaw(view,3),{message:'文档解压失败'});
  assert.deepEqual(seen,[[1,2],[1,2]]);
  assert.equal(closed,2);
});

test('folder import is opt-in, handles picker cancellation, denial and SDK failures without exposing paths',async()=>{
  let calls=0;
  const {shelf}=adapter({'@kit.CoreFileKit':{picker:{
    DocumentSelectMode:{FOLDER:1},DocumentSelectOptions:class {},
    DocumentViewPicker:class { async select(options:{selectMode:number,maxSelectNumber:number}){
      assert.equal(options.selectMode,1);assert.equal(options.maxSelectNumber,1);
      calls++;
      if(calls===1)return [];
      throw Object.assign(Error('file://docs/Private'),{code:calls===2?201:13900000});
    }}
  }}});
  assert.equal(calls,0);
  assert.equal((await shelf.selectPath('a',null)).length,0);
  await assert.rejects(shelf.selectPath('a',null),{message:'capability_import_denied'});
  await assert.rejects(shelf.selectPath('a',null),{message:'capability_import_failed'});
  assert.equal(calls,3);
});

test('an empty folder on first use creates one complete UTF-8 snapshot without reading file contents',async()=>{
  const opened:string[]=[],made:string[]=[];
  let written=new Uint8Array(0),synced=0,closed=0;
  const {shelf}=adapter({'@kit.CoreFileKit':{
    fileUri:{FileUri:class {name='空目录';}},
    picker:{
      DocumentSelectMode:{FOLDER:1},DocumentSelectOptions:class {},
      DocumentViewPicker:class {async select(){return ['file://docs/Empty'];}}
    },
    fileIo:{
      OpenMode:{},lstat:async()=>({isSymbolicLink:()=>false,isFile:()=>false,isDirectory:()=>true}),
      listFile:async()=>[],access:async()=>false,mkdir:async (path:string)=>{made.push(path);},
      open:async(path:string)=>{opened.push(path);return {fd:12};},
      write:async(_fd:number,buffer:ArrayBuffer)=>{written=new Uint8Array(buffer);return written.length;},
      stat:async()=>({size:written.length}),fsync:async()=>{synced++},close:async()=>{closed++}
    }
  }});
  const selected=await shelf.selectPath('a',null);
  assert.equal(selected.length,1);assert.ok(attachments.isFolderReference(selected[0]));
  assert.deepEqual(made,['private/chat-attachments/a']);
  assert.equal(opened.length,1);assert.match(opened[0],/^private\/chat-attachments\/a\//);
  assert.equal(synced,1);assert.equal(closed,1);
  assert.deepEqual(JSON.parse(new TextDecoder().decode(written)),{directory:'空目录',entries:[]});
});

test('an empty picker result cancels and a malformed result or refusal never creates a private copy',async()=>{
  for(const kind of ['image','file'] as const){
    const reports:string[]=[];
    let writes=0,calls=0;
    const pick=async()=>{
      ++calls;
      if(calls===1)return [];
      if(calls===2)throw Object.assign(Error('file://private-fixture'),{code:201});
      if(calls===3)return ['file://test/one.jpg',' '];
      if(calls===4)return undefined;
      throw null;
    };
    const {shelf}=adapter({
      '@kit.MediaLibraryKit':{photoAccessHelper:{
        PhotoSelectOptions:class {},PhotoViewMIMETypes:{IMAGE_TYPE:'image'},
        PhotoViewPicker:class {async select(){return {photoUris:await pick()};}}
      }},
      '@kit.CoreFileKit':{
        picker:{DocumentSelectOptions:class {},DocumentViewPicker:class {select=pick;}},
        fileIo:{access:()=>{writes++;return false;}}
      }
    },stage=>reports.push(stage));
    assert.equal(calls,0);assert.equal((await shelf.select('a',kind)).length,0);
    assert.deepEqual(reports,[]);
    await assert.rejects(shelf.select('a',kind),{message:'chat51_picker_denied'});
    for(let i=0;i<3;i++)await assert.rejects(shelf.select('a',kind),err=>
      err instanceof batch.AttachmentPickError && !err.message.includes('private'));
    assert.deepEqual(reports,['attachment.'+kind+'.denied',...Array(3).fill('attachment.'+kind+'.pick')]);
    assert.equal(writes,0);assert.equal(calls,5);
  }
});

test('a camera that fails or returns another target cannot leave behind a capture or publish it',async()=>{
  let calls=0,closed=0,deleted=0;
  const reports:string[]=[];
  const {shelf}=adapter({
    '@kit.CoreFileKit':{fileUri:{getUriFromPath:(p:string)=>'file://'+p},
      fileIo:{OpenMode:{},open:async()=>({fd:1}),close:async()=>{closed++;},
        access:async()=>true,unlink:async(p:string)=>{assert.match(p,/^temporary\//);deleted++;}}},
    '@kit.CameraKit':{camera:{CameraPosition:{CAMERA_POSITION_BACK:0}},
      cameraPicker:{PickerMediaType:{PHOTO:0},async pick(){
        if(++calls===1)return {resultCode:-1};
        if(calls===2)throw Object.assign(Error('internal'),{code:201});
        return {resultCode:0,resultUri:'file://test/other'};
      }}}
  },stage=>reports.push(stage));
  for(const message of ['attachment_camera_failed','chat51_picker_denied','attachment_camera_failed']){
    await assert.rejects(shelf.select('a','camera'),{message});
  }
  assert.equal(calls,3);assert.equal(closed,3);assert.equal(deleted,3);
  assert.deepEqual(reports,['attachment.camera.pick','attachment.camera.denied','attachment.camera.pick']);
});

test('missing workspace files or rejected system lookups never replace an existing attachment',async()=>{
  const stages:string[]=[];
  let calls=0;
  const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{
    lstat:async(path:string)=>{
      assert.equal(path,'private/workspace/missing51.md');
      if(++calls===1)throw Object.assign(Error('not found'),{code:13900002});
      throw null;
    }
  }}},stage=>stages.push(stage));
  await assert.rejects(shelf.selectPath('a','/workspace/missing51.md'),
    {message:'state_ui_the_path_does_not_exist_or_is_no_longer_accessib_a9776e'});
  await assert.rejects(shelf.selectPath('a','/workspace/missing51.md'),{message:'capability_import_failed'});
  assert.deepEqual(stages,['attachment.path.select','attachment.path.select']);
});
test('empty legacy files do not masquerade as saved opaque files or trigger the PDF decoder',async()=>{
  let opens=0;
  const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{stat:async()=>({size:0,isFile:()=>true})}},
    '../../PdfDevice':{pdfAttachment:async()=>{opens++;return {text:'',opaque:true};}}});
  for(const ext of ['pdf','bin','jpg','txt']){
    await assert.rejects(shelf.read('a',keys.attachmentKey(uuid,'fixture.'+ext),0,80,0),{reason:'invalid'});
  }
  assert.equal(opens,0);
});
test('oversize, missing and denied documents expose distinct safe outcomes without publishing paths',async()=>{
  const key=keys.attachmentKey(uuid,'fixture.pdf');
  const large=adapter({'@kit.CoreFileKit':{fileIo:{stat:async()=>({size:attachments.MAX_DOCUMENT_BYTES+1,isFile:()=>true})}}});
  await assert.rejects(large.shelf.read('a',key,0,80,-1),{reason:'large'});
  const denied=adapter({'@kit.CoreFileKit':{fileIo:{stat:fail}}});
  await assert.rejects(denied.shelf.read('a',key,0,80,-1),attachments.AttachmentUnavailableError);
  const deviceFailure=adapter({'@kit.CoreFileKit':{fileIo:{stat}},'../../PdfDevice':{pdfAttachment:fail}});
  await assert.rejects(deviceFailure.shelf.read('a',key,0,80,-1),{message:'附件不可用，请重新选择'});
});

test('the native boundary carries only reader-created reasons and never an arbitrary device message',async()=>{
  const key=keys.attachmentKey(uuid,'fixture.pdf');
  for(const reason of ['invalid','encrypted','large','unsafe','range'] as const){
    const known=new issues.DocumentIssue(reason);
    const reader=adapter({'@kit.CoreFileKit':{fileIo:{stat}},'../../PdfDevice':{pdfAttachment:()=>{throw known;}}});
    await assert.rejects(reader.shelf.read('a',key,0,80,-1),{reason,message:known.message});
  }
  const spoof=adapter({'@kit.CoreFileKit':{fileIo:{stat}},'../../PdfDevice':{
    pdfAttachment:()=>{throw {reason:'encrypted',message:'file://private-fixture'};}
  }});
  await assert.rejects(spoof.shelf.read('a',key,0,80,-1),{message:'附件不可用，请重新选择'});
});

test('permission loss after stat is an unavailable attachment, including read and close failure',async()=>{
  for(const phase of ['open','read','close']){
    let closed=0,reads=0;
    const deny=()=>{throw {code:13900012,message:'file://private-fixture'};};
    const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{stat,OpenMode:{},
      open:async()=>phase==='open'?deny():{fd:1},
      read:async()=>phase==='read'?deny():++reads===1?3:0,
      close:async()=>{closed++;if(phase==='close')deny();}
    }}});
    await assert.rejects(shelf.read('a',keys.attachmentKey(uuid,'fixture.txt'),0,80,0),(error:unknown)=>
      error instanceof attachments.AttachmentUnavailableError&&error.message==='附件不可用，请重新选择');
    assert.equal(closed,phase==='open'?0:1);
  }
});

test('legacy photo reads do not reuse a good neighbouring file after access is lost and retry the same photo',async()=>{
  const first=keys.attachmentKey(uuid,'first.png'),second=keys.attachmentKey('aaaabbbb-cccc-dddd-eeee-fffffffffff0','second.png');
  let missing=true;
  const {shelf}=adapter({'@kit.CoreFileKit':{
    fileUri:{getUriFromPath:(name:string)=>'file://'+name},
    fileIo:{stat:async(path:string)=>missing&&path.includes('fffffffffff0')?fail():stat()}
  }});
  const firstOpen=await shelf.read('a',first,0,80,-1);
  assert.ok(firstOpen.image?.includes('ffffffffffff'));
  await assert.rejects(shelf.read('a',second,0,80,-1),attachments.AttachmentUnavailableError);
  missing=false;
  const retry=await shelf.read('a',second,0,80,-1);
  assert.ok(retry.image?.includes('fffffffffff0'));
  assert.notEqual(retry.image,firstOpen.image);
  assert.equal((await shelf.read('a',first,0,80,-1)).image,firstOpen.image);
});

test('history file reference checks open permission without following links or reading file contents',async()=>{
  let linked=false,missing=false,closed=0,opened=0;
  const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{
    OpenMode:{READ_ONLY:1,NOFOLLOW:8},
    lstat:async()=>({isFile:()=>true,isSymbolicLink:()=>linked,size:0}),
    async open(path:string,mode:number){
      opened++;
      assert.equal(path,'private/chat-attachments/here/'+uuid+'.txt');assert.equal(mode,9);
      return {fd:7};
    },
    async stat(fd:number){assert.equal(fd,7);if(missing)fail();return {isFile:()=>true,size:0};},
    async close(file:{fd:number}){assert.equal(file.fd,7);closed++;}
  }}});
  const key=keys.attachmentKey(uuid,'empty.txt');
  assert.equal(await shelf.readable('here',key),true);
  missing=true;
  await assert.rejects(shelf.readable('here',key));
  linked=true;
  await assert.rejects(shelf.readable('here',key));
  assert.equal(opened,2);assert.equal(closed,2);
});

test('cancelled document intake closes a pending chunk without decoding or reporting a stale error',async()=>{
  for(const phase of ['before','during','failure']){
    let reads=0,closed=0,opens=0,active=phase!=='before';
    const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{stat,OpenMode:{},
      open:async()=>{opens++;return {fd:1};},
      read:async()=>{
        reads++;active=false;
        if(phase==='failure')throw Error('file://private-fixture');
        return 1;
      },
      close:async()=>{closed++;}
    }}});
    await assert.rejects(shelf.read('a',keys.attachmentKey(uuid,'fixture.txt'),0,80,0,{},()=>active),{message:'CANCELLED'});
    assert.equal(opens,phase==='before'?0:1);assert.equal(reads,opens);assert.equal(closed,opens);
  }
});
test('a malformed native chunk length never advances the document cursor or leaks a descriptor',async()=>{
  for(const length of [0,1.5,-1,4,NaN]){
    let reads=0,closed=0;
    const {shelf}=adapter({'@kit.CoreFileKit':{fileIo:{stat,OpenMode:{},
      open:async()=>({fd:1}),read:async()=>++reads===1?length:0,close:async()=>{closed++;}
    }}});
    await assert.rejects(shelf.read('a',keys.attachmentKey(uuid,'fixture.txt'),0,80,0),attachments.AttachmentUnavailableError);
    assert.equal(reads,1);assert.equal(closed,1);
  }
});
