import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { DatabaseSync } from 'node:sqlite';
import { createRequire } from 'node:module';
import { compileFunction } from 'node:vm';
import { fileURLToPath } from 'node:url';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { backupFailure } from '../../../entry/src/main/ets/core/pang/data/backupFailure';

// Run the production non-UI .ets adapters in Node. Only native handles and
// explicitly injected downstream dependencies are substituted. No real files,
// accounts, remote URIs or platform permissions are required for these faults.
type Adapter='Utf8'|'BackupStage'|'HarmonyBackup'|'RuntimeStorage';
const compiled=new Map<Adapter,ReturnType<typeof compileFunction>>();
function adapter<T>(name:Adapter,ports:Record<string,unknown>):T{
  const path=fileURLToPath(new URL('../../../entry/src/main/ets/platform/'+name+'.ets',import.meta.url));
  let execute=compiled.get(name);
  if(!execute){
    const source=transpileModule(readFileSync(path,'utf8'),{
      compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
    }).outputText;
    execute=compileFunction(source,['exports','require'],{filename:path});
    compiled.set(name,execute);
  }
  const output={},core=createRequire(path);
  execute(output,(id:string)=>{
    if(Object.hasOwn(ports,id))return ports[id];
    if(id.startsWith('../core/'))return core(id+'.ts');
    if(id==='./Utf8')return adapter('Utf8',{'@kit.ArkTS':ports['@kit.ArkTS']||{}}); // 装真正的那份，系统接口仍用这里的替身
    throw Error('Unexpected platform import '+id);
  });
  return output as T;
}
const context={cacheDir:'/cache',filesDir:'/files'};
const key=attachmentKey('12345678-1234-1234-1234-123456789abc','capture.heic');
interface ExportFile {image(owner:string,key:string,avatar:boolean):Promise<string>;close():Promise<void>;}
interface Media {stage(owner:string,key:string,text:string,avatar:boolean):Promise<boolean>;publish():Promise<void>;discard():Promise<void>;}
interface Stage {
  PrivateBackupExport:{create(context:object):Promise<ExportFile>};
  PrivateBackupMedia:new(context:object)=>Media;
}
function stage(failure:string){
  const release:string[]=[],removed:string[]=[],open=new Set<number>();
  let next=0,uuid=0,firstDelete=true;
  const fs={
    OpenMode:{},async open(){open.add(++next);return {fd:next};},
    async close(file:{fd:number}){assert.ok(open.delete(file.fd));},
    async fsync(){},async stat(){return {size:4,isFile:()=>true};},
    async access(){return true;},
    async unlink(path:string){
      removed.push(path);
      if(failure==='unlink'&&firstDelete){firstDelete=false;throw Error('busy');}
    },
    async read(){return 4;},async write(_fd:number,data:ArrayBuffer){return data.byteLength;}
  };
  const util={
    TextEncoder,generateRandomUUID:()=>String(++uuid),
    Base64Helper:class{
      async encodeToString(){return failure==='empty-encoding'?'':'unrecognized';}
      async decode(){
        if(failure==='empty-image')return new Uint8Array();
        if(failure==='subarray')return Uint8Array.of(7,1,2,3,4,8).subarray(1,5);
        return new Uint8Array(4);
      }
    }
  };
  const image={
    createImageSource(bytes:ArrayBuffer){
      if(failure==='subarray')assert.deepEqual(Array.from(new Uint8Array(bytes)),[1,2,3,4]);
      return {
      async getImageInfo(){if(failure==='invalid')throw Error('image');return {size:{width:failure==='bad-width'?-1:1,height:1}};},
      async createPixelMap(){
        if(failure==='decode')throw Error('decode');
        return {async release(){release.push('pixels');if(failure==='pixels')throw Error('pixels');}};
      },
      async release(){release.push('source');if(failure==='source')throw Error('source');}
    };},
    createImagePacker(){return {
      async packToData(){if(failure==='pack')throw Error('pack');return new ArrayBuffer(failure==='empty-png'?0:8);},
      async release(){release.push('packer');}
    };}
  };
  const api=adapter<Stage>('BackupStage',{'@kit.ArkTS':{util},'@kit.CoreFileKit':{fileIo:fs},'@kit.ImageKit':{image}});
  return {api,open,release,removed};
}
test('export releases every acquired pixel, packer, image source and file across decoder and cleanup failures',async()=>{
  for(const fault of ['decode','pixels','pack','source']){
    const f=stage(fault),file=await f.api.PrivateBackupExport.create(context);
    await assert.rejects(file.image('owner',key,false),e=>backupFailure(e)==='image');
    await file.close();
    assert.equal(f.open.size,0);
    assert.deepEqual(f.release,fault==='decode'?['packer','source']:['pixels','packer','source'],fault);
  }
});
test('a source cleanup failure cannot silently convert a valid staged image into an invalid image skip',async()=>{
  const f=stage('source'),files=new f.api.PrivateBackupMedia(context);
  await assert.rejects(files.stage('owner',key,'AAAA',false),e=>backupFailure(e)==='cleanup');
  assert.deepEqual(f.release,['source']);
  assert.equal(f.open.size,0);
});
test('a malformed image is still skipped and its source is released',async()=>{
  const f=stage('invalid'),files=new f.api.PrivateBackupMedia(context);
  assert.equal(await files.stage('owner',key,'AAAA',false),false);
  assert.deepEqual(f.release,['source']);
  assert.equal(f.open.size,0);
});
test('a short write retries only the remaining slice and impossible lengths abort a transfer',async()=>{
  const received:number[][]=[];
  let progress=2;
  const fs={async write(_fd:number,data:ArrayBuffer){
    received.push(Array.from(new Uint8Array(data)));
    return progress;
  }};
  const api=adapter<{appendBytes:(fd:number,bytes:Uint8Array)=>Promise<void>}>('BackupStage',{
    '@kit.ArkTS':{},'@kit.CoreFileKit':{fileIo:fs},'@kit.ImageKit':{}
  });
  const bytes=Uint8Array.of(9,1,2,3,4,8).subarray(1,5);
  await api.appendBytes(3,bytes);
  assert.deepEqual(received,[[1,2,3,4],[3,4]]);
  for(progress of [0,5])await assert.rejects(api.appendBytes(3,bytes),e=>backupFailure(e)==='write');
});
test('discard tries every staged image and retains only the unremoved path for a later retry',async()=>{
  const f=stage('unlink'),files=new f.api.PrivateBackupMedia(context);
  for(const owner of ['first','second'])assert.equal(await files.stage(owner,key,'AAAA',false),true);
  await assert.rejects(files.discard(),e=>backupFailure(e)==='cleanup');
  assert.deepEqual(f.removed,['/cache/1.tmp','/cache/2.tmp']);
  await files.discard();await files.discard();
  assert.deepEqual(f.removed,['/cache/1.tmp','/cache/2.tmp','/cache/1.tmp']);
  assert.equal(f.open.size,0);
});

