// Run the shipping adapters with local files. Only the Harmony APIs are replaced.
import {test,type TestContext} from 'node:test';
import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import {join,basename} from 'node:path';
import {tmpdir} from 'node:os';
import {compileFunction} from 'node:vm';
import {createRequire} from 'node:module';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import type {WorkspaceBackend} from '../../../entry/src/main/ets/core/workspace';
import type {BackupInventoryResult} from '../../../entry/src/main/ets/core/import/backupInventory';

const modules=new Map<string,ReturnType<typeof compileFunction>>();
interface Store extends WorkspaceBackend {
  importFiles(context:object):Promise<string[]>;
  exportFile(context:object,name:string):Promise<boolean>;
}
function fixture(t:TestContext){
  const root=fs.mkdtempSync(join(tmpdir(),'pang-files-'));
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}));
  const uri='file://docs/Garden/doc.txt',pick=join(root,'picked'),target='file://docs/Garden/out.txt',out=join(root,'out');
  const faults={selection:[uri],destination:[target],unavailable:false,deny:false,stale:false,closed:false,
    count:undefined as number|undefined,write:undefined as number|undefined,change:false};
  const calls:string[]=[],handles=new Set<number>();
  let serial=0,stats=0;
  const fileIo={
    OpenMode:{CREATE:fs.constants.O_CREAT,READ_ONLY:0,WRITE_ONLY:fs.constants.O_WRONLY,TRUNC:fs.constants.O_TRUNC,
      NOFOLLOW:fs.constants.O_NOFOLLOW,NONBLOCK:fs.constants.O_NONBLOCK},
    accessSync:(p:string)=>{calls.push('access');if(faults.unavailable)throw Error('busy');return fs.existsSync(p);},
    mkdirSync:(p:string)=>fs.mkdirSync(p,{recursive:true}),listFileSync:(p:string)=>fs.readdirSync(p),
    statSync:(p:number|string)=>typeof p==='number'?fs.fstatSync(p):fs.statSync(p),
    readTextSync(p:string){if(!fs.statSync(p).size)throw Error('empty native decoder');return fs.readFileSync(p,'utf8');},
    openSync(p:string,flags:number){
      calls.push('open');
      if(!p.startsWith(root+'/')&&p!==uri&&p!==target)throw Error('not selected');
      const fd=fs.openSync(p===uri?pick:p===target?out:p,flags);handles.add(fd);return {fd};
    },
    async open(p:string,flags:number){return fileIo.openSync(p,flags);},
    closeSync({fd}:{fd:number}){fs.closeSync(fd);handles.delete(fd);calls.push('close');if(faults.closed)throw Error('close');},
    async close(file:{fd:number}){fileIo.closeSync(file);},
    writeSync:(fd:number,b:ArrayBuffer)=>faults.write??fs.writeSync(fd,Buffer.from(b)),
    copyFileSync(from:number,to:number){calls.push('copy');const data=fs.readFileSync(from);
      if(!data.length)throw Error('empty native copy');fs.writeFileSync(to,data);},
    async copyFile(from:number,to:number){fileIo.copyFileSync(from,to);},
    fsyncSync:fs.fsyncSync,renameSync:fs.renameSync,unlinkSync:fs.unlinkSync,
    async access(p:string){return fileIo.accessSync(p);},
    async listFile(p:string){return fileIo.listFileSync(p);},
    async mkdir(p:string){return fileIo.mkdirSync(p);},
    async readText(p:string){return fileIo.readTextSync(p);},
    async write(fd:number,bytes:ArrayBuffer){return fileIo.writeSync(fd,bytes);},
    async fsync(fd:number){fileIo.fsyncSync(fd);},
    async rename(from:string,to:string){fileIo.renameSync(from,to);},
    async unlink(p:string){fileIo.unlinkSync(p);},
    async moveFile(from:string,to:string,mode:number){
      assert.equal(mode,1);fs.linkSync(from,to);fs.unlinkSync(from);
    },
    async stat(fd:number|string){if(typeof fd==='string')return fs.statSync(fd);const s=fs.fstatSync(fd);stats++;return {size:s.size,isFile:()=>s.isFile(),ino:s.ino,
      mtime:s.mtimeMs+Number(faults.change&&stats>1)};},
    async read(fd:number,buffer:ArrayBuffer,{offset}:{offset:number}){
      const n=fs.readSync(fd,Buffer.from(buffer),0,buffer.byteLength,offset);
      if(faults.stale)current=false;
      return faults.count??n;
    }
  };
  const picker={DocumentSelectOptions:class {},DocumentViewPicker:class {
    async select(){calls.push('select');if(faults.deny)throw Error('denied');return faults.selection;}
    async save(){calls.push('save');if(faults.deny)throw Error('denied');return faults.destination;}
  }};
  const fileUri={FileUri:class{readonly name:string;constructor(p:string){this.name=basename(p);}},getUriFromPath:(p:string)=>'file://'+p};
  const util={generateRandomUUID:()=>String(++serial),TextEncoder:class{
    encodeInto(value:string){if(!value)throw Error('empty native encoder');return new TextEncoder().encode(value);}
  },TextDecoder:{create:()=>({decodeToString:(bytes:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(bytes)})}};
  const load=(name:string):unknown=>{
    const path=join(process.cwd(),'entry/src/main/ets/platform',name+'.ets');
    if(!modules.has(name)){
      const output=transpileModule(fs.readFileSync(path,'utf8'),{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}});
      modules.set(name,compileFunction(output.outputText,['exports','require'],{filename:path}));
    }
    const library=createRequire(path),exports={};
    modules.get(name)!(exports,(id:string)=>{
      if(id==='@kit.CoreFileKit')return {picker,fileIo,fileUri};
      if(id==='@kit.ArkTS')return {util};
      if(id==='./Utf8')return load('Utf8');
      if(id.startsWith('../core/'))return library(id+'.ts');
      throw Error('Unexpected dependency '+id);
    });
    return exports;
  };
  const {WorkspaceStore}=load('WorkspaceStore') as {WorkspaceStore:new(dir:string)=>Store};
  const {chooseLocalBackupInventory}=load('LocalBackupInventoryPicker') as {
    chooseLocalBackupInventory(ctx:object,active:()=>boolean):Promise<BackupInventoryResult|null>};
  let current=true;
  return {calls,handles,faults,pick,out,uri,target,store:()=>new WorkspaceStore(root),
    inspect:()=>chooseLocalBackupInventory({},()=>current),leave:()=>{current=false;}};
}

