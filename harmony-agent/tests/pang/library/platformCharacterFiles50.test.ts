import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import { MAX_AVATAR_BYTES } from '../../../entry/src/main/ets/core/pang/data/backupImage';

type CharacterFiles={
  chooseCharacterFile:(context:object)=>Promise<Uint8Array|undefined>;
  CharacterPictures:new(context:object,shelf:object)=>{store:(id:string,png:Uint8Array)=>Promise<string>};
};
type OfflineQr={
  shareQrPng:(context:object,bitmap:object)=>Promise<void>;
};
function load<T>(file:string,modules:Record<string,object>):T{
  const code=transpileModule(readFileSync('entry/src/main/ets/platform/'+file+'.ets','utf8'),
    {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const target={};
  runInNewContext(code,{exports:target,require:(id:string)=>{assert.ok(Object.hasOwn(modules,id),id);return modules[id];}});
  return target as T;
}
const uri='file://docs/card.png';
const reject=()=>{throw Error('access denied');};
function adapter(){
  const calls:string[]=[];
  const state={selected:[uri],size:3,deny:false,empty:false,shortRead:false,shortWrite:false};
  const written:number[]=[];
  const modules={
    '@kit.CoreFileKit':{
      picker:{DocumentViewPicker:class {async select(){calls.push('select');if(state.deny)reject();return state.selected;}}},
      fileIo:{
        OpenMode:{READ_ONLY:1,WRITE_ONLY:2,CREATE:4,TRUNC:8,NOFOLLOW:16},
        async open(path:string){calls.push('open');assert.ok(path===uri||path.startsWith('/cache/'));return {fd:1};},
        async stat(){return {size:state.size};},
        async read(_fd:number,bytes:ArrayBuffer,{offset}:{offset:number}){
          if(state.shortRead)return 0;
          new Uint8Array(bytes)[0]=offset+1;return 1;
        },
        async write(_fd:number,chunk:ArrayBuffer){
          if(state.shortWrite)return 0;
          written.push(new Uint8Array(chunk)[0]);return 1;
        },
        async close(){calls.push('close');},
        async fsync(){calls.push('sync');},
        async unlink(){calls.push('unlink');}
      },
      fileUri:{getUriFromPath:(path:string)=>'file://'+path}
    },
    '@kit.AbilityKit':{wantConstant:{Flags:{FLAG_AUTH_READ_URI_PERMISSION:2}}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=>'a'}},
    '@kit.ImageKit':{image:{createImagePacker:()=>({
      async packToData(){return state.empty?new ArrayBuffer(0):Uint8Array.of(21,42).buffer;},
      async release(){calls.push('release');}
    })}},
    './Utf8':{},
    '../core/pang/data/backupImage':{MAX_AVATAR_BYTES}
  };
  const files=load<CharacterFiles>('CharacterFiles',modules);
  const qr=load<OfflineQr>('OfflineQrImage',modules);
  const context={cacheDir:'/cache',async startAbilityForResult(params:{uri:string;flags:number}){
    calls.push('share');assert.equal(params.flags,2);assert.equal(params.uri,'file:///cache/offline-qr-a.png');
    if(state.deny)reject();
  }};
  return {files,qr,state,calls,context,written};
}

test('Opening an import sheet has no side effects. A cancelled or denied picker never opens a file',async()=>{
  const {state,calls,files}=adapter();
  assert.deepEqual(calls,[]);
  state.selected=[];assert.equal(await files.chooseCharacterFile({}),undefined);
  state.deny=true;await assert.rejects(files.chooseCharacterFile({}),/access denied/);
  assert.deepEqual(calls,['select','select']);
});
test('Reject empty, malformed and truncated card input. A short read is retried, every handle is closed',async()=>{
  const {state,calls,files}=adapter();
  for(const size of [0,NaN,MAX_AVATAR_BYTES+1,1.5]){
    state.size=size;
    await assert.rejects(files.chooseCharacterFile({}),size>MAX_AVATAR_BYTES?/CARD_TOO_LARGE/:/CARD_INVALID_DATA/);
    assert.equal(calls.at(-1),'close');
  }
  state.size=3;state.shortRead=true;
  await assert.rejects(files.chooseCharacterFile({}),/CARD_INVALID_DATA/);
  state.shortRead=false;
  assert.deepEqual(Array.from((await files.chooseCharacterFile({}))!),[1,2,3]);
  assert.equal(calls.filter(c=>c==='close').length,6);
});
test('An empty QR encoder output is never shared. A denied share removes the temporary PNG after close',async()=>{
  const {qr,state,context,calls,written}=adapter();
  state.empty=true;await assert.rejects(qr.shareQrPng(context,{}),/QR/);
  assert.deepEqual(calls,['release']);
  state.empty=false;state.deny=true;
  await assert.rejects(qr.shareQrPng(context,{}),/access denied/);
  assert.deepEqual(written,[21,42]);
  assert.deepEqual(calls.slice(1),['release','open','sync','close','share','unlink']);
});
test('Failed cache write cannot expose an incomplete QR file to another app',async()=>{
  const {qr,state,context,calls}=adapter();
  state.shortWrite=true;
  await assert.rejects(qr.shareQrPng(context,{}),/QR/);
  assert.deepEqual(calls,['release','open','close','unlink']);
});

test('Avatar cache uses only the chosen bytes and deletes the temporary file on shelf failure',async()=>{
  const {files,context,calls,written}=adapter();
  const pictures=new files.CharacterPictures(context,{receive:reject});
  await assert.rejects(pictures.store('nova',new Uint8Array()),/CARD_INVALID_PNG/);
  assert.deepEqual(calls,[]);
  await assert.rejects(pictures.store('nova',Uint8Array.of(0,12,13,14,15).subarray(1,4)),/access denied/);
  assert.deepEqual(written,[12,13,14]);
  assert.deepEqual(calls,['open','sync','close','unlink']);
});

test('The physical device scenario supplies a real V3 link and a matching opening line',async()=>{
  const {previewCharacterLink}=await import('../../../entry/src/main/ets/core/pang/library/characterCodec');
  const scene=JSON.parse(readFileSync('tests/pang/library/library50-card-in-app.json','utf8'));
  const link=scene.steps.find((step:{type?:string})=>step.type?.startsWith('etax://character/')).type;
  const preview=previewCharacterLink(link,{
    utf8:value=>new Uint8Array(Buffer.from(value)),text:bytes=>new TextDecoder('utf-8',{fatal:true}).decode(bytes),
    base64:bytes=>Buffer.from(bytes).toString('base64'),decode64:value=>new Uint8Array(Buffer.from(value,'base64'))
  });
  assert.equal(preview.name,'Nova');
  assert.equal(JSON.parse(preview.cardJson).data.first_mes,'Welcome aboard.');
});