interface BackupSession{
  choose():Promise<Uint8Array>;
  preview(prefix:Uint8Array,password:string,id:()=>string):Promise<{secrets:Map<string,string>}>;
}
function session(fault:string){
  const secrets=new Map([['example','test value']]),signature=new Uint8Array(9);
  let discards=0,stats=0,closes=0;
  const fs={
    OpenMode:{},async open(){return {fd:4};},
    async close(){if(++closes===(fault==='choose'?1:2)&&(fault==='close'||fault==='choose'))throw Error('close');},
    async stat(){
      if(++stats===3&&fault==='stat')throw Error('stat');
      return {size:fault==='bad-size'?NaN:10,mtime:(stats===3&&fault==='changed'||stats>1&&fault==='replaced')?2:1,
        ino:stats>1&&fault==='new-file'?999n:1n,mtimeNs:stats>1&&fault==='precise'?200n:100n,isFile:()=>true};
    }
  };
  const picker={DocumentSelectOptions:class{},DocumentViewPicker:class{async select(){
    if(fault==='denied')throw Error('file://docs/private/name');
    if(fault==='cancel')return [];
    if(fault==='no-file')return ['file://docs/'];
    if(fault==='blank')return ['file://docs/  '];
    return ['file://docs/example'];
  }}};
  const api=adapter<{HarmonyBackup:new(context:object,db:object)=>BackupSession}>('HarmonyBackup',{
    '@kit.ArkTS':{util:{TextDecoder:{create:()=>new TextDecoder()}}},
    '@kit.CoreFileKit':{picker,fileIo:fs},'@kit.CryptoArchitectureKit':{},
    './PangLocalRoles':{},'./ProfileStore':{AssetSecretStorage:class{}},
    './BackupStage':{
      readBackupSpan:async()=>signature,
      PrivateBackupJournal:{create:async()=>({})},
      PrivateBackupMedia:class{async discard(){discards++;}}
    },
    '../core/pang/data/streamingRestore':{readAndroidBackup:async()=>({secrets})}
  });
  return {port:new api.HarmonyBackup(context,{}),secrets,signature,counts:()=>[discards,closes]};
}
test('a file that could not be closed after selection cannot be previewed',async()=>{
  const f=session('choose');
  await assert.rejects(f.port.choose(),/close/);
  await assert.rejects(f.port.preview(f.signature,'',()=> 'id'),e=>backupFailure(e)==='changed');
  assert.deepEqual(f.counts(),[0,1]);
});
test('the importer relinquishes its plan only after final metadata and close both succeed',async()=>{
  for(const fault of ['changed','stat','close','']){
    const f=session(fault),prefix=await f.port.choose();
    const preview=f.port.preview(prefix,'',()=> 'id');
    if(fault){
      await assert.rejects(preview);
      assert.equal(f.secrets.size,0,fault);
      assert.deepEqual(f.counts(),[1,2]);
    }else{
      assert.equal((await preview).secrets.size,1);
      assert.deepEqual(f.counts(),[0,2]);
    }
  }
});

