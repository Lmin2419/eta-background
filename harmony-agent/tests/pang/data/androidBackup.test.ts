// Ported from app/src/test/kotlin/io/github/mangi/eta/data/repository/EtaBackupRepositoryTest.kt,
// Stage9GroupsBackupTest.kt and EtaBackupStreamingTest.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { createCipheriv, createDecipheriv, randomBytes, pbkdf2Sync, hkdfSync } from 'node:crypto';
import { parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { parseProfileDocument } from '../../../entry/src/main/ets/core/profiles';
import { prepareAndroidBackup, installAndroidBackup, writeAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { swapBackupRows, RestoreSql } from '../../../entry/src/main/ets/core/pang/data/restoreRows';
import { BackupCrypto, decryptBackup, encryptBackup } from '../../../entry/src/main/ets/core/pang/data/backupEncryption';

function sample(){
  return {format:'eta-backup',schemaVersion:6,exportedAt:123,
    providers:[{provider:{id:'p',name:'Demo',type:'anthropic',apiKey:'synthetic-only',baseUrl:'https://example.com',
      customHeadersJson:JSON.stringify([{name:'X-Example',value:'fixture-only'}])},models:[{id:'m',providerId:'p',modelId:'demo',toolCall:true}]}],
    selectedProviderId:'p',selectedModelId:'m',conversationState:{id:'main',selectedConversationId:'a'},
    conversations:[{id:'a',title:'Test',createdAt:1,updatedAt:2,group_id:'g',pinned_at:1,modelId:'m'},{id:'b',title:'Archived',archived_at:3}],
    messages:[{id:'reply',conversationId:'a',type:'assistant',sortIndex:4,content:'answer',inputTokens:8,outputTokens:2},
      {id:'question',conversationId:'a',type:'user',sortIndex:0,content:'question'},
      {id:'reason',conversationId:'a',type:'thinking',sortIndex:1,content:'thinking'},
      {id:'step',conversationId:'a',type:'tool',sortIndex:3,content:'result',toolName:'web_search'}],
    conversationGroups:[{id:'g',name:'Project',created_at:1,updated_at:2,sort_order:0}],memoryMd:'fixture memory',
    roleplay:{characters:[{id:'r',name:'Guide',cardJson:'{"description":"Example"}'}],assets:[]}};
}
function harness(){
  const db=new DatabaseSync(':memory:');
  db.exec("CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL); INSERT INTO documents VALUES('profiles','old'),('unrelated','leave'); INSERT INTO conversations VALUES('old','chat');");
  const faults={commit:false,verify:false,save:false};
  const sql:RestoreSql={
    begin(){db.exec('BEGIN');},abort(){db.exec('ROLLBACK');},finish(){if(faults.commit)throw Error('disk');db.exec('COMMIT');},
    async run(stmt,values){db.prepare(stmt).run(...values);},
    async rows(stmt){
      const entries=new Map(db.prepare(stmt).all().map(row=>[String(row.id),String(row.payload)]));
      if(faults.verify&&stmt.includes('backup_stage_conversations'))entries.clear();
      return entries;
    }
  };
  const vault=new Map<string,string>();
  const secrets={async put(k:string,v:string){if(faults.save&&vault.size)throw Error('ASSET');vault.set(k,v);},
    async get(k:string){return vault.get(k)||'';},async remove(k:string){vault.delete(k);}};
  let alias=0;
  const plan=()=>prepareAndroidBackup(JSON.stringify(sample()),()=>String(++alias));
  return {db,sql,vault,secrets,faults,plan};
}

test('Android v6 restores ordered turns, groups, metadata, protected keys, roles and memory through a verified SQLite swap',async()=>{
  const h=harness();
  try{
    const plan=h.plan();
    assert.equal(h.vault.size,0);
    assert.equal(plan.inventory.counts.records,4);
    assert.equal((await h.sql.rows('SELECT * FROM conversations')).get('old'),'chat');
    await installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows));
    const saved=await h.sql.rows('SELECT * FROM documents');
    assert.equal(saved.get('unrelated'),'leave');
    assert.equal((await h.sql.rows('SELECT * FROM backup_previous_conversations')).get('old'),'chat');
    assert.equal((await h.sql.rows('SELECT * FROM backup_previous_documents')).get('profiles'),'old');
    assert.equal(saved.get('eta_memory_md'),'fixture memory');
    assert.equal(JSON.parse(saved.get('pang_local_role_library_v1')!).roles[0].description,'Example');
    assert.doesNotMatch(saved.get('profiles')!,/synthetic-only|fixture-only/);
    assert.deepEqual([...h.vault.values()],['synthetic-only','{"X-Example":"fixture-only"}']);
    const profiles=parseProfileDocument(saved.get('profiles')!);
    assert.equal(profiles.profiles[0].protocol,'anthropic');
    assert.equal(profiles.profiles[0].metadata?.[0].toolCall,true);
    const document=JSON.parse(saved.get('conversation_meta')!);
    document.conversations=[...(await h.sql.rows('SELECT * FROM conversations')).values()].map(s=>JSON.parse(s));
    const chats=parseConversationDocument(JSON.stringify(document));
    assert.equal(chats.selectedId,'a');
    assert.equal(chats.projects?.[0].name,'Project');
    const [a,b]=chats.conversations;
    assert.equal(a.projectId,'g');assert.equal(a.pinned,true);assert.equal(b.archived,true);
    assert.equal(a.turns[0].request,'question');assert.equal(a.turns[0].reply,'answer');
    assert.equal(a.turns[0].steps[0].tool,'web_search');assert.equal(a.turns[0].reasoning,'thinking');
    assert.equal(a.turns[0].usage?.total,10);assert.equal(a.preferredModel,'demo');
    const exported=await writeAndroidBackup(chats,plan.profiles,plan.memory,plan.roles!,h.secrets);
    const again=prepareAndroidBackup(exported,()=>randomBytes(8).toString('hex'));
    assert.equal(again.chats.conversations[0].turns[0].reply,'answer');
    assert.deepEqual([...again.secrets.values()],[...h.vault.values()]);
    assert.deepEqual(again.roles,plan.roles);
  }finally{h.db.close();}
});

