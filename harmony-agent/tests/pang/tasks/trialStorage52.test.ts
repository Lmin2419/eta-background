// DeviceModeScreensTest.kt @ bc970716, Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Use real temporary files and emulate the OpenHarmony module interface only.
import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { runInNewContext } from 'node:vm';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { cleanupOwned, cleanupSize, transferExpiry } from '../../../entry/src/main/ets/core/pang/tasks/taskStorage';

interface TrialStorage {
  start(context:{filesDir:string;cacheDir:string},want:{parameters:Record<string,string>}):void;
  read(kind:string):string[]|undefined;
  clear(kind:string):void;
}
function sample():TrialStorage{
  const api={
    OpenMode:{READ_WRITE:fs.constants.O_RDWR,CREATE:fs.constants.O_CREAT,NOFOLLOW:fs.constants.O_NOFOLLOW},
    accessSync:fs.existsSync, mkdirSync:fs.mkdirSync, statSync:fs.statSync, unlinkSync:fs.unlinkSync,
    openSync:(path:string,mode:number)=>({fd:fs.openSync(path,mode)}),
    writeSync:(fd:number,data:ArrayBuffer)=>fs.writeSync(fd,new Uint8Array(data)),
    fsyncSync:fs.fsyncSync, closeSync:(file:{fd:number})=>fs.closeSync(file.fd),
    utimes:(path:string,mtime:number)=>fs.utimesSync(path,new Date(),new Date(mtime)),
    readTextSync:(path:string)=>fs.readFileSync(path,'utf8')
  };
  const ports:Record<string,unknown>={
    '@kit.CoreFileKit':{fileIo:api},
    '@kit.ArkTS':{util:{TextEncoder:class {encodeInto(text:string){return new TextEncoder().encode(text);}},
      Base64Helper:class {decodeSync(text:string){return Uint8Array.from(Buffer.from(text,'base64'));}}}}
  };
  const file=new URL('../../../scripts/pang-ci/native/overlay/TrialTaskStorage.ets',import.meta.url);
  const js=transpileModule(fs.readFileSync(file,'utf8'),{compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
  const exp={};
  runInNewContext(js,{exports:exp,require:(id:string)=>{assert.ok(Object.hasOwn(ports,id));return ports[id];}});
  return (exp as {TrialTaskStorage:TrialStorage}).TrialTaskStorage;
}
test('cleanup trial writes real application-owned samples only once, reopens the remaining bytes and leaves no production seed',()=>{
  const root=fs.mkdtempSync(join(tmpdir(),'storage52-'));
  try{
    const context={filesDir:join(root,'files'),cacheDir:join(root,'cache')};
    fs.mkdirSync(context.filesDir);fs.mkdirSync(context.cacheDir);
    const first=sample();
    first.start(context,{parameters:{}});
    assert.equal(first.read('logs'),undefined);
    assert.deepEqual(fs.readdirSync(context.filesDir),[]);
    first.start(context,{parameters:{pangSeed:'taskStorage'}});
    const sizes:number[]=[];
    for(const dir of ['evidence','long-images','generated-images']){
      const path=join(dir==='long-images'?context.cacheDir:context.filesDir,dir);
      const names=fs.readdirSync(path);
      assert.equal(names.length,sizes.length+1);
      let bytes=0;
      for(const name of names){
        assert.ok(cleanupOwned(dir==='evidence'?'evidence':dir==='long-images'?'share':'generated',name));
        const file=join(path,name);
        const stat=fs.statSync(file);
        if(dir==='long-images')assert.ok(Date.now()-stat.mtimeMs>transferExpiry);
        if(dir!=='evidence'){
          const data=fs.readFileSync(file);
          assert.equal(data.readUInt32BE(0),0x89504e47);
          assert.equal(data.subarray(data.length-8,data.length-4).toString(),'IEND');
        }
        bytes+=stat.size;
      }
      sizes.push(bytes);
    }
    for(const kind of ['logs','crashes']){
      const rows=first.read(kind)!;
      assert.equal(rows.length,sizes.length+1);
      const bytes=fs.statSync(join(context.filesDir,'pang-trial-'+kind+'.json')).size;
      assert.equal(Buffer.byteLength(JSON.stringify(rows)),bytes);
      sizes.push(bytes);
    }
    assert.deepEqual(sizes,[256,307456,614656,921856,1229056]);
    assert.deepEqual(sizes.map(cleanupSize),['256 B','307 kB','615 kB','0.92 MB','1.2 MB']);
    assert.equal(cleanupSize(sizes.reduce((a,b)=>a+b,0)),'3.1 MB');
    first.clear('crashes');
    const reopened=sample();
    reopened.start(context,{parameters:{pangSeed:'no',pangTaskRead:'storage'}});
    assert.equal(reopened.read('crashes')?.length,0);
    assert.equal(reopened.read('logs')?.length,4);
    assert.equal(fs.readdirSync(join(context.cacheDir,'long-images')).length,2);
    assert.throws(()=>reopened.clear('../not-a-record'));
  }finally{fs.rmSync(root,{recursive:true,force:true});}
});