test('Opening the app needs no workspace or picker. First-use folder failure can be retried',async t=>{
  const f=fixture(t);f.faults.unavailable=true;
  const store=f.store();
  assert.deepEqual(f.calls,[]);
  await assert.rejects(store.list());
  f.faults.unavailable=false;
  assert.deepEqual(await store.list(),[]);
});

test('Empty text stays editable after save, import, export and reopening the private workspace',async t=>{
  const f=fixture(t),store=f.store();fs.writeFileSync(f.pick,'');
  await store.write('empty.txt','');
  assert.equal(await f.store().read('empty.txt'),'');
  assert.deepEqual(await store.importFiles({}),['doc.txt']);
  assert.equal(await f.store().read('doc.txt'),'');
  assert.equal(await store.exportFile({},'empty.txt'),true);
  assert.equal(fs.statSync(f.out).size,0);
  assert.equal(f.handles.size,0);
});

test('Malformed write counts never replace the working copy or leave an unfinished import',async t=>{
  const f=fixture(t),store=f.store();
  await store.write('edit.txt','original');
  for(const count of [NaN,Infinity,-1,0,0.5,12]){
    f.faults.write=count;
    await assert.rejects(store.write('edit.txt','new'));
    assert.equal(await store.read('edit.txt'),'original');
  }
  assert.equal(f.handles.size,0);
});

test('Cancelled and denied selections are distinct and do not replace saved workspace files',async t=>{
  const f=fixture(t),store=f.store();await store.write('edit.txt','keep');
  f.faults.selection=[];f.faults.destination=[];
  assert.deepEqual(await store.importFiles({}),[]);
  assert.equal(await store.exportFile({},'edit.txt'),false);
  f.faults.deny=true;
  await assert.rejects(store.importFiles({}));
  await assert.rejects(store.exportFile({},'edit.txt'));
  assert.equal(f.handles.size,0);
  assert.equal(await f.store().read('edit.txt'),'keep');
});

test('A blank or multi-file export result cannot open a destination or overwrite any content',async t=>{
  const f=fixture(t),store=f.store();await store.write('edit.txt','data');
  for(const selection of [[' '],[f.target,f.target]]){
    f.calls.length=0;f.faults.destination=selection;
    await assert.rejects(store.exportFile({},'edit.txt'));
    assert.equal(f.calls.filter(c=>c==='open').length,1);
    assert.equal(fs.existsSync(f.out),false);
  }
  assert.equal(f.handles.size,0);
});

test('A fresh selection can import and export ordinary text after a failed picker',async t=>{
  const f=fixture(t),store=f.store();fs.writeFileSync(f.pick,'新内容');
  f.faults.selection=['   '];await assert.rejects(store.importFiles({}));
  assert.ok(!f.calls.includes('open'));
  f.faults.selection=[f.uri];assert.deepEqual(await store.importFiles({}),['doc.txt']);
  assert.equal(await f.store().read('doc.txt'),'新内容');
  assert.equal(await store.exportFile({},'doc.txt'),true);
  assert.equal(fs.readFileSync(f.out,'utf8'),'新内容');
  assert.equal(f.handles.size,0);
});

test('Backup inventory neither opens a stale picker nor accepts a stale file header',async t=>{
  const stale=fixture(t);stale.leave();assert.equal(await stale.inspect(),null);assert.deepEqual(stale.calls,[]);
  for(const data of ['ETABACK!','PK\x03\x04']){
    const f=fixture(t);fs.writeFileSync(f.pick,data);f.faults.stale=true;
    assert.equal(await f.inspect(),null);
    assert.equal(f.handles.size,0);
  }
});

test('An invalid byte count or a changed file invalidates inventory even on a recognized header',async t=>{
  for(const kind of ['count','change']){
    const f=fixture(t);fs.writeFileSync(f.pick,'PK\x03\x04');
    if(kind==='count')f.faults.count=3.5;else f.faults.change=true;
    assert.equal((await f.inspect())?.status,'invalid');
    assert.equal(f.handles.size,0);
  }
});

test('Inventory distinguishes empty selection, denied access, empty files, metadata and a failed close',async t=>{
  const f=fixture(t);f.faults.selection=[];
  assert.equal(await f.inspect(),null);
  f.faults.deny=true;assert.equal((await f.inspect())?.status,'invalid');
  f.faults.deny=false;f.faults.selection=[f.uri];fs.writeFileSync(f.pick,'');
  assert.equal((await f.inspect())?.status,'invalid');
  fs.writeFileSync(f.pick,JSON.stringify({format:'eta-backup',schemaVersion:1,exportedAt:2}));
  assert.equal((await f.inspect())?.status,'metadata');
  f.faults.closed=true;
  assert.equal((await f.inspect())?.status,'invalid');
  assert.equal(f.handles.size,0);
});