interface Database {read(key:string):Promise<string>;write(key:string,value:string):Promise<void>;}
interface Runtime {RuntimeDatabase:new(context:object)=>Database;DatabaseProfileStorage:new(db:Database,folder:string)=>{read():Promise<string>};}
test('failed schema setup closes its handle and a second open starts with a fresh connection',async()=>{
  let count=0,closed=0;
  const relationalStore={SecurityLevel:{S1:1},async getRdbStore(){
    const id=++count;
    return {
      async executeSql(){if(id===1)throw Error('schema');},
      async close(){closed++;},
      async querySql(){return {goToFirstRow:()=>false,close(){}};}
    };
  }};
  const api=adapter<Runtime>('RuntimeStorage',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{}});
  const db=new api.RuntimeDatabase(context);
  await assert.rejects(db.read('profiles'),/schema/);
  assert.equal(closed,1);
  assert.equal(await db.read('profiles'),'');
  assert.equal(count,2);assert.equal(closed,1);
});
test('old provider metadata above two megabytes is validated before a complete one-time migration',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'legacy-models-')),path=join(dir,'assistant.db');
  let sql=new DatabaseSync(path),raw='{"profiles":false}',reads=0,queries=0,cursorsClosed=0;
  const fileIo={access:async()=>true,statSync:()=>({size:Buffer.byteLength(raw)}),readText:async()=>{reads++;return raw;}};
  const relationalStore={SecurityLevel:{S1:1},async getRdbStore(){return {
    async executeSql(statement:string,args:string[]=[]){sql.prepare(statement).run(...args);},
    async createTransaction(){sql.exec('BEGIN');return {async execute(statement:string,args:(string|number)[]=[]){sql.prepare(statement).run(...args);},async commit(){sql.exec('COMMIT');},async rollback(){sql.exec('ROLLBACK');}};},
    async querySql(statement:string,args:(number|string)[]){
      queries++;
      const result=sql.prepare(statement).get(...args);
      const values=result?Object.values(result):[];
      return {goToFirstRow:()=>!!result,getString:(i:number)=>values[i],getLong:(i:number)=>values[i],
        close(){cursorsClosed++;}};
    }
  };}};
  const api=adapter<Runtime>('RuntimeStorage',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{fileIo}});
  const open=()=>new api.DatabaseProfileStorage(new api.RuntimeDatabase(context),context.filesDir);
  try{
    const storage=open();
    await assert.rejects(storage.read());
    assert.equal(sql.prepare('SELECT * FROM documents').get(),undefined);
    raw=JSON.stringify({selectedId:'a',profiles:[{id:'a',name:'a',model:'m',baseUrl:'https://example.invalid',screenshots:false,
      allowInsecureHttp:false,models:Array.from({length:2000},(_,i)=>'测试模型🚀'.repeat(100)+i)}]});
    assert.ok(Buffer.byteLength(raw)>2_000_000);
    assert.equal(await storage.read(),raw);
    assert.equal(sql.prepare("SELECT payload FROM documents WHERE id='profiles'").get()?.payload,raw);
    sql.close();sql=new DatabaseSync(path);
    assert.equal(await open().read(),raw);assert.equal(reads,2);
    assert.ok(queries>32);assert.equal(cursorsClosed,queries);
  }finally{sql.close();rmSync(dir,{recursive:true,force:true});}
});


test('an attachment name collision leaves the original intact and discards only its staged copy',async()=>{
  const f=stage('collision'),media=new f.api.PrivateBackupMedia(context);
  assert.equal(await media.stage('owner',key,'AAAA',false),true);
  await assert.rejects(media.publish(),e=>backupFailure(e)==='collision');
  await media.discard();
  assert.deepEqual(f.removed,['/cache/1.tmp']);
  assert.equal(f.open.size,0);
});
test('native file errors preserve quota and full storage signals and otherwise identify the failed direction',async()=>{
  const fail=async()=>{throw Object.assign(Error('/private/example'),{code});};
  const api=adapter<{readBackupSpan:(fd:number,offset:number,length:number)=>Promise<Uint8Array>,
    appendBytes:(fd:number,bytes:Uint8Array)=>Promise<void>}>('BackupStage',{
    '@kit.ArkTS':{},'@kit.CoreFileKit':{fileIo:{read:fail,write:fail}},'@kit.ImageKit':{}
  });
  let code:number|string;
  for(code of [13900025,13900041,'EDQUOT','ENOSPC',13900002]){
    const full=code!==13900002;
    await assert.rejects(api.readBackupSpan(3,0,2),e=>backupFailure(e)===(full?'space':'read'));
    await assert.rejects(api.appendBytes(3,Uint8Array.of(1)),e=>backupFailure(e)===(full?'space':'write'));
  }
});

