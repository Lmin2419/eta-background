// Ported from app/src/test/kotlin/io/github/mangi/eta/data/repository/EtaBackupRepositoryTest.kt,
// Stage9GroupsBackupTest.kt and EtaBackupStreamingTest.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { createCipheriv, createDecipheriv, randomBytes, pbkdf2Sync, hkdfSync } from 'node:crypto';
import { parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository, parseProfileDocument } from '../../../entry/src/main/ets/core/profiles';
import { prepareAndroidBackup, installAndroidBackup, discardBackupPreview, writeAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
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

import { mkdtempSync, rmSync, writeFileSync, readFileSync, existsSync, renameSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { SqliteConversationConnection } from '../../eta/support/sqliteConversationConnection';
import { RuntimeConversations } from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { conversationContext } from '../../../entry/src/main/ets/core/conversations';
import { attachmentAlias } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { RestoreInput, readAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/streamingRestore';
import { validAvatarPng } from '../../../entry/src/main/ets/core/pang/data/backupImage';
import { BackupJsonStream } from '../../../entry/src/main/ets/core/pang/data/backupJsonStream';
import { streamAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { encryptedBackupSize, MAX_BACKUP_BYTES, readBackup } from '../../../entry/src/main/ets/core/pang/data/backupEncryption';

const tinyPng='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
function streamFixture(bytes:Uint8Array,dir:string){
  const decoder=new TextDecoder('utf-8',{fatal:true});
  let seq=0,records=0,closed=false,requested=0,installed=false;
  const files:{from:string;to:string}[]=[];
  const input:RestoreInput={
    source:{length:bytes.length,async read(at,count){
      requested=Math.max(requested,count);assert.ok(count<=1024*1024);return bytes.slice(at,at+count);
    }},
    uuid:()=> '10000000-0000-4000-8000-'+String(++seq).padStart(12,'0'),
    crypto,decode:(chunk,stream)=>decoder.decode(chunk,{stream}),
    journal:{
      async put(raw){
        assert.doesNotMatch(raw,/synthetic-only|fixture-only/);
        const key=++records;writeFileSync(join(dir,'row'+key),raw);return key;
      },
      async get(slot){return readFileSync(join(dir,'row'+slot),'utf8');},
      async close(){closed=true;for(let n=1;n<=records;n++)rmSync(join(dir,'row'+n));}
    },
    files:{
      async stage(owner,key,data){
        const from=join(dir,'tmp'+files.length),to=join(dir,owner+'_'+attachmentAlias(key));
        files.push({from,to});writeFileSync(from,Buffer.from(data,'base64'));return true;
      },
      async publish(){for(const f of files)renameSync(f.from,f.to);},
      installed(){installed=true;},
      async discard(){if(!installed)for(const f of files)for(const path of [f.from,f.to])rmSync(path,{force:true});}
    }
  };
  return {input,files,status:()=>({records,closed,requested,installed})};
}

test('Android JSON stream accepts arbitrary boundaries, record order and escaped strings and rejects duplicate fields or incomplete records',async()=>{
  const doc={messages:[{content:'问 " } [ ] 🌍',imagesJson:'["a"]'},{content:'b'}],providers:[],format:'eta-backup'};
  for(const step of [1,2,3,7,11,16,71]){
    const seen:unknown[]=[];
    const stream=new BackupJsonStream(async (key,obj)=>{seen.push([key,obj]);});
    const json='\uFEFF'+JSON.stringify(doc);
    for(let i=0;i<json.length;i+=step)await stream.feed(json.slice(i,i+step));
    stream.finish();
    assert.deepEqual(seen,[['messages',doc.messages[0]],['messages',doc.messages[1]],['format','eta-backup']]);
  }
  for(const raw of ['{}{}','{"messages":[{}','{"messages":[{},]}','{"messages":[],"messages":[]}',
    '{"format":1,"fo\\u0072mat":2}','{"messages":[{"id":"a","id":"b"}]}','{"messages":{}}','{"x":1,}']){
    const stream=new BackupJsonStream(async()=>{});
    await assert.rejects(async()=>{await stream.feed(raw);stream.finish();});
  }
});

test('Restore enforces Android 512 MiB plaintext and exact streaming envelope limits before allocation',async()=>{
  assert.equal(MAX_BACKUP_BYTES,536870912);
  let reads=0;
  const source={length:encryptedBackupSize(MAX_BACKUP_BYTES)+1,async read(_at:number,n:number){reads++;return new Uint8Array(n);}};
  await assert.rejects(readBackup(source,'',crypto,async()=>{}),/BACKUP_SIZE/);
  assert.equal(reads,0);
  source.length=MAX_BACKUP_BYTES+1;
  await assert.rejects(readBackup(source,'',crypto,async()=>{}),/BACKUP_SIZE/);
  assert.equal(reads,1);
  source.length=MAX_BACKUP_BYTES;
  await assert.rejects(readBackup(source,'',crypto,async()=>{throw Error('first block');}),/first block/);
});

test('300 encrypted Android conversations, 201 turns, inline image, avatar and checkpoint restore to a real file and reopen',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-backup-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const conversations=Array.from({length:300},(_,n)=>({id:'c'+n,title:'Test '+n,createdAt:1,updatedAt:2,group_id:'g',modelId:'m',thinkingEnabled:true}));
  const messages=conversations.flatMap((c,i)=>Array.from({length:i===0?201:1},(_,j)=>{
    const fields={conversationId:c.id};
    return [
      {...fields,id:'a'+i+'_'+j,type:'assistant',sortIndex:j*2+1,content:i===299?'a'.repeat(33000):'reply '+j},
      {...fields,id:'u'+i+'_'+j,type:'user',sortIndex:j*2,content:'问'.repeat(9000)+i+'_'+j,
        imagesJson:i===0&&j===200?JSON.stringify(['data:image/png;base64,'+tinyPng]):'[]'}
    ];
  }).flat());
  const historyJson=JSON.stringify([{role:'user',content:'question'},{role:'assistant',content:'summary'}]);
  const doc={...sample(),messages,conversations,conversationState:{id:'main',selectedConversationId:'c299'},
    roleplay:{...sample().roleplay,assets:[{characterId:'r',avatarBase64:tinyPng,memoryMd:'remember'}]},
    contextCheckpoints:[{conversationId:'c299',historyJson,journalJson:'[]'}]};
  const plain=new TextEncoder().encode(JSON.stringify(doc)),password='测试备份';
  assert.ok(plain.length>8*1024*1024);
  const encrypted=await encryptBackup(plain,password,crypto);
  const fixture=streamFixture(encrypted,dir);
  const plan=await readAndroidBackup(fixture.input,password);
  assert.deepEqual(plan.skipped,[]);
  assert.equal(plan.inventory.counts.conversations,300);
  assert.equal(plan.inventory.counts.records,1000);
  assert.equal(plan.inventory.counts.checkpoints,1);
  assert.equal(fixture.status().closed,true);
  assert.equal(fixture.status().records,1303); // 300 chats, 1000 messages, checkpoint, character, avatar asset
  assert.ok(fixture.files.every(f=>existsSync(f.from)&&!existsSync(f.to)));
  const path=join(dir,'restore.db'),conn=new SqliteConversationConnection(path);
  const runtime=new RuntimeConversations(conn);
  try{
    conn.native.exec("CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); INSERT INTO documents VALUES('profiles','old')");
    await runtime.prepare();
    const sql:RestoreSql={
      begin(){conn.native.exec('BEGIN');},abort(){conn.native.exec('ROLLBACK');},finish(){conn.native.exec('COMMIT');},
      run:(stmt,args)=>conn.execute(stmt,args),
      rows:async stmt=>new Map((await conn.query(stmt)).map(r=>[String(r.id),String(r.payload)])),
      replaceConversations:doc=>runtime.replaceInTransaction(doc)
    };
    const h=harness();
    try{await installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(sql,rows));}
    finally{h.db.close();}
    assert.equal(fixture.status().installed,true);
  }finally{conn.close();}
  const next=new SqliteConversationConnection(path);
  try{
    const reopened=await new RuntimeConversations(next).open(async()=>{throw Error('must not read old data');});
    assert.equal(reopened.selectedId,'c299');assert.equal(reopened.conversations.length,300);
    const first=reopened.conversations[0],last=reopened.conversations[299];
    assert.equal(first.turns.length,201);
    assert.equal(first.turns[200].request,'问'.repeat(9000)+'0_200');
    assert.equal(last.turns[0].reply.length,33000);
    assert.equal(first.projectId,'g');assert.equal(reopened.projects?.[0].name,'Project');
    assert.equal(conversationContext(last).messages.at(-1)?.content,'summary');
    const alias=attachmentAlias(first.turns[200].attachments![0]);
    assert.equal(readFileSync(join(dir,'c0_'+alias)).toString('base64'),tinyPng);
    const docs=new Map((await next.query('SELECT * FROM documents')).map(r=>[String(r.id),String(r.payload)]));
    const roles=new PangLocalRoleRepository({async read(){return docs.get('pang_local_role_library_v1')!;},async write(){}},()=> '');
    const [role]=await roles.list();
    assert.equal(readFileSync(join(dir,'role_r_'+attachmentAlias(role.avatarKey!))).toString('base64'),tinyPng);
    assert.equal((await roles.notes()).memories[0].memoryMd,'remember');
    assert.equal(docs.get('eta_memory_md'),'fixture memory');
    assert.doesNotMatch(docs.get('profiles')!,/synthetic-only|fixture-only/);
    assert.equal((await next.query("SELECT payload FROM backup_previous_documents WHERE id='profiles'"))[0].payload,'old');
  }finally{next.close();}
});

test('per-item incompatibilities report only category and ordinal and leave working records intact, media rolls back with SQL',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-skip-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const doc=sample(),item=doc.providers[0];
  const model={...item.models[0],id:'bad',modelId:'private',apiProtocolOverride:'gemini_vertex_ai'};
  const input={...doc,providers:[{...item,models:[model,...item.models]},{provider:{id:'bad',authMode:'incompatible'},models:[]}],
    messages:doc.messages.map(m=>m.type==='user'?{...m,imagesJson:JSON.stringify([tinyPng,'file:///private/image'])}:m),
    contextCheckpoints:[{conversationId:'a',historyJson:'[{"role":"tool","content":"private"}]'}]};
  const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(input)),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  assert.equal(plan.inventory.counts.models,1);assert.equal(plan.inventory.counts.providers,1);
  assert.equal(plan.chats.conversations[0].turns[0].reply,'answer');
  assert.equal(plan.chats.conversations[0].turns[0].attachments?.length,1);
  assert.deepEqual(plan.skipped?.map(r=>r.kind).sort(),['attachment','checkpoint','model','provider']);
  assert.doesNotMatch(JSON.stringify(plan.skipped),/private|file:|synthetic-only/);
  const h=harness();
  try{
    h.faults.commit=true;
    await assert.rejects(installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows)));
    assert.equal(h.vault.size,0);
    assert.ok(fixture.files.every(f=>!existsSync(f.from)&&!existsSync(f.to)));
    assert.equal((await h.sql.rows('SELECT * FROM documents')).get('profiles'),'old');
  }finally{h.db.close();}
});

