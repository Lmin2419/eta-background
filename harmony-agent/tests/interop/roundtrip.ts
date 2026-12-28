// Interop with Android EtaBackupRepository + EtaBackupJsonStreams @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { createCipheriv, createDecipheriv, randomBytes, pbkdf2Sync, hkdfSync, randomUUID } from 'node:crypto';
import { openSync, readSync, closeSync, statSync, fstatSync, appendFileSync, mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { SqliteConversationConnection } from '../eta/support/sqliteConversationConnection';
import type { SqlRow, SqlValue } from '../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { PangTextReader } from '../../entry/src/main/ets/core/import/pangTextReader';
import { backupContainer } from '../../entry/src/main/ets/core/import/backupInventory';
import { inspectAndroidInventory } from '../../entry/src/main/ets/core/import/streamBackupInventory';
import { RuntimeConversations, readBackupPayloads } from '../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { BackupCrypto, encryptBackup, MAX_BACKUP_BYTES } from '../../entry/src/main/ets/core/pang/data/backupEncryption';
import { installAndroidBackup, streamAndroidBackup } from '../../entry/src/main/ets/core/pang/data/androidBackup';
import { backupFailure } from '../../entry/src/main/ets/core/pang/data/backupFailure';
import { readAndroidBackup } from '../../entry/src/main/ets/core/pang/data/streamingRestore';
import { swapBackupRows } from '../../entry/src/main/ets/core/pang/data/restoreRows';
import { attachmentAlias } from '../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { parseProfileDocument } from '../../entry/src/main/ets/core/profiles';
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
class PagedConnection extends SqliteConversationConnection {
  pages=0;
  queryCommitted(sql:string,values:SqlValue[]):SqlRow[]{
    if(sql.includes('FROM conversation_messages')){
      assert.ok(values.length>=1&&values.length<=128);
      this.pages++;
    }
    return this.native.prepare(sql).all(...values).map(row=>({...row})) as SqlRow[];
  }
}
const root=process.argv[2],password='合成测试🪁';
for(const schema of [1,2,3,4,5,6])for(const encrypted of [false,true]){
  const file='android'+schema+(encrypted?'.enc':'.json');
  const dir=join(root,'restore-'+file);
  mkdirSync(dir);
  const bytes=readFileSync(join(root,file));
  assert.equal(backupContainer(bytes.subarray(0,8)),encrypted?'encrypted':'json');
  if(!encrypted){
    if(schema===6){
      const reader=new PangTextReader(),utf8=new TextDecoder('utf8',{fatal:true});
      for(let i=0;i<bytes.length;i+=65536){
        const part=bytes.subarray(i,i+65536);
        await reader.feed(utf8.decode(part,{stream:i+part.length<bytes.length}),part.length);
      }
      const [preview]=reader.pages();
      assert.deepEqual(preview.counts,{conversations:2,messages:142,omitted:0});
      assert.equal(preview.conversations[0].messages[139].text,'文'.repeat(5500)+'回复 69');
      assert.equal(preview.conversations[1].messages[1].text,'早上好');
    }
    const inspectDecoder=new TextDecoder('utf-8',{fatal:true});
    const inventory=await inspectAndroidInventory({
      length:bytes.length,read:async(at,size)=>bytes.subarray(at,at+size)
    },(part,stream)=>inspectDecoder.decode(part,{stream}),()=>true);
    assert.equal(inventory?.status,'metadata');
    if(inventory?.status==='metadata'){
      assert.equal(inventory.schema,schema);
      assert.equal(inventory.counts.records,142);
      assert.equal(inventory.counts.conversations,2);
    }
  }
  const decoder=new TextDecoder('utf-8',{fatal:true});
  const images:{from:string;to:string}[]=[];
  let slots=0;
  const plan=await readAndroidBackup({
    source:{length:bytes.length,async read(at,size){return bytes.subarray(at,at+size);}},
    crypto,uuid:randomUUID,decode:(chunk,stream)=>decoder.decode(chunk,{stream}),
    journal:{
      async put(raw){const n=++slots;writeFileSync(join(dir,'row'+n),raw);return n;},
      async get(slot){return readFileSync(join(dir,'row'+slot),'utf8');},
      async close(){for(let i=1;i<=slots;i++)rmSync(join(dir,'row'+i));}
    },
    files:{
      async stage(owner,key,data){
        const from=join(dir,'stage'+images.length),to=join(dir,owner+'_'+attachmentAlias(key));
        writeFileSync(from,Buffer.from(data,'base64'));images.push({from,to});return true;
      },
      async publish(){for(const item of images)renameSync(item.from,item.to);},
      installed(){},
      async discard(){for(const item of images)for(const path of [item.from,item.to])rmSync(path,{force:true});}
    }
  },encrypted?password:'');
  assert.equal(plan.inventory.schema,schema);
  assert.equal(plan.inventory.counts.records,142);
  assert.deepEqual(plan.skipped,[]);
  const vault=new Map<string,string>();
  const secrets={async put(k:string,v:string){vault.set(k,v);},async get(k:string){return vault.get(k)||'';},async remove(k:string){vault.delete(k);}};
  const path=join(dir,'assistant.db');
  const sql=new SqliteConversationConnection(path);
  sql.native.exec('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
  const target=new RuntimeConversations(sql);
  await target.prepare();
  try{
    await installAndroidBackup(plan,secrets,rows=>swapBackupRows({
      begin(){sql.native.exec('BEGIN');},
      run:(q,params)=>sql.execute(q,params),
      rows:q=>readBackupPayloads(sql,q),
      replaceConversations:doc=>target.replaceInTransaction(doc),
      finish(){sql.native.exec('COMMIT');},
      abort(){sql.native.exec('ROLLBACK');}
    },rows));
  }finally{sql.close();}
  const eager=new SqliteConversationConnection(path);
  const full=await new RuntimeConversations(eager).open(async()=>{throw Error('unexpected fallback');})
    .finally(()=>eager.close());
  const after=new PagedConnection(path);
  try{
    const doc=await new RuntimeConversations(after).open(async()=>{throw Error('unexpected fallback');});
    assert.equal(after.pages,0);
    assert.deepEqual(JSON.parse(JSON.stringify(doc)),JSON.parse(JSON.stringify(full)));
    assert.equal(after.pages,3); // 140 rows in one conversation and 2 in another.
    const persisted=await readBackupPayloads(after,'SELECT id,payload FROM documents');
    const profiles=parseProfileDocument(persisted.get('profiles')!);
    assert.equal(profiles.profiles[0].model,'demo');
    assert.equal(doc.selectedId,'c1');
    assert.equal(doc.conversations.length,2);
    const [chat,role]=doc.conversations;
    assert.equal(role.archived,true);
    assert.equal(role.turns[0].request,'你好');
    assert.equal(role.turns[0].reply,'早上好');
    assert.equal(chat.turns.length,70);
    for(const [i,turn] of chat.turns.entries()){
      assert.equal(turn.request,'问题 '+i);
      assert.equal(turn.reply,'文'.repeat(5500)+'回复 '+i);
      assert.equal(turn.usage?.input,6);
      assert.equal(turn.usage?.output,7);
    }
    assert.equal(persisted.get('eta_memory_md'),'备份记忆');
    assert.equal(images.length,schema===6?2:1);
    for(const item of images)assert.deepEqual(readFileSync(item.to),readFileSync(join(root,'image.png')));
    assert.equal(chat.turns[0].attachments?.length,1);
    if(schema===6){
      assert.equal(chat.pinned,true);
      assert.equal(chat.pinnedAt,4);
      assert.equal(chat.updatedAt,2);
      assert.equal(chat.projectId,'g1');
      assert.equal(doc.projects?.[0].instructions,'使用中文');
      assert.equal(role.story?.characterId,'role1');
      assert.equal(plan.roles?.[0].name,'讲解员');
      assert.equal(plan.notebook?.persona.name,'旅行者');
      const parts:string[]=[];
      await streamAndroidBackup({
        async write(s){parts.push(s);},
        async image(owner,key,avatar){
          const png=readFileSync(join(dir,owner+'_'+attachmentAlias(key))).toString('base64');
          return avatar?png:'data:image/png;base64,'+png;
        }
      },doc,profiles,plan.memory,plan.roles!,secrets,123,plan.notebook,plan.subagents);
      const output=new TextEncoder().encode(parts.join(''));
      writeFileSync(join(root,encrypted?'harmony.enc':'harmony.json'),encrypted?await encryptBackup(output,password,crypto):output);
    }else{
      assert.equal(chat.projectId,undefined);
      assert.equal(role.story,undefined);
    }
    console.log('PANG imported and reopened '+file+', verified 142 messages');
  }finally{after.close();}
}

async function installFile(plan:Awaited<ReturnType<typeof readAndroidBackup>>,path:string){
  const vault=new Map<string,string>();
  const secrets={async put(k:string,v:string){vault.set(k,v);},async get(k:string){return vault.get(k)||'';},async remove(k:string){vault.delete(k);}};
  const sql=new SqliteConversationConnection(path);
  try{
    sql.native.exec('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
    const target=new RuntimeConversations(sql);
    await target.prepare();
    await installAndroidBackup(plan,secrets,rows=>swapBackupRows({
      begin(){sql.native.exec('BEGIN');},
      run:(q,params)=>sql.execute(q,params),
      rows:q=>readBackupPayloads(sql,q),
      replaceConversations:doc=>target.replaceInTransaction(doc),
      finish(){sql.native.exec('COMMIT');},
      abort(){sql.native.exec('ROLLBACK');}
    },rows));
  }finally{sql.close();}
  return secrets;
}

// Large Android exporter case. Keep the source and the destination file-based;
// never manufacture or reserialize the Android input inside TypeScript.
async function largeRoundtrip():Promise<void>{
  const dir=join(root,'restore-large'),path=join(dir,'assistant.db'),file=join(root,'android-large.json');
  mkdirSync(dir);
  const fd=openSync(file,'r'),length=fstatSync(fd).size;
  assert.ok(length>64*1024*1024);
  let consumed=0,reads=0;
  const source={length,async read(at:number,size:number){
    assert.equal(at,consumed);
    if(!reads++)assert.equal(size,65);
    else{assert.equal(size,Math.min(length-at,1024*1024));consumed+=size;}
    const part=Buffer.allocUnsafe(size);
    assert.equal(readSync(fd,part,0,size,at),size);
    return part;
  }};
  const decoder=new TextDecoder('utf-8',{fatal:true});
  let slots=0;
  const plan=await readAndroidBackup({
    source,crypto,uuid:randomUUID,decode:(chunk,stream)=>decoder.decode(chunk,{stream}),
    journal:{
      async put(raw){const n=++slots;writeFileSync(join(dir,'row'+n),raw);return n;},
      async get(slot){return readFileSync(join(dir,'row'+slot),'utf8');},
      async close(){for(let i=1;i<=slots;i++)rmSync(join(dir,'row'+i));}
    },
    files:{async stage(){throw Error('unexpected media');},async publish(){},installed(){},async discard(){}}
  },'').finally(()=>closeSync(fd));
  assert.equal(consumed,length);
  assert.equal(reads,1+Math.ceil(length/(1024*1024)));
  assert.deepEqual(plan.skipped,[]);
  assert.equal(plan.inventory.counts.records,132);
  assert.equal(plan.inventory.counts.checkpoints,1);
  const secrets=await installFile(plan,path);
  const db=new PagedConnection(path);
  try{
    const doc=await new RuntimeConversations(db).open(async()=>{throw Error('unexpected fallback');});
    assert.equal(db.pages,0);
    assert.equal(doc.conversations.length,1);
    const chat=doc.conversations[0];
    assert.equal(chat.archivedAt,7);
    assert.equal(chat.pinnedAt,undefined);
    assert.equal(chat.pinned,false);
    assert.equal(chat.updatedAt,9);
    assert.equal(chat.turns.length,66);
    const body='首行😀\n"\\\t'+'x'.repeat(512*1024);
    for(const [i,turn] of chat.turns.entries()){
      assert.ok(turn.request===body+String(2*i));
      assert.ok(turn.reply===body+String(2*i+1));
    }
    assert.equal(db.pages,2);
    const documents=await readBackupPayloads(db,'SELECT id,payload FROM documents');
    const profiles=parseProfileDocument(documents.get('profiles')!);
    const out=join(root,'harmony-large.json');
    await streamAndroidBackup({async write(value){appendFileSync(out,value);}},doc,profiles,plan.memory,
      plan.roles!,secrets,123,plan.notebook,plan.subagents);
    assert.ok(statSync(out).size>64*1024*1024);
    console.log('PANG large import, cold reopen and export OK: '+length+' bytes, 132 records, '+db.pages+' pages');
  }finally{db.close();}
}
await largeRoundtrip();


async function longIdRoundtrip():Promise<void>{
  const dir=join(root,'restore-ids'),path=join(dir,'assistant.db');
  mkdirSync(dir);
  const input=readFileSync(join(root,'android-ids.json'));
  const source={length:input.length,async read(at:number,size:number){return input.subarray(at,at+size);}};
  const decoder=new TextDecoder('utf-8',{fatal:true});
  const decode=(chunk:Uint8Array,stream:boolean)=>decoder.decode(chunk,{stream});
  const inventory=await inspectAndroidInventory(source,decode,()=>true);
  assert.equal(inventory?.status,'metadata');
  const spool:string[]=[];
  let image='';
  const plan=await readAndroidBackup({
    source,crypto,uuid:randomUUID,decode,
    journal:{async put(s){return spool.push(s)-1;},async get(i){return spool[i];},async close(){spool.length=0;}},
    files:{
      async stage(owner,key,data){
        assert.match(owner,/^[A-Za-z0-9_-]{1,128}$/);
        image=join(dir,owner+'_'+attachmentAlias(key));
        writeFileSync(image+'.tmp',Buffer.from(data,'base64'));
        return true;
      },
      async publish(){renameSync(image+'.tmp',image);},installed(){},async discard(){rmSync(image+'.tmp',{force:true});}
    }
  },'');
  assert.deepEqual(plan.skipped,[]);
  const secrets=await installFile(plan,path);
  const db=new PagedConnection(path);
  try{
    const doc=await new RuntimeConversations(db).open(async()=>{throw Error('unexpected fallback');});
    assert.equal(db.pages,0);
    assert.equal(doc.conversations.length,1);
    const chat=doc.conversations[0];
    assert.equal(doc.selectedId,chat.id);
    assert.equal(chat.projectId,doc.projects?.[0].id);
    assert.equal(doc.projects?.[0].instructions,'使用中文');
    assert.equal(chat.preferredModel,'demo');
    assert.equal(chat.turns[0].request,'你好');
    assert.equal(chat.turns[0].reply,'原答复');
    assert.equal(db.pages,1);
    assert.deepEqual(chat.modelCheckpoint?.sourceTurnIds,[chat.turns[0].id]);
    const persisted=await readBackupPayloads(db,'SELECT id,payload FROM documents');
    const profiles=parseProfileDocument(persisted.get('profiles')!);
    assert.equal(chat.profileId,profiles.selectedId);
    const out=join(root,'harmony-ids.json');
    await streamAndroidBackup({
      async write(s){appendFileSync(out,s);},
      async image(owner,key){
        assert.equal(image,join(dir,owner+'_'+attachmentAlias(key)));
        assert.deepEqual(readFileSync(image),readFileSync(join(root,'image.png')));
        return 'data:image/png;base64,'+readFileSync(image).toString('base64');
      }
    },doc,profiles,plan.memory,plan.roles!,secrets,123,plan.notebook,plan.subagents);
    console.log('PANG long IDs inspection, install, cold reopen and export OK');
  }finally{db.close();}
}
await longIdRoundtrip();

// Mirror Main.kt's JsonTail around the same original v6 file. Only the byte
// boundary is exercised here. The independent large-message case is unchanged.
async function inputByteLimit():Promise<void>{
  const bytes=readFileSync(join(root,'android6.json'));
  const dir=join(root,'restore-byte-limit'),path=join(dir,'assistant.db');
  mkdirSync(dir);
  assert.equal(MAX_BACKUP_BYTES,536870912);
  for(const [length,damaged] of [[MAX_BACKUP_BYTES,false],[MAX_BACKUP_BYTES,true],[MAX_BACKUP_BYTES+1,false]] as const){
    let consumed=0,reads=0,closed=false,discarded=false;
    const decoder=new TextDecoder('utf-8',{fatal:true}),spool:string[]=[];
    const images:string[]=[];
    const load=readAndroidBackup({
      source:{length,async read(at,size){
        assert.equal(at,consumed);
        if(reads++===0)assert.equal(size,65);
        else{assert.equal(size,1024*1024);consumed+=size;}
        const part=Buffer.alloc(size,0x20);
        if(at<bytes.length)bytes.copy(part,0,at,Math.min(at+size,bytes.length));
        if(damaged&&at+size===length)part[size-1]=0x21;
        return part;
      }},
      crypto,uuid:randomUUID,decode:(chunk,stream)=>decoder.decode(chunk,{stream}),
      journal:{
        async put(raw){return spool.push(raw)-1;},async get(index){return spool[index];},
        async close(){spool.length=0;closed=true;}
      },
      files:{
        async stage(owner,key,data){
          const image=join(dir,owner+'_'+attachmentAlias(key));
          writeFileSync(image+'.tmp',Buffer.from(data,'base64'));images.push(image);return true;
        },
        async publish(){for(const image of images)renameSync(image+'.tmp',image);},
        installed(){},
        async discard(){for(const image of images)rmSync(image+'.tmp',{force:true});discarded=true;}
      }
    },'');
    if(damaged||length>MAX_BACKUP_BYTES){
      await assert.rejects(load,e=>backupFailure(e)===(damaged?'format':'size'));
      assert.ok(discarded);
      assert.equal(images.length,0);
    }else{
      const plan=await load;
      assert.deepEqual(plan.skipped,[]);
      assert.equal(plan.inventory.counts.records,142);
      assert.equal(plan.roles?.[0].name,'讲解员');
      await installFile(plan,path);
      assert.equal(images.length,2);
      for(const image of images)assert.deepEqual(readFileSync(image),readFileSync(join(root,'image.png')));
      assert.equal(discarded,false);
    }
    assert.equal(closed,true);
    assert.equal(spool.length,0);
    assert.equal(consumed,length===MAX_BACKUP_BYTES?length:0);
    assert.equal(reads,length===MAX_BACKUP_BYTES?513:1);
  }
  const db=new PagedConnection(path);
  try{
    const doc=await new RuntimeConversations(db).open(async()=>{throw Error('unexpected fallback');});
    assert.equal(db.pages,0);
    assert.equal(doc.selectedId,'c1');
    assert.equal(doc.conversations.length,2);
    const [chat,role]=doc.conversations;
    assert.equal(chat.turns.length,70);
    for(const [i,turn] of chat.turns.entries()){
      assert.equal(turn.request,'问题 '+i);
      assert.equal(turn.reply,'文'.repeat(5500)+'回复 '+i);
      assert.equal(turn.usage?.input,6);
      assert.equal(turn.usage?.output,7);
    }
    assert.equal(role.story?.characterId,'role1');
    assert.equal(role.turns[0].request,'你好');
    assert.equal(role.turns[0].reply,'早上好');
    assert.equal(db.pages,3);
    console.log('PANG byte limit OK: source='+bytes.length+', 512 blocks with JSON whitespace, 142 messages after cold reopen, bad last byte and one-byte overflow rejected');
  }finally{db.close();}
}
await inputByteLimit();