test('staging failures retain quota or write diagnostics, close handles and keep unsuccessful images removable',async()=>{
  for(const fault of ['open','sync','stat','rename','quota','encode']){
    const removed:string[]=[],closed:number[]=[];
    const fail=()=>{throw Object.assign(Error('sensitive file location'),{code:fault==='quota'||fault==='encode'?13900025:13900002});};
    const fs={
      OpenMode:{},async open(){if(fault==='open')fail();return {fd:7};},
      async close(file:{fd:number}){closed.push(file.fd);},
      async write(_fd:number,data:ArrayBuffer){return data.byteLength;},
      async fsync(){if(fault==='sync'||fault==='quota')fail();},
      async stat(){if(fault==='stat')fail();return {size:4};},
      async access(path:string){return path.startsWith('/cache/')||path.endsWith('/owner');},
      async rename(){fail();},async unlink(path:string){removed.push(path);}
    };
    const util={generateRandomUUID:()=> 'temp',Base64Helper:class{async decode(){
      if(fault==='encode')fail();return new Uint8Array(4);
    }}};
    const image={createImageSource(){return {async getImageInfo(){return {size:{width:1,height:1}};},async release(){}};}};
    const api=adapter<Stage>('BackupStage',{'@kit.ArkTS':{util},'@kit.CoreFileKit':{fileIo:fs},'@kit.ImageKit':{image}});
    const files=new api.PrivateBackupMedia(context);
    const pending=files.stage('owner',key,'AAAA',false);
    if(fault==='rename')assert.equal(await pending,true);
    await assert.rejects(fault==='rename'?files.publish():pending,e=>backupFailure(e)===(['encode','quota'].includes(fault)?'space':'write'),fault);
    await files.discard();
    assert.deepEqual(closed,['open','encode'].includes(fault)?[]:[7]);
    assert.deepEqual(removed,['open','encode'].includes(fault)?[]:['/cache/temp.tmp']);
  }
});

test('a private spool closes its handle if unlink or decoder construction fails before first use',async()=>{
  for(const fault of ['unlink','decoder']){
    let closed=0;
    const fs={OpenMode:{},async open(){return {fd:2};},async close(){closed++;},
      async unlink(){if(fault==='unlink')throw Error('private cache location');}};
    const util={TextEncoder,generateRandomUUID:()=> 'spool',TextDecoder:{create(){throw Error('unavailable');}}};
    const api=adapter<{PrivateBackupJournal:{create(ctx:object):Promise<unknown>}}>('BackupStage',{
      '@kit.ArkTS':{util},'@kit.CoreFileKit':{fileIo:fs},'@kit.ImageKit':{}
    });
    await assert.rejects(api.PrivateBackupJournal.create(context),e=>backupFailure(e)===(fault==='unlink'?'cleanup':'write'));
    assert.equal(closed,1);
  }
});

test('native selection and final metadata errors are readable without exposing paths and always close acquired files',async()=>{
  for(const operation of ['open','stat','isFile','close']){
    let closed=0;
    const fail=()=>{throw Error('/private/selected-file');};
    const fs={OpenMode:{},async open(){if(operation==='open')fail();return {fd:5};},
      async stat(){if(operation==='stat')fail();return {size:9,isFile(){if(operation==='isFile')fail();return true;}};},
      async close(){closed++;if(operation==='close')fail();}
    };
    const picker={DocumentSelectOptions:class{},DocumentViewPicker:class{async select(){return ['file://docs/test'];}}};
    const api=adapter<{HarmonyBackup:new(context:object,db:object)=>BackupSession}>('HarmonyBackup',{
      '@kit.ArkTS':{},'@kit.CoreFileKit':{picker,fileIo:fs},'@kit.CryptoArchitectureKit':{},
      './PangLocalRoles':{},'./ProfileStore':{AssetSecretStorage:class{}},
      './BackupStage':{readBackupSpan:async()=>new Uint8Array(9)}
    });
    const session=new api.HarmonyBackup(context,{});
    await assert.rejects(session.choose(),e=>e instanceof Error&&!e.message.includes('/private/')&&
      backupFailure(e)===(operation==='close'?'cleanup':'read'));
    assert.equal(closed,operation==='open'?0:1);
    await assert.rejects(session.preview(new Uint8Array(9),'',()=> 'id'),e=>backupFailure(e)==='changed');
  }
});