test('a corrupt last tag releases all temporary records before a preview or ASSET write',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-auth-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const bytes=await encryptBackup(new TextEncoder().encode(JSON.stringify({...sample(),ignored:'x'.repeat(1100000)})),'test',crypto);
  bytes[bytes.length-1]^=1;
  const fixture=streamFixture(bytes,dir);
  await assert.rejects(readAndroidBackup(fixture.input,'test'));
  assert.ok(fixture.status().records>0);assert.ok(fixture.status().closed);
  assert.equal(fixture.files.length,0);assert.equal(fixture.status().installed,false);
});

test('Android file references carry no grant on Harmony and report the missing bytes without publishing paths',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-files-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const doc=sample();
  doc.messages[1].content='# Files mentioned by the user:\n\n## Doc.pdf: /private/path/doc.pdf\n\n## My request:\nRead';
  const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(doc)),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  assert.equal(plan.chats.conversations[0].turns[0].request,'[Doc.pdf]\nRead');
  assert.deepEqual(plan.skipped,[{kind:'attachment',index:2}]);
  assert.equal(fixture.files.length,0);
});

test('Android export emits per-record JSON with inline images, character assets and compatible checkpoints',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-roundtrip-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const data=sample();
  const input={...data,roleplay:{...data.roleplay,assets:[{characterId:'r',memoryMd:'story',avatarBase64:tinyPng}]},
    messages:data.messages.map(m=>m.type==='user'?{...m,imagesJson:JSON.stringify([tinyPng])}:m),
    contextCheckpoints:[{conversationId:'a',historyJson:'[{"role":"user","content":"q"},{"role":"assistant","content":"a"}]'}]};
  const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(input)),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  const parts:string[]=[];
  const h=harness();
  try{
    await installAndroidBackup(plan,h.secrets,async()=>{});
    await streamAndroidBackup({
      async write(s){parts.push(s);},
      async image(owner,key,avatar){
        const image=readFileSync(join(dir,owner+'_'+attachmentAlias(key))).toString('base64');
        return avatar?image:'data:image/png;base64,'+image;
      }
    },plan.chats,plan.profiles,plan.memory,plan.roles!,h.secrets,123,plan.notebook);
    assert.ok(parts.length>plan.chats.conversations.length+plan.profiles.profiles.length);
    const saved=JSON.parse(parts.join(''));
    assert.deepEqual(JSON.parse(saved.messages[0].imagesJson),['data:image/png;base64,'+tinyPng]);
    assert.equal(saved.roleplay.assets[0].avatarBase64,tinyPng);
    assert.equal(saved.roleplay.assets[0].memoryMd,'story');
    assert.equal(JSON.parse(saved.contextCheckpoints[0].historyJson)[1].content,'a');
    assert.equal(prepareAndroidBackup(parts.join(''),()=>randomBytes(12).toString('hex')).chats.conversations[0].turns[0].request,'question');
  }finally{h.db.close();}
});

