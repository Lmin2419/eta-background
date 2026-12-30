// CharacterDetailScreen.kt and CharacterRepository.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import * as codec from '../../../entry/src/main/ets/core/pang/library/characterCodec';
import * as files from '../../../entry/src/main/ets/core/pang/library/characterFiles';
import * as names from '../../../entry/src/main/ets/core/pang/library/characterExport';
import * as backup from '../../../entry/src/main/ets/core/pang/data/backupImage';

class Encoding implements codec.CardEncoding{
 utf8=(value:string)=>new Uint8Array(Buffer.from(value));
 text=(value:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(value);
 base64=(value:Uint8Array)=>Buffer.from(value).toString('base64');
 decode64=(value:string)=>new Uint8Array(Buffer.from(value,'base64'));
}
const encoding=new Encoding();
const png=encoding.decode64('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4//8/AAX+Av4N70a4AAAAAElFTkSuQmCC');
const role={id:'fixture',name:'Nova',description:'First greeting',favorite:false};
const js=transpileModule(readFileSync('entry/src/main/ets/platform/CharacterExport.ets','utf8'),
 {compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
function fixture(){
 const events:string[]=[];
 const state={failure:'',data:png,pixels:true,name:'',content:new Uint8Array() as Uint8Array};
 const output=(name:string,data:Uint8Array)=>{
   events.push('save');state.name=name;state.content=data;
   if(state.failure==='denied')throw Error('private path');
   if(state.failure==='write')return Promise.reject(undefined);
   return Promise.resolve(state.failure!=='cancel');
 };
 const context={resourceManager:{getStringSync:()=>{
   events.push('fallback');if(state.failure==='resource')throw Error('resource service unavailable');
   return 'Role';
 }}};
 const map={release:async()=>{events.push('release map');}};
 const image={PixelMapFormat:{RGBA_8888:1},createPixelMap:async()=>map,createImageSource:()=>{
   events.push('source');return {
    getImageInfo:async()=>({size:{width:state.failure==='empty'?0:8,height:6}}),
    createPixelMap:async()=>{if(state.failure==='map')throw null;return map;},
    release:async()=>{events.push('release source');}
   };
 }};
 class Canvas{
   fillRect(){}fillText(){}
   getImageData(){
     const data=new Uint8Array(512*512*4);
     if(state.pixels)data[0]=255;
     return {width:512,height:512,data};
   }
 }
 const modules:Record<string,unknown>={
   '@kit.ImageKit':{image},'@kit.ArkUI':{LengthMetricsUnit:{PX:1}},
   './DataFiles':{saveBinary:(_:unknown,n:string,data:Uint8Array)=>output(n,data),
    saveData:(_:unknown,n:string,data:string)=>output(n,encoding.utf8(data))},
   './CharacterFiles':{readCardBytes:async()=>{events.push('read');if(state.failure==='read')throw undefined;return state.data;},
    NativeCardEncoding:Encoding},
   './OfflineQrImage':{qrPng:async()=>{if(state.failure==='pack')throw Error('pack');return png;}},
   '../core/pang/library/characterCodec':codec,'../core/pang/library/characterFiles':files,
   '../core/pang/library/characterExport':names,'../core/pang/data/backupImage':backup
 };
 const target={} as {saveCharacter:(context:object,record:object,format:string,uri:string)=>Promise<boolean>};
 runInNewContext(js,{exports:target,require:(id:string)=>{assert.ok(Object.hasOwn(modules,id),id);return modules[id];},
  OffscreenCanvasRenderingContext2D:Canvas,RenderingContextSettings:class{},$r:()=>({id:1})});
 return {events,state,save:(format='png',uri='',record:object=role)=>target.saveCharacter(context,record,format,uri)};
}

test('JSON export never reads an avatar or unused filename resource, cancellation and write failures allow retry',async()=>{
 const {events,state,save}=fixture();
 state.failure='resource';assert.equal(await save('json','unused'),true);
 assert.deepEqual(events,['save']);assert.equal(state.name,'Nova.json');
 assert.equal(codec.previewCharacter(state.content,encoding).name,'Nova');
 state.failure='cancel';assert.equal(await save('json','',{...role,name:'...'}),false);
 assert.equal(state.name,'Role.json');
 for(const error of ['denied','write']){state.failure=error;await assert.rejects(save('json'));}
 state.failure='';assert.equal(await save('json'),true);
});

test('PNG export round trips the first generated avatar and the original PNG, missing or blank pixels cannot write a file',async()=>{
 const {events,state,save}=fixture();
 state.pixels=false;await assert.rejects(save(),/CARD_INVALID_PNG/);
 await assert.rejects(save('png','',{...role,avatarKey:'missing'}),/CARD_INVALID_PNG/);
 assert.deepEqual(events,[]);
 state.pixels=true;assert.equal(await save(),true);
 assert.deepEqual(events,['release map','save']);
 assert.equal((await files.prepareCharacterFile(state.content,encoding,async()=>null)).card.name,'Nova');
 events.length=0;assert.equal(await save('png','fixture'),true);
 assert.deepEqual(events,['read','save']);assert.equal(state.name,'Nova.png');
 assert.equal((await files.prepareCharacterFile(state.content,encoding,async()=>null)).card.description,role.description);
});

test('file denial, empty image dimensions and decoder or encoder rejections close exactly the resources created',async()=>{
 const {events,state,save}=fixture();
 state.data=new Uint8Array([255,216,255]);
 for(const stage of ['read','empty','map','pack']){
   events.length=0;state.failure=stage;await assert.rejects(save('png','fixture'));
   assert.deepEqual(events,stage==='read'?['read']:stage==='pack'?
     ['read','source','release map','release source']:['read','source','release source']);
 }
 events.length=0;state.failure='';assert.equal(await save('png','fixture'),true);
 assert.deepEqual(events,['read','source','release map','release source','save']);
});
