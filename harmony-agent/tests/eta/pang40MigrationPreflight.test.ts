import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { ConversationDocument } from '../../entry/src/main/ets/core/conversations';
import { assessLegacyShellProjection } from '../../entry/src/main/ets/core/eta/storage/legacyShellProjectionPreflight';
import { SqliteConversationConnection } from './support/sqliteConversationConnection';
import { SqlLegacySnapshotSource } from '../../entry/src/main/ets/core/eta/storage/sqlLegacySnapshotSource';
import { SqlConversationDatabase } from '../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { LegacyConversationMigration, LEGACY_MIGRATION_KEY, readMigrationRecord } from '../../entry/src/main/ets/core/eta/storage/legacyConversationMigration';
import { AgentConversationStore } from '../../entry/src/main/ets/core/eta/storage/agentConversationStore';

function synthetic():ConversationDocument {
  return {version:1,selectedId:'fixture',conversations:[{id:'fixture',title:'Synthetic title',createdAt:100,updatedAt:200,
    profileId:'p',mode:'chat',turns:[{id:'turn',request:'Synthetic question',reply:'Synthetic reply',status:'completed',
      mode:'chat',modelLabel:'fixture-model',startedAt:120,endedAt:180,notice:'',steps:[],attachments:['attachment-1'],
      usage:{input:12,output:3,total:15}}]}]};
}
const hash=async(text:string)=>createHash('sha256').update(text).digest('hex');

test('preflight accepts a lossless current-shell snapshot but never changes the supplied source',()=>{
  const raw=JSON.stringify(synthetic());
  const before=createHash('sha256').update(raw).digest('hex');
  assert.equal(assessLegacyShellProjection(raw),'compatible_snapshot');
  assert.equal(createHash('sha256').update(raw).digest('hex'),before);
  assert.equal(assessLegacyShellProjection('{"version":1,"selectedId":"","conversations":[]}'),'compatible_snapshot');
});
test('current shell attachment clipping and unknown original fields block lossless projection',()=>{
  const attachments=synthetic();attachments.conversations[0].turns[0].attachments=Array.from({length:6},(_,i)=>'fixture-'+i);
  assert.equal(assessLegacyShellProjection(JSON.stringify(attachments)),'current_shell_would_drop_fields');
  const emptyConversation=synthetic();emptyConversation.conversations[0].turns=[];
  assert.equal(assessLegacyShellProjection(JSON.stringify(emptyConversation)),'current_shell_would_drop_fields');
  const source=synthetic(),turn={...source.conversations[0].turns[0],futureFixtureField:'synthetic'};
  const unknown=JSON.stringify({...source,conversations:[{...source.conversations[0],turns:[turn]}]});
  assert.equal(assessLegacyShellProjection(unknown),'current_shell_would_drop_fields');
  assert.equal(assessLegacyShellProjection(JSON.stringify({...source,futureFixtureField:['synthetic']})),'current_shell_would_drop_fields');
});
test('invalid selection and malformed source do not silently become another conversation',()=>{
  assert.equal(assessLegacyShellProjection('{broken'),'invalid_source');
  assert.equal(assessLegacyShellProjection(JSON.stringify({...synthetic(),selectedId:'missing'})),'invalid_source');
  assert.equal(assessLegacyShellProjection(JSON.stringify({...synthetic(),version:2})),'invalid_source');
});
test('actual synthetic old SQL snapshot with long Unicode is rejected by current shell but normalized candidate retains it and untouched source',async t=>{
  const oldSql=new SqliteConversationConnection(':memory:'),newSql=new SqliteConversationConnection(':memory:');
  t.after(()=>{oldSql.close();newSql.close();});
  const old=synthetic();const long='编造正文👩🏽‍💻\n'.repeat(8000);
  old.conversations[0].turns[0].reply=long;
  assert.ok(long.length>32000);
  await oldSql.execute('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
  await oldSql.execute('CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
  await oldSql.execute('INSERT INTO documents(id,payload) VALUES(?,?)',['conversation_meta',JSON.stringify({version:1,selectedId:old.selectedId})]);
  await oldSql.execute('INSERT INTO conversations(id,payload) VALUES(?,?)',['fixture',JSON.stringify(old.conversations[0])]);
  const source=new SqlLegacySnapshotSource(oldSql),before=await source.read();
  assert.equal(assessLegacyShellProjection(before.document),'current_shell_rejects');
  const target=new SqlConversationDatabase(newSql);
  const migration=new LegacyConversationMigration(target,source,hash,{resolve:()=>null},()=>123);
  assert.equal((await migration.run()).status,'verified');
  const loaded=await new AgentConversationStore(target).loadConversation('fixture');
  assert.equal(loaded?.messages.find(m=>m.kind==='assistant')?.content,long);
  assert.equal(await target.migrationTransaction(dao=>readMigrationRecord(dao,LEGACY_MIGRATION_KEY+':source')),before.document);
  assert.deepEqual(await source.read(),before);
});