test('bound-only avatars receive fresh private aliases and export without leaking Android paths or Harmony aliases',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-bound-avatar-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const doc=sample();
  const story={characterId:'bound',characterName:'Guide',cardSnapshotJson:'{"name":"Guide"}',
    avatarPath:'/private/elsewhere',avatarKey:'00000000-0000-0000-0000-000000000000.png~foreign.png'};
  const input={...doc,conversations:doc.conversations.map(c=>({...c,roleplayJson:JSON.stringify(story)})),
    roleplay:{characters:[],assets:[{characterId:'bound',avatarBase64:tinyPng}]}};
  const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(input)),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  const alias=plan.chats.conversations[0].story?.avatarKey;
  assert.ok(alias);assert.notEqual(alias,story.avatarKey);
  assert.equal(plan.chats.conversations[1].story?.avatarKey,alias);
  assert.equal(fixture.files.length,1);
  assert.deepEqual(plan.roles,[]);
  const h=harness(),parts:string[]=[];
  try{
    await installAndroidBackup(plan,h.secrets,async()=>{});
    await streamAndroidBackup({async write(s){parts.push(s);},async image(owner,key,avatar){
      assert.equal(owner,'role_bound');assert.equal(key,alias);assert.equal(avatar,true);
      return tinyPng;
    }},plan.chats,plan.profiles,plan.memory,plan.roles!,h.secrets,123,plan.notebook);
    const saved=JSON.parse(parts.join(''));
    assert.equal(saved.roleplay.assets[0].avatarBase64,tinyPng);
    assert.doesNotMatch(saved.conversations[0].roleplayJson,/foreign|private|avatarKey|avatarPath/);
  }finally{h.db.close();}
});

test('Android character PNGs require intact chunks and a bounded valid image header',()=>{
  const bytes=Buffer.from(tinyPng,'base64');
  const padded=Buffer.concat([Buffer.from('x'),bytes,Buffer.from('x')]);
  assert.equal(validAvatarPng(padded.subarray(1,-1)),true);
  for(const i of [0,8,18,32,42,bytes.length-1]){
    const broken=Buffer.from(bytes);broken[i]^=1;
    assert.equal(validAvatarPng(broken),false);
  }
  assert.equal(validAvatarPng(bytes.subarray(0,-12)),false);
  assert.equal(validAvatarPng(bytes.subarray(0,10)),false);
});

