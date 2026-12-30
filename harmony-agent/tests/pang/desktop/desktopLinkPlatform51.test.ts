// Execute the production DesktopLink.ets empty/error handling against a stand-in
// for the OS database. No device data, credentials, pairing or network access.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import type { DesktopPorts } from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';

function fixture(){
 const asset={Tag:{ALIAS:1,RETURN_TYPE:2,SECRET:3},ReturnType:{ALL:1},
   query:async():Promise<unknown>=>[],remove:async():Promise<void>=>{}};
 const ports:Record<string,unknown>={
   './Utf8':{utf8Bytes:()=>new Uint8Array()},'@kit.AssetStoreKit':{asset},
   '@kit.ArkTS':{},'@kit.DeviceCertificateKit':{},'@kit.CryptoArchitectureKit':{},'@kit.NetworkKit':{},
   '../core/pang/desktop/desktopClient':{DesktopClient:class{constructor(public io:DesktopPorts){}}}
 };
 const source=readFileSync(new URL('../../../entry/src/main/ets/platform/DesktopLink.ets',import.meta.url),'utf8');
 const code=transpileModule(source,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
 const target={};
 runInNewContext(code,{exports:target,require:(name:string)=>{assert.ok(Object.hasOwn(ports,name));return ports[name];},Error,Uint8Array});
 const {io}=(target as {createDesktopClient:()=>{io:DesktopPorts}}).createDesktopClient();
 return {asset,io};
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
