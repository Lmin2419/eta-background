// Real adapters under a native-handle test harness. No caller-side empty-record substitution.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import { compileFunction } from 'node:vm';
import { DatabaseSync, SQLInputValue } from 'node:sqlite';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import type { SqlConversationDatabase } from '../../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import type { LegacySnapshotSource } from '../../../entry/src/main/ets/core/eta/storage/migrationPorts';
import * as presets from '../../../entry/src/main/ets/core/pang/model/modelPresets';
import { backupFailure } from '../../../entry/src/main/ets/core/pang/data/backupFailure';
import { MarkdownRenderStore } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { markdownTarget, StreamingMarkdownTarget } from '../../../entry/src/main/ets/core/eta/markdown/streamingMarkdownState';
import { StreamingGfmSnapshot } from '../../../entry/src/main/ets/core/eta/markdown/streamingGfmParser';

function load<T>(name:'RuntimeStorage'|'EtaMarkdownParser'|'EtaConversationDatabase'|'pang/model/ModelPresetStore',ports:Record<string,unknown>):T{
  const path=fileURLToPath(new URL('../../../entry/src/main/ets/platform/'+name+'.ets',import.meta.url));
  const source=transpileModule(readFileSync(path,'utf8'),{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const result={},core=createRequire(path);
  compileFunction(source,['exports','require'],{filename:path})(result,(id:string)=>{
    if(Object.hasOwn(ports,id))return ports[id];
    if(id.startsWith('../core/'))return core(id+'.ts');
    throw Error('Unexpected platform dependency '+id);
  });
  return result as T;
}

interface Runtime {
  read(key:string):Promise<string>;
  write(key:string,value:string):Promise<void>;
  readConversationDocument(path:string):Promise<{conversations:unknown[]}>;
}
function harness(){
  const sql=new DatabaseSync(':memory:');
  let fault='',closed=0,opened=0,legacy:string|undefined;
  const deny=()=>{throw Object.assign(Error('private path'),{code:201});};
  function query(statement:string,args:SQLInputValue[]=[]){
    const rows=sql.prepare(statement).all(...args);
    let i=-1;opened++;
    const value=(index:number)=>Object.values(rows[i])[index];
    return {rowCount:fault==='count'?-1:rows.length,columnNames:Object.keys(rows[0]||{}),
      goToFirstRow(){i=0;return fault!=='first'&&!!rows.length;},
      goToNextRow(){return fault!=='next'&&++i<rows.length;},
      getString(index:number){if(fault==='second'&&args[0]===16385)deny();return fault==='short'?'a':value(index);},
      getLong:value,getValue:value,close(){closed++;}};
  }
  function run(statement:string,args:SQLInputValue[]=[]){
    if(fault==='write'&&statement.startsWith('INSERT'))deny();
    const prepared=sql.prepare(statement);
    if(statement==='PRAGMA foreign_keys')return Object.values(prepared.get()!)[0];
    return prepared.run(...args).changes;
  }
  const executeSql=(statement:string,args:SQLInputValue[]=[])=>{
    if(fault==='write-async'&&statement.startsWith('INSERT'))return Promise.reject({code:201});
    return run(statement,args);
  };
  const querySql=(statement:string,args:SQLInputValue[]=[])=>{
    if(fault==='query-sync')deny();
    if(fault==='query-async')return Promise.reject({code:201});
    if(fault==='missing-cursor')return Promise.resolve(undefined);
    return query(statement,args);
  };
  const handle={executeSql,execute:run,querySql,querySqlSync:query,
    async close(){if(fault==='close')deny();},
    beginTransaction(){sql.exec('BEGIN');},commit(){sql.exec('COMMIT');},rollBack(){sql.exec('ROLLBACK');},
    async createTransaction(){
      sql.exec('BEGIN');
      return {execute:executeSql,querySql:query,commit(){sql.exec('COMMIT');},rollback(){sql.exec('ROLLBACK');}};
    }};
  async function openStore(){if(fault==='open')deny();return handle;}
  const configs:{name:string;isReadOnly?:boolean}[]=[];
  const relationalStore={SecurityLevel:{S1:1},getRdbStore(_:object,config:{name:string;isReadOnly?:boolean}){
    configs.push(config);
    if(fault==='open-sync')deny();
    return fault==='missing-handle'?Promise.resolve(undefined):openStore();
  }};
  const fileIo={async access(){if(fault==='access')deny();return legacy!==undefined;},async readText(){if(fault==='file')deny();return legacy;}};
  const adapter=load<{RuntimeDatabase:new(context:object)=>Runtime}>('RuntimeStorage',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{fileIo}});
  const db=new adapter.RuntimeDatabase({});
  const documents=load<{createModelPresetRepository:(db:Runtime,uuid:()=>string)=>presets.ModelPresetRepository}>(
    'pang/model/ModelPresetStore',{'../../RuntimeStorage':adapter,'../../../core/pang/model/modelPresets':presets});
  const eta=load<{
    EtaConversationDatabase:{open(context:object):Promise<SqlConversationDatabase&{close():Promise<void>}>};
    EtaLegacyRdbSource:{open(context:object):Promise<LegacySnapshotSource&{close():Promise<void>}>};
    EtaLegacyFileSource:new(context:{filesDir:string})=>LegacySnapshotSource;
  }>('EtaConversationDatabase',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{fileIo},'./TextSha256':{}});
  const openPresets=()=>documents.createModelPresetRepository(new adapter.RuntimeDatabase({}),()=> 'saved-51');
  return {sql,db,eta,configs,openPresets,fault:(s:string)=>{fault=s;},legacy:(raw:string)=>{legacy=raw;},close(){sql.close();assert.equal(closed,opened);}};
}