test('v6 subagent settings remap the model ID and clear prior child sessions, never running a restored session',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-child-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const input={...sample(),subagentSettings:{modelId:'m',reasoningEffort:'high',maxConcurrent:3,maxSteps:48}};
  const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(input)),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  const expected={enabled:false,profile:'p',model:'demo',effort:'high',maxConcurrent:3,maxSteps:48};
  assert.deepEqual(plan.subagents,expected);
  const h=harness();
  try{
    await h.sql.run("INSERT INTO documents VALUES('subagent_sessions',?)",['prior']);
    await installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows));
    assert.equal((await h.sql.rows('SELECT * FROM backup_previous_documents')).get('subagent_sessions'),'prior');
    const stored=JSON.parse((await h.sql.rows('SELECT * FROM documents')).get('subagent_sessions')!);
    assert.deepEqual(stored,{settings:expected,sessions:[]});
    const output=await writeAndroidBackup(plan.chats,plan.profiles,plan.memory,plan.roles!,h.secrets,123,plan.notebook,plan.subagents);
    assert.deepEqual(prepareAndroidBackup(output,()=>randomBytes(12).toString('hex')).subagents,expected);
    const bad={...input,subagentSettings:{...input.subagentSettings,modelId:'missing',maxConcurrent:20}};
    const again=prepareAndroidBackup(JSON.stringify(bad),()=>randomBytes(12).toString('hex'));
    assert.equal(again.subagents?.profile,'');assert.equal(again.subagents?.maxConcurrent,8);
    assert.deepEqual(again.skipped,[{kind:'settings',index:1}]);
  }finally{h.db.close();}
});

test('restore isolates conflicting records and leaves prior memory intact if the incoming memory is unusable',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-restore-collisions-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const doc=sample(),checkpoint={conversationId:'a',historyJson:'[]'};
  const input={...doc,memoryMd:'字'.repeat(360000),
    messages:[...doc.messages,{...doc.messages[0],content:'conflict'},{...doc.messages[1],id:'duplicate-position'}],
    contextCheckpoints:[checkpoint,checkpoint]};
  const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(input)),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  assert.equal(plan.chats.conversations[0].turns[0].reply,'answer');
  assert.equal(plan.chats.conversations[0].turns.length,1);
  assert.deepEqual(plan.skipped?.map(r=>r.kind).sort(),['checkpoint','memory','message','message']);
  const h=harness();
  try{
    h.db.exec("INSERT INTO documents VALUES('eta_memory_md','keep')");
    await installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows));
    assert.equal((await h.sql.rows('SELECT * FROM documents')).get('eta_memory_md'),'keep');
    assert.ok((await h.sql.rows('SELECT * FROM conversations')).has('a'));
  }finally{h.db.close();}
});

import { backupFailure } from '../../../entry/src/main/ets/core/pang/data/backupFailure';

test('SQLITE_FULL after publishing images rolls back the complete restore and keeps the disk-full cause',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-full-'));
  const h=harness();
  t.after(()=>{h.db.close();rmSync(dir,{recursive:true,force:true});});
  const source=sample();
  const data={...source,memoryMd:'甲'.repeat(300000),
    messages:source.messages.map(m=>m.type==='user'?{...m,imagesJson:JSON.stringify([tinyPng])}:m)};
  const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(data)),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  const pages=Number(h.db.prepare('PRAGMA page_count').get()!.page_count);
  h.db.exec('PRAGMA max_page_count='+(pages+12));
  let writing=false;
  const sql:RestoreSql={...h.sql,async run(stmt,values){
    if(stmt.startsWith('INSERT INTO documents SELECT')){
      writing=true;
      assert.equal(fixture.files.length,1);
      assert.ok(fixture.files.every(f=>existsSync(f.to)));
      assert.ok(h.vault.size>0);
    }
    await h.sql.run(stmt,values);
  }};
  await assert.rejects(installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(sql,rows)),error=>{
    assert.equal((error as {errcode?:number}).errcode,13);
    assert.equal(backupFailure(error),'space');
    return true;
  });
  assert.ok(writing);
  assert.equal(h.vault.size,0);
  assert.equal(plan.secrets.size,0);
  assert.equal(fixture.status().installed,false);
  assert.ok(fixture.files.every(f=>!existsSync(f.from)&&!existsSync(f.to)));
  assert.deepEqual(await h.sql.rows('SELECT * FROM conversations'),new Map([['old','chat']]));
  assert.deepEqual(await h.sql.rows('SELECT * FROM documents'),new Map([['profiles','old'],['unrelated','leave']]));
  h.db.exec('PRAGMA max_page_count=10000');
  await installAndroidBackup(h.plan(),h.secrets,rows=>swapBackupRows(h.sql,rows));
  assert.equal((await h.sql.rows('SELECT * FROM backup_previous_conversations')).get('old'),'chat');
});

test('backup errors distinguish authentication, format, version, changed files, full storage and verification',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-failure-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const encoded=(data:unknown)=>new TextEncoder().encode(JSON.stringify(data));
  const protectedBytes=await encryptBackup(encoded(sample()),'测试',crypto);
  const wrong=streamFixture(protectedBytes,dir);
  await assert.rejects(readAndroidBackup(wrong.input,'输入错误'),error=>backupFailure(error)==='unlock');
  assert.equal(wrong.status().installed,false);
  assert.equal(wrong.status().closed,true);
  const corrupt=streamFixture(encoded(sample()).slice(0,-1),dir);
  await assert.rejects(readAndroidBackup(corrupt.input,''),error=>backupFailure(error)==='format');
  assert.equal(corrupt.status().installed,false);
  assert.equal(corrupt.status().closed,true);
  const newer=streamFixture(encoded({...sample(),schemaVersion:7}),dir);
  await assert.rejects(readAndroidBackup(newer.input,''),error=>backupFailure(error)==='version');
  const full=streamFixture(protectedBytes,dir);
  full.input.journal.put=async()=>{throw Object.assign(new Error('private path'),{code:13900025});};
  await assert.rejects(readAndroidBackup(full.input,'测试'),error=>backupFailure(error)==='space');
  assert.equal(full.status().installed,false);
  assert.equal(full.status().closed,true);
  assert.equal(backupFailure({code:14800029}),'space');
  assert.equal(backupFailure({code:13900028}),'unknown');
  assert.equal(backupFailure(Error('BACKUP_CHANGED')),'changed');
  assert.equal(backupFailure(Error('BACKUP_VERIFY_FAILED')),'verify');
  assert.equal(backupFailure(Error('BACKUP_CLEANUP_FAILED')),'cleanup');
  assert.equal(backupFailure(Error('private path')),'unknown');
});

