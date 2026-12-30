// Execute the production DesktopLink.ets empty/error handling against a stand-in
// for the OS database. No device data, credentials, pairing or network access.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import type { DesktopPorts } from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';

function fixture(){
 let stored:Uint8Array|undefined;
 const buffers:Uint8Array[]=[];
 const asset={Tag:{ALIAS:1,RETURN_TYPE:2,SECRET:3,ACCESSIBILITY:4,SYNC_TYPE:5,CONFLICT_RESOLUTION:6},
   ReturnType:{ALL:1},Accessibility:{DEVICE_FIRST_UNLOCKED:1},SyncType:{NEVER:1},ConflictResolution:{OVERWRITE:1},
   add:async(record:Map<number,Uint8Array>):Promise<unknown>=>{stored=record.get(3)?.slice();return undefined;},
   query:async():Promise<unknown>=>stored?[new Map([[3,stored.slice()]])]:[],
   remove:async():Promise<unknown>=>{stored=undefined;return undefined;}};
 const ports:Record<string,unknown>={
   './Utf8':{utf8Bytes:(value:string)=>{const bytes=new TextEncoder().encode(value);buffers.push(bytes);return bytes;}},'@kit.AssetStoreKit':{asset},
   '@kit.ArkTS':{util:{TextDecoder:{create:()=>({decodeToString:(data:Uint8Array)=>new TextDecoder().decode(data)})}}},'@kit.DeviceCertificateKit':{},'@kit.CryptoArchitectureKit':{},'@kit.NetworkKit':{},
   '../core/pang/desktop/desktopClient':{DesktopClient:class{constructor(public io:DesktopPorts){}}}
 };
 const source=readFileSync(new URL('../../../entry/src/main/ets/platform/DesktopLink.ets',import.meta.url),'utf8');
 const code=transpileModule(source,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
 const target={};
 runInNewContext(code,{exports:target,require:(name:string)=>{assert.ok(Object.hasOwn(ports,name));return ports[name];},Error,Uint8Array});
 const {io}=(target as {createDesktopClient:()=>{io:DesktopPorts}}).createDesktopClient();
 return {asset,io,buffers};
}

test('only first use and the system not-found result are empty, refused or missing errors are retryable storage failures',async()=>{
 const {asset,io}=fixture();
 assert.equal(await io.read(),'');
 for(const cause of [undefined,null,{code:201,message:'private'},{code:24000001,message:'private'},Error('private')]){
   asset.query=async()=>{throw cause;};asset.remove=async()=>{throw cause;};
   await assert.rejects(io.read(),{name:'Error',message:'storage'});
   await assert.rejects(io.clear(),{name:'Error',message:'storage'});
 }
 asset.query=async()=>{throw {code:24000002};};asset.remove=async()=>{throw {code:24000002};};
 assert.equal(await io.read(),'');await io.clear();
 asset.query=async()=>[];asset.remove=async()=>{};
 assert.equal(await io.read(),'');await io.clear();
});

test('malformed OS results cannot silently erase the visible distinction between a damaged setup and a new installation',async()=>{
 const {asset,io}=fixture();
 for(const rows of [undefined,null,{},[null],[new Map()],[new Map([[asset.Tag.SECRET,new Uint8Array()]])]]){
   asset.query=async()=>rows;
   await assert.rejects(io.read(),{name:'Error',message:'storage'});
 }
});

test('missing system completion, denial and rejection preserve the last local sample until an acknowledged retry',async()=>{
 const {asset,io,buffers}=fixture();
 const {add,remove}=asset;
 for(const fail of [
   ...[undefined,null,false,0,{}, {then:1}].map(value=>()=>value),
   ()=>{throw {code:201,message:'not for display'};},
   ()=>Promise.reject(undefined),
   ()=>Promise.reject({code:201,message:'not for display'})
 ]){
   await io.save('sample-A');
   assert.equal(await io.read(),'sample-A');
   asset.add=fail as typeof add;
   await assert.rejects(io.save('sample-B'),{name:'Error',message:'storage'});
   const failedBuffer=buffers.at(-1)!;
   assert.equal(failedBuffer.length,8);
   assert.ok(failedBuffer.every(byte=>byte===0));
   assert.equal(await io.read(),'sample-A');
   asset.add=add;
   await io.save('sample-B');
   assert.ok(buffers.at(-1)!.every(byte=>byte===0));
   assert.equal(await io.read(),'sample-B');
   asset.remove=fail as typeof remove;
   await assert.rejects(io.clear(),{name:'Error',message:'storage'});
   assert.equal(await io.read(),'sample-B');
   asset.remove=remove;
   await io.clear();
   assert.equal(await io.read(),'');
 }
});
