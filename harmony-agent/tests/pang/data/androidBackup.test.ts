// Ported from app/src/test/kotlin/io/github/mangi/eta/data/repository/EtaBackupRepositoryTest.kt,
// Stage9GroupsBackupTest.kt and EtaBackupStreamingTest.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { createCipheriv, createDecipheriv, randomBytes, pbkdf2Sync, hkdfSync } from 'node:crypto';
import { parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository, parseProfileDocument } from '../../../entry/src/main/ets/core/profiles';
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

const providerFixture='hidden-provider-'+'🌍'.repeat(700);
const providerFields=[{key:'temperature',value:0.1},{key:'metadata',value:{fixture:providerFixture,tags:[null,true,3]}}];
const modelFields=[{key:'temperature',value:0.9},{key:'request_id',value:'hidden-model'}];
const capability={supportedEfforts:['low','high'],defaultEffort:'high',defaultEnabled:true,mandatory:false,canDisable:true,supportsBudget:true,maxBudgetTokens:8000};
function androidFieldsFixture(){
  const base=sample(),original=base.providers[0];
  const provider={...original.provider,customBodyJson:JSON.stringify(providerFields)};
  const model={...original.models[0],source:'manual',customBodyJson:JSON.stringify(modelFields),customHeadersJson:'[]',
    contextWindow:128000,contextWindowOverride:512000,maxOutputTokens:65536,maxOutputTokensOverride:8192,
    reasoningCapabilitiesJson:JSON.stringify({supportedEfforts:['low']}),reasoningCapabilitiesOverrideJson:JSON.stringify(capability),
    reasoning:true,reasoningOverride:true,reasoningField:'reasoning_content',apiProtocolOverride:'openai_responses',baseUrlOverride:'https://example.com/alternate'};
  return {...base,providers:[{provider,models:[model]}]};
}
function readFields(doc:unknown){let id=0;return prepareAndroidBackup(JSON.stringify(doc),()=>String(++id));}
test('Android H5/B4 provider and model JSON elements, reasoning and route overrides survive SQLite restore, restart and Android export',async()=>{
  const h=harness();
  try{
    const source=androidFieldsFixture(),plan=readFields(source),first=plan.profiles.profiles[0];
    assert.equal(h.vault.size,0);assert.ok(first.bodyRefs!.length>=3);
    assert.equal(JSON.parse(first.customBody!).metadata.fixture,providerFixture);
    assert.equal(JSON.parse(first.modelBodies![0].json).request_id,'hidden-model');
    await installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows));
    assert.equal(plan.secrets.size,0);
    for(const key of first.bodyRefs!)assert.ok(Buffer.byteLength(h.vault.get(key)!)<=1024);
    const rows=await h.sql.rows('SELECT * FROM documents'),disk=rows.get('profiles')!;
    assert.doesNotMatch(JSON.stringify([...rows]),/hidden-provider|hidden-model|fixture-only|synthetic-only|customBody|modelBodies/);
    const cold=new ProfileRepository({read:async()=>disk,async write(){throw Error('read only');}},h.secrets,()=> 'unused');
    const loaded=await cold.load(),profile=loaded.profiles[0],meta=profile.metadata![0];
    assert.deepEqual(profile.modelBodies,first.modelBodies);assert.equal(profile.customBody,first.customBody);
    assert.equal(meta.protocolOverride,'responses');assert.equal(meta.baseUrlOverride,'https://example.com/alternate');
    assert.equal(meta.contextWindow,512000);assert.equal(meta.maxOutputTokensOverride,8192);assert.equal(meta.reasoningOverride,true);
    assert.deepEqual(meta.reasoningCapabilitiesOverride,capability);
    const json=await writeAndroidBackup(plan.chats,loaded,plan.memory,plan.roles!,h.secrets),out=JSON.parse(json).providers[0];
    assert.deepEqual(JSON.parse(out.provider.customBodyJson),providerFields);
    assert.deepEqual(JSON.parse(out.models[0].customBodyJson),modelFields);
    const original=source.providers[0].models[0];
    for(const key of ['reasoningCapabilitiesJson','reasoningCapabilitiesOverrideJson'] as const)assert.deepEqual(JSON.parse(out.models[0][key]),JSON.parse(original[key]));
    for(const key of ['source','apiProtocolOverride','baseUrlOverride','contextWindow','contextWindowOverride','maxOutputTokens','maxOutputTokensOverride','reasoningField','reasoningOverride'] as const){
      assert.equal(out.models[0][key],original[key]);
    }
    const next=readFields(JSON.parse(json)).profiles.profiles[0];assert.equal(next.customBody,first.customBody);assert.deepEqual(next.modelBodies,first.modelBodies);
    h.vault.delete(first.bodyRefs![0]);await assert.rejects(writeAndroidBackup(plan.chats,loaded,'',[],h.secrets),/BACKUP_REQUEST_BODY_UNSUPPORTED/);
  }finally{h.db.close();}
});
test('H5 supports exactly the four Android model override IDs, with distinct Gemini GenerateContent routing',async()=>{
  const h=harness();
  try{
    for(const [wire,local] of [['openai_responses','responses'],['openai_chat_completions','chat_completions'],['anthropic_messages','anthropic'],['gemini_generate_content','gemini']]){
      const doc=androidFieldsFixture();doc.providers[0].models[0].apiProtocolOverride=wire;
      const plan=readFields(doc),meta=plan.profiles.profiles[0].metadata![0];
      assert.equal(meta.protocolOverride,local);assert.equal(meta.geminiGenerateContent,local==='gemini');
      await installAndroidBackup(plan,h.secrets,async()=>{});
      const out=JSON.parse(await writeAndroidBackup(plan.chats,plan.profiles,'',[],h.secrets));
      assert.equal(out.providers[0].models[0].apiProtocolOverride,wire);
    }
  }finally{h.db.close();}
});
test('invalid bodies and unsupported model fields produce fixed redacted errors before ASSET or SQLite changes',()=>{
  for(const raw of ['{}','invalid','[{"key":"missing"}]','[{"key":"tools","value":"private"}]',
    '[{"key":"k","value":1},{"key":"k","value":2}]','[{"key":"k","value":{"a":1,"a":2}}]',JSON.stringify([{key:'k',value:'密'.repeat(6000)}])]){
    for(const model of [true,false]){
      const source=androidFieldsFixture(),owner=source.providers[0];
      (model?owner.models[0]:owner.provider).customBodyJson=raw;
      assert.throws(()=>readFields(source),{message:'BACKUP_REQUEST_BODY_UNSUPPORTED'});
    }
  }
  for(const patch of [{apiProtocolOverride:'gemini_vertex_ai'},{baseUrlOverride:'https://elsewhere.invalid/private'},
    {customHeadersJson:'[{"name":"X-Token","value":"private"}]'},{maxOutputTokensOverride:-1},{reasoningCapabilitiesOverrideJson:'{"supportedEfforts":["private"]}'}]){
    const source=androidFieldsFixture();Object.assign(source.providers[0].models[0],patch);
    assert.throws(()=>readFields(source),{message:'BACKUP_MODEL_OVERRIDE_UNSUPPORTED'});
  }
});
for(const mode of ['missing-chunk','chunk-write','chunk-read','sqlite-commit'])test('all ASSET chunks roll back on '+mode+' failure',async()=>{
  const h=harness();
  try{
    const plan=readFields(androidFieldsFixture()),second=plan.profiles.profiles[0].bodyRefs![1];
    const store={...h.secrets,async put(key:string,value:string){if(mode==='chunk-write'&&key===second)throw Error('ASSET');await h.secrets.put(key,value);},
      async get(key:string){if(mode==='chunk-read'&&key===second)return 'corrupt';return h.secrets.get(key);}};
    if(mode==='missing-chunk')plan.secrets.delete(second);
    h.faults.commit=mode==='sqlite-commit';
    await assert.rejects(installAndroidBackup(plan,store,rows=>swapBackupRows(h.sql,rows)));
    assert.equal(h.vault.size,0);assert.equal(plan.secrets.size,0);
    assert.equal((await h.sql.rows('SELECT * FROM documents')).get('profiles'),'old');
    assert.equal((await h.sql.rows('SELECT * FROM conversations')).get('old'),'chat');
  }finally{h.db.close();}
});