test('home preview port opens a damaged file, exports actual rows and installs the previously selected backup',async()=>{
  const controller=previewController();
  await controller.initialize();
  const port=controller.ports.backup!,chats=controller.ports.chats;
  assert.equal(port.protectedExport,false);
  const invalid=await port.choose();
  assert.ok(invalid);
  const raw=await port.open!(invalid,'');
  assert.throws(()=>prepareAndroidBackup(raw,()=>randomBytes(8).toString('hex')),error=>backupFailure(error)==='format');
  const id=chats.selectedId;
  const run=await chats.begin(id,'backup sample','demo','preview','chat');
  await chats.finish(id,run.turnId,'completed','保存的回复');
  assert.equal(await port.save(chats.snapshot(),controller.ports.profiles.document,'',controller.ports.subagents!.snapshot()),true);
  const saved=await port.choose();
  assert.ok(saved);
  const source=await port.open!(saved,'');
  const plan=prepareAndroidBackup(source,()=>randomBytes(8).toString('hex'));
  assert.equal(plan.chats.conversations[0].turns[0].reply,'保存的回复');
  await chats.rename(id,'变更后的标题');
  controller.navigate('settings');controller.openSettingsCategory('About');controller.openLinePage('DataBackup');
  await controller.applyAndroidBackup(plan);
  assert.equal(chats.get(id)?.title,'backup sample');
  assert.equal(chats.get(id)?.turns[0].reply,'保存的回复');
});

import { backupFileName, backupFileSuffixes } from '../../../entry/src/main/ets/core/pang/data/backupFile';
import { backupContainer } from '../../../entry/src/main/ets/core/import/backupInventory';

test('Android .eta-backup.enc and .eta-backup.json appear in both pickers, older .json may hold encrypted bytes',async()=>{
  const date=new Date(2026,0,7,5,6,34);
  const plain=backupFileName(date,false),encrypted=backupFileName(date,true);
  assert.equal(plain,'Eta-backup-20260107-0506.eta-backup.json');
  assert.equal(encrypted,'Eta-backup-20260107-0506.eta-backup.enc');
  for(const file of [plain,encrypted,'old.eta-backup','old.json']){
    assert.ok(backupFileSuffixes().some(s=>file.endsWith(s)));
  }
  assert.deepEqual(backupFileSuffixes(),['.json','.enc','.eta-backup']);
  const raw=new TextEncoder().encode(JSON.stringify(sample()));
  assert.equal(backupContainer(raw.subarray(0,8)),'json');
  assert.equal(backupContainer((await encryptBackup(raw,'样本',crypto)).subarray(0,8)),'encrypted');
});

import { restoredCheckpointContext } from '../../../entry/src/main/ets/core/eta/context/legacyContextCheckpoint';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';

test('archive and pin dates and the Android transcript journal survive reopening without replacing model context',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-roundtrip-dates-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const historyJson=JSON.stringify([{role:'user',content:'q'},{role:'assistant',content:'condensed'}]);
  const journalJson=JSON.stringify([{role:'user',content:'q'},{role:'assistant',content:'full journal',unused:'omit this'}]);
  const doc={...sample(),contextCheckpoints:[{conversationId:'a',historyJson,journalJson}]};
  const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(doc)),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  assert.deepEqual(plan.skipped,[]);
  const raw=JSON.stringify(plan.chats),reopened=parseConversationDocument(raw);
  const chat=reopened.conversations[0];
  assert.equal(chat.pinnedAt,1);
  assert.equal(reopened.conversations[1].archivedAt,3);
  assert.deepEqual(restoredCheckpointContext(chat)?.messages,[{role:'user',content:'q'},{role:'assistant',content:'condensed'}]);
  assert.doesNotMatch(raw,/omit this/);
  const parts:string[]=[],h=harness();
  try{
    await installAndroidBackup(plan,h.secrets,async()=>{});
    await streamAndroidBackup({async write(s){parts.push(s);}},reopened,plan.profiles,plan.memory,plan.roles!,h.secrets,123,plan.notebook);
    const saved=JSON.parse(parts.join(''));
    assert.equal(saved.conversations[0].pinned_at,1);
    assert.equal(saved.conversations[0].updatedAt,2);
    assert.equal(saved.conversations[1].archived_at,3);
    assert.equal(JSON.parse(saved.contextCheckpoints[0].historyJson)[1].content,'condensed');
    assert.equal(JSON.parse(saved.contextCheckpoints[0].journalJson)[1].content,'full journal');
  }finally{h.db.close();}
  let current=reopened;
  const repo=new ConversationRepository({read:async()=>{throw Error('legacy');},write:async()=>{throw Error('legacy');},
    readDocument:async()=>current,writeChanges:async(_,after)=>{current=after;}},()=>'new-id',()=>87);
  await repo.load();
  await repo.setListFlag('a','pinned',false);
  assert.equal(repo.get('a')!.pinnedAt,undefined);
  await repo.setListFlag('a','pinned',true);
  assert.equal(repo.get('a')!.pinnedAt,87);
  assert.equal(repo.get('a')!.updatedAt,2);
  await repo.setListFlag('b','archived',false);
  assert.equal(repo.get('b')!.archivedAt,undefined);
  await repo.setListFlag('b','archived',true);
  assert.equal(repo.get('b')!.archivedAt,87);
});

