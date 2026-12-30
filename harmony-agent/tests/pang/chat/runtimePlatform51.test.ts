// Real adapters under a native-handle test harness. No caller-side empty-record substitution.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import { compileFunction } from 'node:vm';
import { DatabaseSync, SQLInputValue } from 'node:sqlite';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { backupFailure } from '../../../entry/src/main/ets/core/pang/data/backupFailure';
import { MarkdownRenderStore } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { markdownTarget, StreamingMarkdownTarget } from '../../../entry/src/main/ets/core/eta/markdown/streamingMarkdownState';
import { StreamingGfmSnapshot } from '../../../entry/src/main/ets/core/eta/markdown/streamingGfmParser';

function load<T>(name:'RuntimeStorage'|'EtaMarkdownParser',ports:Record<string,unknown>):T{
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
  const handle={executeSql:run,execute:run,querySql:query,querySqlSync:query,
    beginTransaction(){sql.exec('BEGIN');},commit(){sql.exec('COMMIT');},rollBack(){sql.exec('ROLLBACK');},
    async createTransaction(){
      sql.exec('BEGIN');
      return {execute:run,querySql:query,commit(){sql.exec('COMMIT');},rollback(){sql.exec('ROLLBACK');}};
    }};
  const relationalStore={SecurityLevel:{S1:1},async getRdbStore(){if(fault==='open')deny();return handle;}};
  const fileIo={accessSync(){if(fault==='access')deny();return legacy!==undefined;},readTextSync(){if(fault==='file')deny();return legacy;}};
  const adapter=load<{RuntimeDatabase:new(context:object)=>Runtime}>('RuntimeStorage',{'@kit.ArkData':{relationalStore},'@kit.CoreFileKit':{fileIo}});
  const db=new adapter.RuntimeDatabase({});
  return {sql,db,fault:(s:string)=>{fault=s;},legacy:(raw:string)=>{legacy=raw;},close(){sql.close();assert.equal(closed,opened);}};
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