test('export never clears preexisting or independently changed content and removes its own incomplete bytes',async()=>{
  for(const fault of ['nonempty','partial','space','flush','outside','truncate','ok']){
    const initial=fault==='nonempty'?[77]:[];
    const output=initial.slice(),closed:string[]=[];
    let truncated=0;
    const fs={
      OpenMode:{},async open(){return {fd:8};},async close(){closed.push('file');},
      async stat(){return {size:output.length,isFile:()=>true};},
      async write(_fd:number,data:ArrayBuffer){
        if(output.length)throw Object.assign(Error('write'),{code:fault==='space'?13900025:13900002});
        const take=['partial','space'].includes(fault)?2:data.byteLength;
        output.push(...new Uint8Array(data,0,take));return take;
      },
      async fsync(){
        if(fault==='outside')output.push(76);
        if(['flush','outside','truncate'].includes(fault))throw Error('flush');
      },
      async truncate(fd:number,len:number){
        assert.equal(fd,8);assert.equal(len,0);truncated++;
        if(fault==='truncate')throw Error('busy');output.length=0;
      }
    };
    const ports={'@kit.ArkTS':{},'@kit.CoreFileKit':{fileIo:fs},'@kit.ImageKit':{}};
    const stage=adapter<{appendBytes:unknown}>('BackupStage',ports);
    const picker={DocumentSaveOptions:class{},DocumentViewPicker:class{async save(){return ['file://docs/b'];}}};
    const api=adapter<{HarmonyBackup:new(ctx:object,db:object)=>{save(c:object,p:object,pw:string):Promise<boolean>}}>('HarmonyBackup',{
      '@kit.ArkTS':{},'@kit.CoreFileKit':{picker,fileIo:fs},'@kit.CryptoArchitectureKit':{},
      './PangLocalRoles':{createPangLocalRoleRepository:()=>({async list(){return [];},async notes(){return [];}})},
      './ProfileStore':{AssetSecretStorage:class{}},
      './BackupStage':{appendBytes:stage.appendBytes,PrivateBackupExport:{async create(){return {
        async source(){return {length:4,read:async()=>Uint8Array.of(1,2,3,4)};},async close(){closed.push('stage');}
      };}}},
      '../core/pang/data/androidBackup':{async streamAndroidBackup(){}}
    });
    const job=new api.HarmonyBackup(context,{async read(){return '';}}).save({}, {}, '');
    if(fault==='ok')assert.equal(await job,true);
    else await assert.rejects(job,e=>backupFailure(e)===(fault==='space'?'space':['outside','truncate'].includes(fault)?'cleanup':'write'),fault);
    assert.deepEqual(closed,['file','stage']);
    assert.equal(truncated,['partial','space','flush','truncate'].includes(fault)?1:0);
    assert.deepEqual(output,fault==='outside'?[1,2,3,4,76]:['ok','truncate'].includes(fault)?[1,2,3,4]:initial,fault);
  }
});

test('reading native document pages never leaks a cursor, returns partial text or exposes failure details',async()=>{
  for(const phase of ['open','query','advance','value','length','close','next query']){
    let cursors=0,closed=0;
    const fail=()=>{throw Error('sensitive database content');};
    const relationalStore={SecurityLevel:{S1:1},async getRdbStore(){
      if(phase==='open')fail();
      return {
        async executeSql(){},
        async querySql(){
          if(phase==='query'||cursors>0)fail();
          cursors++;
          return {
            goToFirstRow(){if(phase==='advance')fail();return true;},
            getString(){if(phase==='value')fail();return 'first page';},
            getLong(){if(phase==='length')fail();return phase==='next query'?20000:10;},
            close(){closed++;if(phase==='close')fail();}
          };
        }
      };
    }};
    const api=adapter<Runtime>('RuntimeStorage',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{}});
    await assert.rejects(new api.RuntimeDatabase(context).read('drafts'),e=>e instanceof Error&&
      !e.message.includes('sensitive')&&backupFailure(e)===(phase==='close'?'cleanup':'read'),phase);
    assert.equal(closed,cursors);
    assert.equal(cursors,['open','query'].includes(phase)?0:1);
  }
});

test('legacy provider files are absent only when access reports absent, and failures cannot initialize a blank document',async()=>{
  for(const phase of ['missing','access','read','empty']){
    let writes=0,reads=0;
    const db={async read(){return '';},async write(){writes++;}};
    const fileIo={
      async access(){if(phase==='access')throw Error('private metadata');return phase!=='missing';},
      async readText(){reads++;if(phase==='read')throw Error('private metadata');return '';}
    };
    const api=adapter<Runtime>('RuntimeStorage',{'@kit.ArkData':{},'@kit.CoreFileKit':{fileIo}});
    const read=new api.DatabaseProfileStorage(db,context.filesDir).read();
    if(phase==='missing')assert.equal(await read,'');
    else if(phase==='empty')await assert.rejects(read);
    else await assert.rejects(read,e=>backupFailure(e)==='read');
    assert.equal(writes,0);
    assert.equal(reads,['empty','read'].includes(phase)?1:0);
  }
});