test('a journal with unsupported active fields reports one skipped revision and never enters a model checkpoint',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-roundtrip-journal-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const historyJson=JSON.stringify([{role:'assistant',content:'summary'}]);
  for(const raw of ['not-json',[{role:'tool',content:'hidden'}],[{role:'assistant',content:'hidden',toolCallsJson:'[{}]'}],
      [{role:'user',content:'hidden',contentJson:'[]'}]]){
    const doc={...sample(),contextCheckpoints:[{conversationId:'a',historyJson,journalJson:JSON.stringify(raw)}]};
    const fixture=streamFixture(new TextEncoder().encode(JSON.stringify(doc)),dir);
    const plan=await readAndroidBackup(fixture.input,'');
    assert.deepEqual(plan.skipped?.map(issue=>issue.kind),['revision']);
    assert.ok(plan.chats.conversations[0].modelCheckpoint);
    assert.equal(plan.chats.conversations[0].modelCheckpoint!.journalJson,undefined);
    assert.doesNotMatch(JSON.stringify(plan.chats),/hidden/);
  }
});

test('EtaBackupRepository clears old-version and archived pins and retains nonarchived dates independently of updatedAt',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-archive-pins-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  for(const schemaVersion of [5,6]){
    const source=sample();
    const doc={...source,schemaVersion,conversationGroups:[],conversations:[
      {...source.conversations[0],group_id:undefined,pinned_at:17,updatedAt:23},
      {...source.conversations[1],pinned_at:21,archived_at:29,updatedAt:35}
    ]};
    const raw=JSON.stringify(doc),fixture=streamFixture(new TextEncoder().encode(raw),dir);
    const streamed=await readAndroidBackup(fixture.input,'');
    const parsed=prepareAndroidBackup(raw,()=>randomBytes(12).toString('hex'));
    for(const plan of [streamed,parsed]){
      const [active,archived]=plan.chats.conversations;
      assert.equal(active.pinned,schemaVersion===6);
      assert.equal(active.pinnedAt,schemaVersion===6?17:undefined);
      assert.equal(active.updatedAt,23);
      assert.equal(archived.archived,true);
      assert.equal(archived.archivedAt,29);
      assert.equal(archived.pinned,false);
      assert.equal(archived.pinnedAt,undefined);
      assert.equal(archived.updatedAt,35);
    }
  }
});

test('long Android record IDs retain selection, group, checkpoint, image and messages when local aliases collide',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-android-record-ids-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const d=sample(),owner='会话/'.repeat(120),group='项目'.repeat(135);
  const providerId='服务'.repeat(120),modelId='行'.repeat(221);
  const historyJson=JSON.stringify([{role:'user',content:'q'},{role:'assistant',content:'kept checkpoint'}]);
  const messages=[
    {conversationId:owner,id:'问'.repeat(230),type:'user',sortIndex:0,content:'question',imagesJson:JSON.stringify([tinyPng])},
    {conversationId:owner,id:'restored_message_1',type:'user',sortIndex:1,content:'second'},
    {conversationId:owner,id:'工'.repeat(180),type:'tool',sortIndex:2,content:'tool result',toolName:'web_search'},
    {conversationId:owner,id:'答'.repeat(300),type:'assistant',sortIndex:3,content:'answer'},
    {conversationId:'restored_chat_1',id:'other',type:'user',sortIndex:0,content:'archived'}];
  // Deliberately put messages and checkpoint before the owning chat.
  const doc={messages,contextCheckpoints:[{conversationId:owner,historyJson}],
    format:d.format,schemaVersion:6,exportedAt:123,conversationState:{id:'main',selectedConversationId:owner},
    conversations:[{...d.conversations[0],id:owner,group_id:group,modelId},{...d.conversations[1],id:'restored_chat_1',group_id:'restored_project_1'}],
    conversationGroups:[{...d.conversationGroups[0],id:group},{...d.conversationGroups[0],id:'restored_project_1',name:'Second',sort_order:1}],
    providers:[{provider:{...d.providers[0].provider,id:providerId},models:[{...d.providers[0].models[0],id:modelId,providerId}]}],
    subagentSettings:{modelId},selectedModelId:modelId,selectedProviderId:providerId};
  const raw=JSON.stringify(doc);
  const fixture=streamFixture(new TextEncoder().encode(raw),dir);
  const plan=await readAndroidBackup(fixture.input,'');
  assert.deepEqual(plan.skipped,[]);
  assert.equal(plan.inventory.counts.records,5);
  const whole=prepareAndroidBackup(raw,()=>randomBytes(8).toString('hex'));
  for(const loaded of [whole,plan]){
    const chosen=loaded.profiles.profiles.find(p=>p.id===loaded.profiles.selectedId)!;
    assert.equal(chosen.name,'Demo');
    assert.equal(chosen.model,'demo');
    assert.equal(loaded.subagents?.profile,chosen.id);
    assert.equal(loaded.subagents?.model,'demo');
  }
  const h=harness();
  try{
    await installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows));
    const docs=await h.sql.rows('SELECT * FROM documents'),rows=await h.sql.rows('SELECT * FROM conversations');
    const reopened=parseConversationDocument(JSON.stringify({...JSON.parse(docs.get('conversation_meta')!),
      conversations:Array.from(rows.values(),raw=>JSON.parse(raw))}));
    for(const parsed of [whole.chats,reopened]){
      assert.equal(parsed.conversations.length,2);
      const chat=parsed.conversations.find(c=>c.title==='Test')!,other=parsed.conversations.find(c=>c.title==='Archived')!;
      assert.match(chat.id,/^[A-Za-z0-9_-]{1,128}$/);
      assert.equal(parsed.selectedId,chat.id);
      assert.equal(chat.profileId,plan.profiles.selectedId);
      assert.equal(chat.preferredModel,'demo');
      assert.notEqual(chat.id,other.id);
      assert.notEqual(chat.projectId,other.projectId);
      assert.equal(parsed.projects?.find(p=>p.id===chat.projectId)?.name,'Project');
      assert.equal(parsed.projects?.find(p=>p.id===other.projectId)?.name,'Second');
      assert.deepEqual(chat.turns.map(turn=>turn.request),['question','second']);
      assert.notEqual(chat.turns[0].id,chat.turns[1].id);
      assert.equal(chat.turns[1].steps[0].detail,'tool result');
      assert.equal(chat.turns[1].reply,'answer');
      assert.equal(other.turns[0].request,'archived');
    }
    const selected=reopened.conversations.find(c=>c.id===reopened.selectedId)!;
    assert.equal(restoredCheckpointContext(selected)?.messages[1].content,'kept checkpoint');
    const alias=attachmentAlias(selected.turns[0].attachments![0]);
    assert.equal(readFileSync(join(dir,selected.id+'_'+alias)).toString('base64'),tinyPng);
    assert.throws(()=>prepareAndroidBackup(JSON.stringify({...doc,messages:[...messages,{...messages[0],sortIndex:4}]}),()=>''));
    assert.throws(()=>prepareAndroidBackup(JSON.stringify({...doc,conversationState:{id:'main',selectedConversationId:owner+'x'}}),()=>''));
  }finally{h.db.close();}
});