test('a missing row is a fresh install, denied open and failed writes are retryable without clearing data',async()=>{
  const h=harness();
  try{
    h.fault('open');await assert.rejects(h.db.read('drafts'),e=>backupFailure(e)==='read');
    h.fault('');assert.equal(await h.db.read('drafts'),'');
    const raw='开'.repeat(16383)+'🦀'+'文'.repeat(125);
    await h.db.write('drafts',raw);assert.equal(await h.db.read('drafts'),raw);
    h.fault('second');await assert.rejects(h.db.read('drafts'),e=>backupFailure(e)==='read');
    h.fault('write');await assert.rejects(h.db.write('drafts','bad'),e=>backupFailure(e)==='write');
    h.fault('');assert.equal(await h.db.read('drafts'),raw);
    assert.deepEqual((await h.db.readConversationDocument('/files')).conversations,[]);
    assert.equal(await h.db.read('pang_eta_active_v1'),'1');
    assert.deepEqual((await h.db.readConversationDocument('/files')).conversations,[]);
  }finally{h.close();}
});

test('partial document cursors and existing empty documents cannot masquerade as first launch',async()=>{
  for(const fault of ['first','short','count','empty']){
    const h=harness();
    try{
      await h.db.write('drafts','nonempty');h.fault(fault);
      if(fault==='empty')h.sql.exec("UPDATE documents SET payload='' WHERE id='drafts'");
      await assert.rejects(h.db.read('drafts'),e=>backupFailure(e)==='read',fault);
    }finally{h.close();}
  }
});

test('active markers, legacy rows without metadata, and empty or denied legacy files cannot initialize a new chat store',async()=>{
  for(const fault of ['next','orphan','access','file','empty']){
    const h=harness();
    try{
      assert.equal(await h.db.read('conversation_meta'),'');
      if(fault==='next')await h.db.write('pang_eta_active_v1','1');
      if(fault==='orphan')h.sql.exec("INSERT INTO conversations VALUES('existing','{}')");
      if(fault==='file'||fault==='empty')h.legacy('');
      h.fault(fault);
      await assert.rejects(h.db.readConversationDocument('/files'),e=>backupFailure(e)==='read',fault);
      assert.equal(h.sql.prepare('SELECT count(*) AS n FROM documents').get()?.n,fault==='next'?1:0);
    }finally{h.close();}
  }
});

test('markdown handles first empty text, absent worker, rejected task, bad payload, and later formatted input',async()=>{
  let mode='ok';
  const taskpool={async execute(fn:(...args:unknown[])=>string,...args:unknown[]){
    if(mode==='denied')throw Object.assign(Error('private'),{code:201});
    if(mode==='absent')return {};
    if(mode==='invalid')return 'broken wire';
    return fn(...args);
  }};
  const adapter=load<{parseEtaMarkdown(target:StreamingMarkdownTarget):Promise<StreamingGfmSnapshot>}>('EtaMarkdownParser',{'@kit.ArkTS':{taskpool}});
  assert.equal((await adapter.parseEtaMarkdown(markdownTarget('',false))).renderedSource,'');
  mode='absent';
  assert.ok((await adapter.parseEtaMarkdown(markdownTarget('**local**',false))).document.blocks.length>0);
  const store=new MarkdownRenderStore(adapter.parseEtaMarkdown),session=store.get('chat');
  try{
    for(mode of ['denied','invalid','ok']){
      const text='**'+mode+'**';
      await new Promise<void>(resolve=>{const off=session.subscribe(()=>{off();resolve();});session.update(text,false);});
      const block=session.document.blocks[0];
      assert.equal(block.kind,'paragraph');
      if(block.kind==='paragraph')assert.equal(block.text.text,mode==='ok'?'ok':text);
    }
  }finally{store.clear();}
});