test('native task documents keep more than 5000 events, including their original timestamps after reopening',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'task-events-')),path=join(dir,'assistant.db');
  let sql=new DatabaseSync(path);
  try{
    const relationalStore={SecurityLevel:{S1:1},async getRdbStore(){return {
      async executeSql(statement:string,args:(string|number)[]=[]){sql.prepare(statement).run(...args);},
      async createTransaction(){sql.exec('BEGIN');return {async execute(statement:string,args:(string|number)[]=[]){sql.prepare(statement).run(...args);},async commit(){sql.exec('COMMIT');},async rollback(){sql.exec('ROLLBACK');}};}
    };}};
    const api=adapter<Runtime>('RuntimeStorage',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{}});
    const doc=(seq:number)=>JSON.stringify({tasks:[{id:'run',seq,state:'active',phase:'reply',reason:'',updatedAt:seq+1000}]});
    const db=new api.RuntimeDatabase(context);
    await db.write('tasks',doc(1));
    sql.exec("WITH RECURSIVE n(x) AS (SELECT 2 UNION ALL SELECT x+1 FROM n WHERE x<5000) "+
      "INSERT INTO task_events SELECT 'run',x,'active','reply','',x+1000 FROM n");
    await db.write('tasks',doc(5001));
    await db.write('tasks',doc(5001));
    sql.close();sql=new DatabaseSync(path);
    const rows=sql.prepare('SELECT seq,at FROM task_events ORDER BY seq').all();
    assert.equal(rows.length,5001);
    rows.forEach((row,index)=>{assert.equal(row.seq,index+1);assert.equal(row.at,index+1001);});
    assert.equal(sql.prepare("SELECT payload FROM documents WHERE id='tasks'").get()?.payload,doc(5001));
  }finally{sql.close();rmSync(dir,{recursive:true,force:true});}
});

test('document transaction failures preserve committed data, distinguish rollback from full disk and permit retry',async()=>{
  for(const target of ['begin','write','commit','rollback','full']){
    const sql=new DatabaseSync(':memory:');
    let phase='',rollbacks=0;
    try{
      const relationalStore={SecurityLevel:{S1:1},async getRdbStore(){return {
        async executeSql(statement:string,args:string[]=[]){sql.prepare(statement).run(...args);},
        async createTransaction(){
          if(phase==='begin')throw Error('busy');
          sql.exec('BEGIN');
          return {
            async execute(statement:string,args:string[]=[]){
              sql.prepare(statement).run(...args);
              if(phase==='full'){
                sql.exec('ROLLBACK');
                throw Object.assign(Error('directory'),{code:14800029});
              }
              if(phase==='write'||phase==='rollback')throw Error('statement');
            },
            async commit(){if(phase==='commit')throw Error('commit');sql.exec('COMMIT');},
            async rollback(){rollbacks++;sql.exec('ROLLBACK');if(phase==='rollback')throw Error('rollback');}
          };
        }
      };}};
      const api=adapter<Runtime>('RuntimeStorage',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{}});
      const db=new api.RuntimeDatabase(context);
      const current=()=>sql.prepare("SELECT payload FROM documents WHERE id='drafts'").get()?.payload;
      await db.write('drafts','original');
      phase=target;
      await assert.rejects(db.write('drafts','replacement'),e=>
        backupFailure(e)===(phase==='full'?'space':phase==='rollback'?'cleanup':'write'),target);
      assert.equal(current(),'original');
      assert.equal(rollbacks,target==='begin'?0:1);
      phase='';
      await db.write('drafts','retry');
      assert.equal(current(),'retry');
    }finally{sql.close();}
  }
});

test('磁盘慢的时候提交在后台等，不用会停住界面的同步提交，后一次保存排在它后面',async()=>{
  const log:string[]=[];let finish=()=>{};
  const blocked=()=>{throw Error('界面线程上的同步提交');};
  const relationalStore={SecurityLevel:{S1:1},async getRdbStore(){return {
    async executeSql(){},beginTransaction:blocked,commit:blocked,rollBack:blocked,
    async createTransaction(){log.push('begin');return {async execute(_:string,args:string[]){log.push(args[1]);},
      commit(){log.push('commit');return new Promise<void>(done=>{finish=done;});},async rollback(){log.push('rollback');}};}
  };}};
  const db=new (adapter<Runtime>('RuntimeStorage',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{}})).RuntimeDatabase(context);
  const tick=()=>new Promise<void>(done=>setTimeout(done,5));
  let saved=false;const first=db.write('drafts','one').then(()=>{saved=true;}),second=db.write('drafts','two');
  await tick();assert.deepEqual(log,['begin','one','commit']);assert.equal(saved,false);
  finish();await first;await tick();assert.deepEqual(log,['begin','one','commit','begin','two','commit']);
  finish();await second;
});

