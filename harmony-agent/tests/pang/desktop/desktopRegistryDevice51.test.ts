// DesktopBridge.kt sessions cache @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import type {DesktopRegistryPort} from '../../../entry/src/main/ets/core/pang/desktop/desktopRegistry';

function storage(){
 const state={root:'/private/test',stage:'',bytes:Buffer.alloc(0),closed:0,synced:0,events:[] as string[]};
 const files=new Map<string,string>();
 const final=state.root+'/desktop-sessions.json',temporary=final+'.tmp';
 const fs={
  OpenMode:{CREATE:1,WRITE_ONLY:2,TRUNC:4,NOFOLLOW:8},
  readText(path:string){
   state.events.push('read');
   if(state.stage==='read')throw null;
   if(state.stage==='empty')return Promise.resolve(undefined);
   if(state.stage==='deny')return Promise.reject({code:201});
   if(!files.has(path))throw {code:13900002};
   return Promise.resolve(files.get(path));
  },
  async unlink(path:string){
   state.events.push('delete');
   if(state.stage==='unlink'&&path===final)throw undefined;
   if(!files.delete(path))throw {code:13900002};
  },
  open(path:string,mode:number){
   state.events.push('open');if(state.stage==='open')throw {code:201};
   assert.equal(path,temporary);assert.equal(mode,15);files.set(path,'');state.bytes=Buffer.alloc(0);
   return Promise.resolve({fd:11});
  },
  async write(fd:number,chunk:ArrayBuffer){
   assert.equal(fd,11);
   if(state.stage==='short')return 0;
   if(state.stage==='overflow')return chunk.byteLength+1;
   if(state.stage==='write')throw null;
   const part=Buffer.from(chunk).subarray(0,3);
   state.bytes=Buffer.concat([state.bytes,part]);files.set(temporary,state.bytes.toString('utf8'));
   return part.length;
  },
  async fsync(fd:number){assert.equal(fd,11);if(state.stage==='sync')throw undefined;state.synced++;},
  async close(file:{fd:number}){assert.equal(file.fd,11);state.closed++;if(state.stage==='close')throw Error();},
  async rename(from:string,to:string){
   if(state.stage==='rename')throw Error();
   assert.equal(from,temporary);assert.equal(to,final);
   files.set(to,files.get(from)!);files.delete(from);
  }
 };
 const js=transpileModule(readFileSync('entry/src/main/ets/platform/DesktopRegistryDevice.ets','utf8'),
   {compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
 const modules:Record<string,object>={'@kit.CoreFileKit':{fileIo:fs},'./Utf8':{utf8Bytes:(value:string)=>Buffer.from(value)}};
 const target={} as { DesktopRegistryDevice:new(context:object)=>DesktopRegistryPort };
 runInNewContext(js,{exports:target,require:(id:string)=>{assert.ok(Object.hasOwn(modules,id),id);return modules[id];},Error});
 const registry=new target.DesktopRegistryDevice({get cacheDir(){return state.root;}});
 return {registry,files,state,final,temporary};
}

test('desktop registry first use, empty directory, denied read, synchronous and asynchronous failures are distinct',async()=>{
 const {registry,state}=storage();
 for(const invalid of ['', '/', 'relative']){
  state.root=invalid;
  await assert.rejects(registry.read());await assert.rejects(registry.write('x'));await assert.rejects(registry.clear());
 }
 assert.deepEqual(state.events,[]);
 state.root='/private/test';assert.equal(await registry.read(),'');await registry.clear();
 for(const invalid of ['read','deny','empty']){
   state.stage=invalid;await assert.rejects(registry.read(),/cache/);
   state.stage='';assert.equal(await registry.read(),'');
 }
});

test('desktop registry only replaces complete UTF-8 snapshots, reports partial operations, and clears interrupted writes',async()=>{
 const {registry,state,files,final,temporary}=storage();
 await assert.rejects(registry.write(''),/cache/);assert.equal(files.size,0);
 await registry.write('一号工作区 🌙');
 assert.equal(await registry.read(),'一号工作区 🌙');assert.equal(state.synced,1);
 for(const stage of ['open','short','overflow','write','sync','close','rename']){
   state.stage=stage;const closed=state.closed;
   await assert.rejects(registry.write('二号工作区'),/cache/);
   assert.equal(state.closed,closed+(stage==='open'?0:1));
   assert.equal(await registry.read(),'一号工作区 🌙');assert.ok(!files.has(temporary));
 }
 state.stage='';await registry.write('二号工作区');assert.equal(await registry.read(),'二号工作区');
 files.set(temporary,'incomplete');state.stage='unlink';await assert.rejects(registry.clear(),/cache/);
 assert.ok(files.has(final)&&!files.has(temporary));
 state.stage='';await registry.clear();assert.equal(files.size,0);assert.equal(await registry.read(),'');
});