test('cancel clears provider values before file cleanup, retries once and preserves the previous store',async()=>{
  const h=harness();
  try{
    for(const failures of [0,1,2]){
      const plan=h.plan();
      let attempts=0;
      plan.files={
        stage:async()=>assert.fail('no new images'),
        publish:async()=>assert.fail('no image publication'),
        installed:()=>assert.fail('no install'),
        async discard(){
          assert.equal(plan.secrets.size,0);
          if(++attempts<=failures)throw Error('BACKUP_CLEANUP_FAILED');
        }
      };
      assert.ok(plan.secrets.size>0);
      const pending=discardBackupPreview(plan);
      assert.equal(plan.secrets.size,0);
      if(failures===2)await assert.rejects(pending,e=>backupFailure(e)==='cleanup');
      else await pending;
      assert.equal(attempts,failures===0?1:2);
      assert.equal(h.vault.size,0);
      assert.equal((await h.sql.rows('SELECT * FROM documents')).get('profiles'),'old');
      assert.equal((await h.sql.rows('SELECT * FROM conversations')).get('old'),'chat');
    }
  }finally{h.db.close();}
});

test('an unavailable system service fails closed without a misleading password error',async()=>{
  const bytes=new TextEncoder().encode('backup fixture'),password='temporary fixture password';
  const file=await encryptBackup(bytes,password,crypto);
  const offline:BackupCrypto={...crypto,async segment(){throw Error('BACKUP_CRYPTO_UNAVAILABLE');}};
  await assert.rejects(decryptBackup(file,password,offline),e=>backupFailure(e)==='crypto');
  await assert.rejects(decryptBackup(file,password+'!',crypto),e=>backupFailure(e)==='unlock');
  assert.deepEqual(await decryptBackup(file,password,crypto),bytes);
});

test('restore refuses child runs, unknown status, failed draft flush and concurrent writes without admitting a stale edit',async()=>{
  const c=previewController(true);await c.initialize();
  c.navigate('settings');c.openSettingsCategory('About');assert.equal(c.openLinePage('DataBackup'),true);
  const h=harness(),repo=c.ports.chats,children=c.ports.subagents!,drafts=c.ports.drafts;
  const before=repo.snapshot(),selected=repo.selectedId,flush=drafts.flush.bind(drafts),running=children.hasActiveRuns.bind(children);
  let release=()=>{},notify=()=>{},count=0;
  const entered=new Promise<void>(done=>{notify=done;});
  const stalled=new Promise<void>(done=>{release=done;});
  try{
    c.ports.backup={choose:async()=>null,save:async()=>false,apply:async()=>{count++;notify();await stalled;}};
    children.hasActiveRuns=()=>true;
    await assert.rejects(c.applyAndroidBackup(h.plan()),/BACKUP_ACTIVE/);
    children.hasActiveRuns=()=>{throw Error('unavailable');};
    await assert.rejects(c.applyAndroidBackup(h.plan()),/BACKUP_RUNTIME/);
    children.hasActiveRuns=running;
    drafts.flush=async()=>{throw Error('not durable');};
    await assert.rejects(c.applyAndroidBackup(h.plan()),/BACKUP_PERSISTENCE/);
    drafts.flush=async()=>{await flush();children.hasActiveRuns=()=>true;};
    await assert.rejects(c.applyAndroidBackup(h.plan()),/BACKUP_ACTIVE/);
    children.hasActiveRuns=running;drafts.flush=flush;
    const saving=repo.select(selected);
    await assert.rejects(c.applyAndroidBackup(h.plan()),/BACKUP_PERSISTENCE/);
    await saving;
    assert.equal(count,0);assert.deepEqual(repo.snapshot(),before);
    const pending=c.applyAndroidBackup(h.plan());
    await entered;
    await assert.rejects(repo.select(selected),/BACKUP_PERSISTENCE/);
    await assert.rejects(c.applyAndroidBackup(h.plan()),/BACKUP_PERSISTENCE/);
    assert.deepEqual(repo.snapshot(),before);release();await pending;
    assert.equal(count,1);assert.equal(c.snapshot().busy,false);
    await repo.select(repo.selectedId);
  }finally{release();h.db.close();}
});