test('conversation adapters release both pooled and transaction cursors and retain failed commits for rollback',async()=>{
  type Connection=import('../../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase').ConversationSqlConnection;
  let phase='',opened=0,closed=0,rollbacks=0;
  const fail=()=>{throw Error('private SQL statement');};
  function cursor(){
    if(phase==='query')fail();
    opened++;
    let first=true;
    return {columnNames:['value'],goToNextRow(){if(phase==='advance')fail();const result=first;first=false;return result;},
      getValue(){if(phase==='value')fail();return 'read';},close(){closed++;if(phase==='close')fail();}};
  }
  const tx={async querySql(){return cursor();},async execute(){if(phase==='write')fail();},
    async commit(){if(phase==='commit')fail();},async rollback(){rollbacks++;if(phase==='rollback')fail();}};
  const relationalStore={SecurityLevel:{S1:1},async getRdbStore(){return {
    async executeSql(){},async querySql(){return cursor();},querySqlSync(){assert.fail('committed reads cannot block the UI thread');},
    async createTransaction(){if(phase==='begin')fail();return tx;}
  };}};
  let current:Connection|undefined;
  const api=adapter<{RuntimeDatabase:new(context:object)=>{readConversationDocument(folder:string):Promise<unknown>}}>('RuntimeStorage',{
    '@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{},
    '../core/eta/storage/runtimeConversations':{RuntimeConversations:class{
      constructor(conn:Connection){current=conn;}
      async open(){return {};}
    }}
  });
  await new api.RuntimeDatabase(context).readConversationDocument(context.filesDir);
  const connection=current;
  assert.ok(connection?.queryCommitted);
  const readFault=(e:unknown)=>backupFailure(e)===(phase==='close'?'cleanup':'read');
  for(phase of ['query','advance','value','close']){
    await assert.rejects(connection.query('select'),readFault);
    assert.equal(connection.backgroundReads,true);
    const committed=connection.queryCommitted!('select',[]);
    assert.ok(committed instanceof Promise);
    await assert.rejects(committed,readFault);
    await connection.begin();
    await assert.rejects(connection.query('select'),readFault);
    await connection.rollback();
    assert.equal(opened,closed);
  }
  assert.equal(opened,9);
  assert.equal(rollbacks,4);
  phase='begin';
  await assert.rejects(connection.begin(),e=>backupFailure(e)==='write');
  phase='write';await connection.begin();
  await assert.rejects(connection.execute('update'),e=>backupFailure(e)==='write');
  await connection.rollback();
  phase='commit';await connection.begin();
  await assert.rejects(connection.commit(),e=>backupFailure(e)==='write');
  await connection.rollback();
  assert.equal(rollbacks,6);
  phase='rollback';await connection.begin();
  await assert.rejects(connection.rollback(),e=>backupFailure(e)==='cleanup');
  assert.equal(rollbacks,7);
});

test('backup service setup failures are distinct from authentication, release provider handles and never return a restore plan',async()=>{
  type Provider=import('../../../entry/src/main/ets/core/pang/data/backupEncryption').BackupCrypto;
  for(const fault of ['random','first','second','convert','cipher','init','verify','seal']){
    let closed=0,discarded=0,cleared=0,generated=0;
    const material=new Uint8Array(32).fill(7);
    const fail=()=>{throw Error('sensitive provider diagnostic');};
    const cryptoFramework={
      createRandom(){fail();},
      createKdf(){return {async generateSecret(){
        generated++;
        if(fault==='first'||generated===2)fail();
        return {data:material};
      }};},
      createSymKeyGenerator(){return {async convertKey(){
        if(fault==='convert')fail();
        return {clearMem(){cleared++;}};
      }};},
      CryptoMode:{ENCRYPT_MODE:1,DECRYPT_MODE:2},
      createCipher(){
        if(fault==='cipher')fail();
        return {async init(){if(fault==='init')fail();},async doFinal(){fail();}};
      }
    };
    const fs={OpenMode:{},async open(){return {fd:9};},async close(){closed++;},
      async stat(){return {size:12,isFile:()=>true};}};
    const picker={DocumentSelectOptions:class{},DocumentViewPicker:class{async select(){return ['file://docs/test'];}}};
    const session=adapter<{HarmonyBackup:new(context:object,db:object)=>BackupSession}>('HarmonyBackup',{
      '@kit.ArkTS':{util:{TextDecoder:{create:()=>new TextDecoder()}}},'@kit.CoreFileKit':{picker,fileIo:fs},
      '@kit.CryptoArchitectureKit':{cryptoFramework},'./PangLocalRoles':{},'./ProfileStore':{AssetSecretStorage:class{}},
      './BackupStage':{readBackupSpan:async()=>new Uint8Array(9),PrivateBackupJournal:{create:async()=>({})},
        PrivateBackupMedia:class{async discard(){discarded++;}}},
      '../core/pang/data/streamingRestore':{async readAndroidBackup(input:{crypto:Provider}){
        const bytes=new Uint8Array(32);
        if(fault==='random')await input.crypto.random(32);
        else if(fault==='first'||fault==='second')await input.crypto.derive('fixture',bytes,bytes,bytes);
        else await input.crypto.segment(bytes,new Uint8Array(12),bytes,fault==='seal');
        throw Error('unexpected provider success');
      }}
    });
    const port=new session.HarmonyBackup(context,{});
    await assert.rejects(port.preview(await port.choose(),'fixture',()=> 'id'),e=>
      e instanceof Error&&!e.message.includes('sensitive')&&backupFailure(e)===(fault==='verify'?'unlock':'crypto'),fault);
    assert.equal(closed,2);
    assert.equal(discarded,1);
    assert.equal(cleared,['cipher','init','verify','seal'].includes(fault)?1:0);
    if(fault==='second')assert.ok(material.every(b=>b===0));
  }
});