test('Gemini provider GenerateContent endpoint survives without converting the provider to Interactions',async()=>{
  const h=harness();
  try{
    const doc=androidFieldsFixture(),item=doc.providers[0];
    Object.assign(item.provider,{type:'gemini',endpointMode:'generate_content'});
    Object.assign(item.models[0],{apiProtocolOverride:null,baseUrlOverride:null,source:'remote'});
    const plan=readFields(doc),profile=plan.profiles.profiles[0];
    assert.equal(profile.metadata![0].geminiGenerateContent,true);
    await installAndroidBackup(plan,h.secrets,async()=>{});
    const out=JSON.parse(await writeAndroidBackup(plan.chats,plan.profiles,'',[],h.secrets)).providers[0];
    assert.equal(out.provider.endpointMode,'generate_content');assert.equal(out.models[0].apiProtocolOverride,null);
    assert.equal(out.models[0].source,'remote');
  }finally{h.db.close();}
});

test('Android message swap participates in the document transaction and leaves old migration rows intact',async()=>{
  const h=harness();
  try{
    h.db.exec("CREATE TABLE android_messages(id TEXT PRIMARY KEY,payload TEXT); INSERT INTO android_messages VALUES('prior','persist'); INSERT INTO documents VALUES('conversation_meta','legacy');");
    let fail=true;
    h.sql.replaceConversations=async chats=>{
      const docs=await h.sql.rows('SELECT * FROM documents');
      assert.notEqual(docs.get('profiles'),'old');
      await h.sql.run('DELETE FROM android_messages',[]);
      await h.sql.run('INSERT INTO android_messages VALUES(?,?)',[chats.selectedId,chats.conversations[0].turns[0].reply]);
      if(fail)throw Error('checkpoint failure');
    };
    const run=()=>installAndroidBackup(h.plan(),h.secrets,rows=>swapBackupRows(h.sql,rows));
    await assert.rejects(run(),/checkpoint failure/);
    assert.equal((await h.sql.rows('SELECT * FROM android_messages')).get('prior'),'persist');
    assert.equal((await h.sql.rows('SELECT * FROM documents')).get('profiles'),'old');
    assert.equal(h.vault.size,0);
    fail=false;await run();
    assert.deepEqual([...(await h.sql.rows('SELECT * FROM android_messages'))],[['a','answer']]);
    assert.equal((await h.sql.rows('SELECT * FROM conversations')).get('old'),'chat');
    assert.equal((await h.sql.rows('SELECT * FROM documents')).get('conversation_meta'),'legacy');
  }finally{h.db.close();}
});