test('older savings labels and linked roleplay answer revisions survive model, row and backup ID remapping',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-candidates-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const source=sample(),h=harness();t.after(()=>h.db.close());
  const reply='long_reply_'+('x'.repeat(180));
  const revision={original:'original',candidates:['original','answer'],selected:1};
  const bindings={links:{[reply]:{transcriptMessageId:'transcript'}},revisions:{[reply]:revision}};
  const roleplayJson=JSON.stringify({characterId:'r',characterName:'Guide',cardSnapshotJson:'{}'});
  const input={...source,conversations:[{...source.conversations[0],roleplayJson,revisionsJson:JSON.stringify(bindings)}],
    messages:source.messages.map(message=>message.type==='assistant'?{...message,id:reply,savingsModelName:'Legacy',savingsDefaultModelId:'m'}:message)};
  const reader=(data:unknown)=>readAndroidBackup(streamFixture(new TextEncoder().encode(JSON.stringify(data)),dir).input,'');
  const plan=await reader(input);
  assert.ok(!plan.skipped?.length,JSON.stringify(plan.skipped));
  const first=plan.chats.conversations[0].turns[0];
  assert.equal(first.savingsModelName,'Legacy');assert.equal(first.savingsDefaultModelId,'p:demo');
  assert.deepEqual(first.replyCandidates,revision);
  await installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows));
  const exported=await writeAndroidBackup(plan.chats,plan.profiles,plan.memory,plan.roles!,h.secrets);
  const output=JSON.parse(exported),visible=output.messages.find((m:{type:string})=>m.type==='assistant');
  assert.equal(visible.savingsDefaultModelId,output.providers[0].models[0].id);
  assert.deepEqual(JSON.parse(output.conversations[0].revisionsJson).revisions[visible.id],revision);
  assert.ok(JSON.parse(output.contextCheckpoints[0].historyJson).some((m:{messageId:string})=>m.messageId===visible.id));
  const reopened=prepareAndroidBackup(exported,()=>randomBytes(12).toString('hex'));
  assert.deepEqual(reopened.chats.conversations[0].turns[0].replyCandidates,revision);
  assert.equal(reopened.chats.conversations[0].turns[0].savingsDefaultModelId,'p:demo');
  const restored=await reader(output);
  assert.deepEqual(restored.chats.conversations[0].turns[0].replyCandidates,revision);
  const bad={...input,conversations:[{...input.conversations[0],revisionsJson:JSON.stringify({...bindings,revisions:{[reply]:{...revision,selected:8}}})}]};
  const invalid=await reader(bad);
  assert.deepEqual(invalid.skipped?.map(issue=>issue.kind),['revision']);
  assert.equal(invalid.chats.conversations[0].turns[0].replyCandidates,undefined);
  assert.equal(invalid.chats.conversations[0].turns[0].reply,'answer');
  assert.throws(()=>prepareAndroidBackup(JSON.stringify(bad),()=>randomBytes(8).toString('hex')));
});

test('assistant metadata survives cold read, Android export and a fresh streaming restore on the same reply',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pang-answer-fields-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const read=(raw:string)=>readAndroidBackup(streamFixture(new TextEncoder().encode(raw),dir).input,'');
  const h=harness();t.after(()=>h.db.close());
  const seed=sample(),source={url:'https://example.org/guide',title:'Guide'};
  const revision={original:'earlier answer',candidates:['earlier answer','answer'],selected:1};
  const roleplayJson=JSON.stringify({characterId:'r',characterName:'Guide',cardSnapshotJson:'{}'});
  const plan=await read(JSON.stringify({...seed,conversations:[{...seed.conversations[0],roleplayJson}]}));
  const turn=plan.chats.conversations[0].turns[0];
  turn.sources=[source];turn.reviewFailures=2;turn.retryRounds=[1,2];turn.reasoning='checked';turn.reasoningSeconds=7;
  turn.replyCandidates=revision;turn.savingsModelName='Legacy';turn.savingsDefaultModelId='p:demo';
  const cold=parseConversationDocument(JSON.stringify(plan.chats));
  await installAndroidBackup(plan,h.secrets,rows=>swapBackupRows(h.sql,rows));
  const restored=await read(await writeAndroidBackup(cold,plan.profiles,plan.memory,plan.roles!,h.secrets));
  assert.ok(!restored.skipped?.length,JSON.stringify(restored.skipped));
  for(const chats of [cold,restored.chats]){
    const row=chats.conversations[0].turns[0];
    assert.deepEqual(row.sources,[source]);assert.deepEqual(row.replyCandidates,revision);
    assert.equal(row.reviewFailures,2);assert.deepEqual(row.retryRounds,[1,2]);
    assert.equal(row.reasoning,'checked');assert.equal(row.reasoningSeconds,7);
    assert.equal(row.savingsModelName,'Legacy');assert.equal(row.savingsDefaultModelId,'p:demo');
  }
});