test('export rejects images that grow or change during the read and closes both files before returning',async()=>{
  for(const phase of ['growth','mtime']){
    const closed:number[]=[];
    let opened=0,stats=0;
    const fs={
      OpenMode:{},async open(){return {fd:++opened};},async unlink(){},
      async stat(){
        const changed=++stats===2;
        return {isFile:()=>true,size:phase==='growth'&&changed?5:4,mtime:phase==='mtime'&&changed?2:1};
      },
      async read(){return 4;},async close(file:{fd:number}){closed.push(file.fd);}
    };
    let decoded=false;
    const image={createImageSource(){decoded=true;throw Error('changed image reached decoder');}};
    const util={TextEncoder,generateRandomUUID:()=> 'spool'};
    const api=adapter<Stage>('BackupStage',{'@kit.ArkTS':{util},'@kit.CoreFileKit':{fileIo:fs},'@kit.ImageKit':{image}});
    const output=await api.PrivateBackupExport.create(context);
    try{await assert.rejects(output.image('owner',key,false),e=>backupFailure(e)==='image');}
    finally{await output.close();}
    assert.equal(stats,2);assert.equal(decoded,false);assert.deepEqual(closed,[2,1]);
  }
});

test('selection and preview must refer to the same backup even when length and prefix still match',async()=>{
  for(const problem of ['replaced','new-file','precise']){
    const f=session(problem),prefix=await f.port.choose();
    await assert.rejects(f.port.preview(prefix,'',()=> 'id'),e=>backupFailure(e)==='changed');
    assert.deepEqual(f.counts(),[1,2]);
  }
});
test('picker denial and cancellation cannot publish a backup selection or leak the private document name',async()=>{
  const denied=session('denied');
  await assert.rejects(denied.port.choose(),e=>backupFailure(e)==='read'&&!String(e).includes('private'));
  assert.deepEqual(denied.counts(),[0,0]);
  const cancelled=session('cancel');
  assert.equal(await cancelled.port.choose(),null);
  assert.deepEqual(cancelled.counts(),[0,0]);
});
test('a second selection supersedes an outstanding picker and its preview, even for the same nine-byte header',async()=>{
  const f=session('');
  const older=f.port.choose();
  const latest=f.port.choose();
  assert.equal(await older,null);
  const current=await latest;
  assert.deepEqual(f.counts(),[0,1]);
  const stale=f.port.preview(current,'',()=> 'id');
  const newSelection=f.port.choose();
  await assert.rejects(stale,e=>backupFailure(e)==='changed');
  const fresh=await newSelection;
  assert.equal((await f.port.preview(fresh,'',()=> 'id')).secrets.size,1);
  assert.deepEqual(f.counts(),[1,4]);
});

test('native backup I/O refuses fractional, NaN and invalid progress without returning partial bytes',async()=>{
  for(const count of [NaN,0.5,-1,0,5]){
    const fs={async read(){return count;},async write(){return count;}};
    const port=adapter<{
      readBackupSpan:(fd:number,offset:number,size:number)=>Promise<Uint8Array>;
      appendBytes:(fd:number,data:Uint8Array)=>Promise<void>;
    }>('BackupStage',{'@kit.ArkTS':{},'@kit.CoreFileKit':{fileIo:fs},'@kit.ImageKit':{}});
    await assert.rejects(port.readBackupSpan(3,0,4),e=>backupFailure(e)==='read');
    await assert.rejects(port.appendBytes(3,new Uint8Array(4)),e=>backupFailure(e)==='write');
  }
});

test('a restored photo uses the decoded view and rejects empty data or invalid dimensions before staging',async()=>{
  const f=stage('subarray'),files=new f.api.PrivateBackupMedia(context);
  assert.equal(await files.stage('owner',key,'AQIDBA==',false),true);
  await files.discard();
  assert.deepEqual(f.release,['source']);
  assert.equal(f.open.size,0);
  for(const fault of ['empty-image','bad-width']){
    const bad=stage(fault),images=new bad.api.PrivateBackupMedia(context);
    assert.equal(await images.stage('owner',key,'AAAA',false),false);
    assert.deepEqual(bad.release,fault==='bad-width'?['source']:[]);
    assert.equal(bad.open.size,0);
    await images.discard();
    assert.deepEqual(bad.removed,[]);
  }
});

test('empty PNG or Base64 output cancels the whole backup instead of producing an unreadable image field',async()=>{
  for(const fault of ['empty-png','empty-encoding','bad-width']){
    const f=stage(fault),output=await f.api.PrivateBackupExport.create(context);
    try{await assert.rejects(output.image('owner',key,false),e=>backupFailure(e)==='image');}
    finally{await output.close();}
    assert.equal(f.open.size,0);
    assert.equal(f.release.at(-1),'source');
  }
});

test('a picker without a document or a file without an integer size never starts a restore',async()=>{
  for(const fault of ['no-file','blank','bad-size']){
    const f=session(fault);
    await assert.rejects(f.port.choose(),e=>backupFailure(e)===(fault==='bad-size'?'format':'read'));
    assert.deepEqual(f.counts(),[0,fault==='bad-size'?1:0]);
  }
});