test('ModelPresetStore opens the real fixed document and preserves it on denied open, read, write and re-entry',async()=>{
  const h=harness(),id='pang_model_presets_v1';
  const target:presets.PresetTarget={profileId:'local-51',modelId:'fixture-51',effort:null};
  try{
    for(const fault of ['open-sync','open']){
      h.fault(fault);
      await assert.rejects(h.openPresets().list(),e=>backupFailure(e)==='read');
    }
    h.fault('');
    const store=h.openPresets();
    assert.deepEqual(await store.list(),[]);
    assert.equal(store.hasSaved(),false);
    await assert.rejects(store.add(' ',target,()=>true),/invalid/);
    const [item]=await store.add('  日常  ',target,()=>true);
    assert.equal(item.name,'日常');
    const raw=await h.db.read(id);
    assert.equal(JSON.parse(raw).presets[0].id,'saved-51');
    assert.deepEqual(await h.openPresets().list(),[item]);
    for(const fault of ['query-sync','query-async','count','first','write','write-async']){
      h.fault(fault);
      if(fault.startsWith('write'))await assert.rejects(store.rename(item,'未保存'),e=>backupFailure(e)==='write');
      else{
        await assert.rejects(store.list(),e=>backupFailure(e)==='read');
        await assert.rejects(store.delete(item,true),e=>backupFailure(e)==='read');
      }
      h.fault('');
      assert.equal(await h.db.read(id),raw);
      assert.deepEqual(await h.openPresets().list(),[item]);
    }
    for(const corrupted of ['',' ','{']){
      h.sql.prepare('UPDATE documents SET payload=? WHERE id=?').run(corrupted,id);
      await assert.rejects(store.list());
      await assert.rejects(store.add('新建',target,()=>true));
      assert.equal(h.sql.prepare('SELECT payload FROM documents WHERE id=?').get(id)?.payload,corrupted);
    }
    h.sql.prepare('UPDATE documents SET payload=? WHERE id=?').run(raw,id);
    await assert.rejects(store.delete(item,false),/not confirmed/);
    await store.delete(item,true);
    assert.deepEqual(await h.openPresets().list(),[]);
  }finally{h.close();}
});

test('EtaConversationDatabase opt-in adapter opens an independent file, detects partial cursors and rolls back failed writes',async()=>{
  const h=harness(),open=()=>h.eta.EtaConversationDatabase.open({});
  try{
    for(const fault of ['open-sync','open','missing-handle']){
      h.fault(fault);await assert.rejects(open(),fault);
    }
    h.fault('');
    const db=await open();
    assert.equal(h.configs.at(-1)?.name,'eta_conversations_v1.db');
    assert.deepEqual(await db.transaction(dao=>dao.conversationIdentities()),[]);
    assert.equal(await db.migrationTransaction(dao=>dao.migrationRecord('probe')),null);
    await db.migrationTransaction(dao=>dao.putMigrationRecord('probe','old'));
    for(const fault of ['query-sync','query-async','missing-cursor','count','next','write','write-async']){
      h.fault(fault);
      await assert.rejects(db.migrationTransaction(async dao=>{
        await dao.migrationRecord('probe');
        await dao.putMigrationRecord('probe','overwritten');
      }),fault);
      h.fault('');
      assert.equal(await db.migrationTransaction(dao=>dao.migrationRecord('probe')),'old');
    }
    await db.close();
    const reopened=await open();
    assert.equal(await reopened.migrationTransaction(dao=>dao.migrationRecord('probe')),'old');
    h.fault('close');await assert.rejects(reopened.close());
    h.fault('');await reopened.close();
  }finally{h.close();}
});

test('EtaConversationDatabase legacy adapters reject missing markers, denied files and blank content instead of fabricating a document',async()=>{
  const h=harness(),open=()=>h.eta.EtaLegacyRdbSource.open({});
  try{
    for(const fault of ['open-sync','open','missing-handle']){
      h.fault(fault);await assert.rejects(open(),fault);
    }
    h.fault('');
    assert.equal(await h.db.read('conversation_meta'),'');
    const legacy=await open();
    assert.equal(h.configs.at(-1)?.isReadOnly,true);
    assert.equal(h.configs.at(-1)?.name,'assistant.db');
    await assert.rejects(legacy.read());
    const meta=JSON.stringify({version:1,selectedId:'a'});
    await h.db.write('conversation_meta',meta);
    h.sql.prepare('INSERT INTO conversations VALUES(?,?)').run('a','{"id":"a"}');
    const saved=await legacy.read();
    assert.deepEqual(JSON.parse(saved.document).conversations,[{id:'a'}]);
    for(const fault of ['query-sync','query-async','missing-cursor','count','next']){
      h.fault(fault);await assert.rejects(legacy.read(),fault);
    }
    h.fault('');await legacy.close();
    const reopened=await open();
    assert.deepEqual(await reopened.read(),saved);await reopened.close();
    const file=new h.eta.EtaLegacyFileSource({filesDir:'/private'});
    for(const content of ['','    ']){
      h.legacy(content);await assert.rejects(file.read());
    }
    h.legacy(saved.document);h.fault('file');await assert.rejects(file.read());
    h.fault('');assert.equal((await file.read()).document,saved.document);
  }finally{h.close();}
});
