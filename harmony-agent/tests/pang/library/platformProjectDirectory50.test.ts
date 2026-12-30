// Exercise the actual ArkTS adapter at the system API boundary.
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import * as projects from '../../../entry/src/main/ets/core/pang/library/projectDirectory';

const code=transpileModule(readFileSync('entry/src/main/ets/platform/ProjectDirectories.ets','utf8'),
  {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
const uri='file://docs/Projects/Garden';

function adapter(){
  const calls:string[]=[];
  const observed:string[]=[];
  const state={rejectPermission:false,rejection:undefined as unknown,selection:[uri],granted:[false],deny:false,cancel:false,failOpen:false,failRead:false,size:undefined as number|undefined,reported:undefined as number|undefined,guide:''};
  const fs={
    OpenMode:{READ_ONLY:1,NOFOLLOW:2},
    async lstat(path:string){
      assert.ok(path===uri||path===uri+'/AGENTS.md');
      return {isDirectory:()=>path===uri,isSymbolicLink:()=>false,isFile:()=>path!==uri,ino:11};
    },
    async open(path:string,flags:number){assert.equal(path,uri+'/AGENTS.md');assert.equal(flags,3);calls.push('open');return {fd:9};},
    async stat(){return {isFile:()=>true,ino:11,size:state.size??Buffer.byteLength(state.guide)};},
    async read(_fd:number,buffer:ArrayBuffer){
      if(state.failRead)return 0;
      if(state.reported!==undefined)return state.reported;
      new Uint8Array(buffer).set(Buffer.from(state.guide));return buffer.byteLength;
    },
    async close(){calls.push('close');}
  };
  const fileShare={
    OperationMode:{READ_MODE:1},
    async checkPersistentPermission(policies:{uri:string;operationMode:number}[]){
      assert.equal(policies.length,1);assert.equal(policies[0].uri,uri);assert.equal(policies[0].operationMode,1);
      calls.push('check');if(state.rejectPermission)throw state.rejection;return state.granted;
    },
    async persistPermission(){calls.push('persist');if(state.deny)throw Error(uri);state.granted=[true];},
    async activatePermission(){calls.push('activate');if(state.failOpen)throw Error(uri);},
    async deactivatePermission(){calls.push('deactivate');},
    async revokePermission(){calls.push('revoke');state.granted=[false];}
  };
  const modules:Record<string,object>={
    '@kit.CoreFileKit':{fileIo:fs,fileShare,picker:{
      DocumentSelectMode:{FOLDER:42},
      DocumentViewPicker:class {
        async select(options:{maxSelectNumber:number;selectMode:number}){
          calls.push('choose');assert.equal(options.maxSelectNumber,1);assert.equal(options.selectMode,42);
          if(state.cancel)throw Error(uri);
          return state.selection;
        }
      }
    }},
    '@kit.ArkTS':{util:{TextDecoder:{create:()=>({decodeToString:(bytes:Uint8Array)=>new TextDecoder().decode(bytes)})}}},
    '../core/pang/library/projectDirectory':projects
  };
  const target={} as {ProjectDirectories:new(context:object,diagnostics:object)=>projects.ProjectDirectory};
  runInNewContext(code,{exports:target,require:(id:string)=>{assert.ok(Object.hasOwn(modules,id),id);return modules[id];}});
  const directory=new target.ProjectDirectories({}, {record(...args:string[]){observed.push(...args);}});
  return {directory,calls,state,observed};
}

test('Project folders start without grants. Empty selection and declined dialog leave no retained URI',async()=>{
  const {directory,calls,state,observed}=adapter();
  assert.deepEqual(calls,[]);
  state.selection=[];assert.equal(await directory.choose(),'');
  state.cancel=true;await assert.rejects(directory.choose(),/project picker/);
  await assert.rejects(directory.retain(uri),/project permission/);
  await assert.rejects(directory.load(''));
  assert.deepEqual(calls,['choose','choose','check']);
  assert.ok(!observed.join(' ').includes(uri));
});

test('The picker retains nothing until save. Reopening reads today’s guide without asking for a second grant',async()=>{
  const {directory,calls,state}=adapter();
  assert.equal(await directory.choose(),uri);assert.deepEqual(calls,['choose']);
  assert.equal(await directory.retain(uri),true);
  assert.equal(await directory.load(uri),null);
  state.guide='你好';assert.equal((await directory.load(uri))?.content,'你好');
  assert.deepEqual(calls,['choose','check','persist','activate','check','activate','open','close','check','activate','open','close']);
  state.granted=[false];await assert.rejects(directory.load(uri),/unavailable/);
  assert.equal(calls.at(-1),'check');
});

test('A denied, empty or failing policy response cannot silently authorize a retry',async()=>{
  for(const mode of ['denied','empty','activation']){
    const {directory,state,calls,observed}=adapter();
    await directory.choose();
    state.deny=mode==='denied';state.failOpen=mode==='activation';
    if(mode==='empty')state.granted=[];
    await assert.rejects(directory.retain(uri),/permission/);
    state.granted=[false];state.deny=false;state.failOpen=false;
    await assert.rejects(directory.retain(uri),/permission/);
    assert.equal(calls.filter(c=>c==='persist').length,mode==='empty'?0:1);
    assert.equal(calls.includes('revoke'),mode==='activation');
    assert.ok(!observed.join(' ').includes(uri));
  }
});

test('Unexpected end of a guide is a read failure. Never send a partial guide and always close it',async()=>{
  const {directory,state,calls}=adapter();
  state.granted=[true];state.guide='Incomplete';state.failRead=true;
  await assert.rejects(directory.load(uri),/unavailable/);
  assert.equal(calls.at(-1),'close');
});


test('A malformed single-folder grant response cannot be activated or replaced by a new grant',async()=>{
  for(const invalid of [[true,false],[false,true],[undefined],['true'],[1]]){
    const {directory,state,calls}=adapter();
    await directory.choose();
    state.granted=invalid as boolean[];
    await assert.rejects(directory.retain(uri),/permission/);
    await assert.rejects(directory.load(uri),/unavailable/);
    assert.deepEqual(calls,['choose','check','check']);
  }
});

test('Malformed guide lengths and read counts are errors, not an empty or partially readable project guide',async()=>{
  for(const field of ['size','reported'] as const){
    for(const value of [NaN,Infinity,-1,0.5,Number.MAX_SAFE_INTEGER+1]){
      const {directory,state,calls}=adapter();
      state.granted=[true];state.guide='Guide';state[field]=value;
      await assert.rejects(directory.load(uri),/unavailable/);
      assert.equal(calls.at(-1),'close');
    }
  }
});

test('A malformed result is distinct from dismissing the directory picker',async()=>{
  for(const selection of [['///'],[''],[uri,uri],['   ']]){
    const {directory,state,calls}=adapter();
    state.selection=selection;
    await assert.rejects(directory.choose(),/picker/);
    await assert.rejects(directory.retain(uri),/permission/);
    assert.deepEqual(calls,['choose','check']);
  }
});

test('a stale grant that rejects without an error object cannot block reselection or leak a folder in diagnostics',async()=>{
  for(const error of [undefined,null,{code:uri},{get code(){throw Error(uri);}}]){
    const {directory,state,calls,observed}=adapter();
    state.rejectPermission=true;
    state.rejection=error;
    assert.equal(await directory.choose(uri),uri);
    assert.deepEqual(calls,['check','choose']);
    await assert.rejects(directory.retain(uri),/project permission/);
    assert.deepEqual(calls,['check','choose','check']);
    await assert.rejects(directory.load(uri),/project guide unavailable/);
    assert.ok(!observed.join(' ').includes(uri));
    state.rejectPermission=false;
    await assert.rejects(directory.retain(uri),/project permission/);
    assert.ok(!calls.includes('persist'));
    assert.equal(await directory.choose(uri),uri);
    assert.equal(await directory.retain(uri),true);
  }
});