test('Restore validation rejects invalid IDs, duplicate fields, foreign models and invalid or oversized memory before writing',()=>{
  const d=sample();
  for(const patch of [{format:'other'},{schemaVersion:7},{selectedModelId:'elsewhere'},
    {messages:[...d.messages,d.messages[0]]},{memoryMd:'甲'.repeat(360000)},{conversationGroups:[]}]){
    assert.throws(()=>prepareAndroidBackup(JSON.stringify({...d,...patch}),()=>''));}
  assert.throws(()=>prepareAndroidBackup('{"format":"eta-backup","format":"eta-backup","schemaVersion":6,"exportedAt":1}',()=>''));
  const v5=prepareAndroidBackup(JSON.stringify({...d,schemaVersion:5,conversationGroups:[]}),()=>randomBytes(8).toString('hex'));
  assert.equal(v5.chats.conversations[0].projectId,undefined);
});

for(const mode of ['save','verify','commit'] as const)test('Restore rolls back after '+mode+' failure, including staged ASSET entries',async()=>{
  const h=harness();
  try{
    h.faults[mode]=true;
    await assert.rejects(installAndroidBackup(h.plan(),h.secrets,rows=>swapBackupRows(h.sql,rows)));
    assert.equal(h.vault.size,0);
    assert.equal((await h.sql.rows('SELECT * FROM documents')).get('profiles'),'old');
    assert.equal((await h.sql.rows('SELECT * FROM conversations')).get('old'),'chat');
    assert.equal(h.db.prepare("SELECT name FROM sqlite_temp_master WHERE name LIKE 'backup_stage_%'").all().length,0);
  }finally{h.db.close();}
});

const crypto:BackupCrypto={
  async random(n){return new Uint8Array(randomBytes(n));},
  async derive(password,salt,streamSalt,info){
    const key=pbkdf2Sync(password,salt,600000,32,'sha256');
    return new Uint8Array(hkdfSync('sha256',key,streamSalt,info,32));
  },
  async segment(key,iv,input,encrypt){
    if(encrypt){
      const cipher=createCipheriv('aes-256-gcm',key,iv);
      return Buffer.concat([cipher.update(input),cipher.final(),cipher.getAuthTag()]);
    }
    const decipher=createDecipheriv('aes-256-gcm',key,iv);
    decipher.setAuthTag(input.subarray(-16));
    return Buffer.concat([decipher.update(input.subarray(0,-16)),decipher.final()]);
  }
};
test('ETABACK! v1 authenticates the entire segmented backup before parsing, including the final segment',async()=>{
  const bytes=new Uint8Array(randomBytes(1048590)),password='合成样本';
  const file=await encryptBackup(bytes,password,crypto);
  assert.equal(file.length,bytes.length+25+40+32);
  assert.deepEqual(await decryptBackup(file,password,crypto),bytes);
  await assert.rejects(decryptBackup(file,password+'?',crypto));
  await assert.rejects(decryptBackup(file.slice(0,25+1048576),password,crypto));
  file[file.length-1]^=1;
  await assert.rejects(decryptBackup(file,password,crypto));
});

import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

test('Home → settings → data backup is the only restore entry and publishes only after a successful swap',async()=>{
  const controller=previewController(true);
  await controller.initialize();
  const h=harness();
  try{
    controller.ports.backup={choose:async()=>null,open:async()=>'',save:async()=>false,
      apply:plan=>installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows))};
    const children=controller.ports.subagents!;
    await children.save({...children.snapshot(),enabled:true});
    const old=JSON.stringify({settings:children.snapshot(),sessions:[{chat:'a',name:'same',readonly:true,history:[{role:'user',content:'private'}]}]});
    await h.sql.run("INSERT INTO documents VALUES('subagent_sessions',?)",[old]);
    const before=controller.ports.chats.snapshot();
    await assert.rejects(controller.applyAndroidBackup(h.plan()));
    controller.navigate('settings');controller.openSettingsCategory('About');
    assert.equal(controller.openLinePage('DataBackup'),true);
    h.faults.commit=true;await assert.rejects(controller.applyAndroidBackup(h.plan()));
    assert.deepEqual(controller.ports.chats.snapshot(),before);
    assert.equal(children.snapshot().enabled,true);
    assert.equal((await h.sql.rows('SELECT * FROM documents')).get('subagent_sessions'),old);
    h.faults.commit=false;await controller.applyAndroidBackup(h.plan());
    assert.equal(children.snapshot().enabled,false);
    assert.equal((await h.sql.rows('SELECT * FROM backup_previous_documents')).get('subagent_sessions'),old);
    assert.deepEqual(JSON.parse((await h.sql.rows('SELECT * FROM documents')).get('subagent_sessions')!),{settings:children.snapshot(),sessions:[]});
    controller.back();controller.navigate('chat');
    assert.equal(controller.snapshot().chat.id,'a');
    assert.equal(controller.snapshot().chat.rows[0].reply,'answer');
    assert.equal(controller.snapshot().chat.model,'demo');
    assert.equal(controller.snapshot().chat.input,'');
  }finally{h.db.close();}
});
