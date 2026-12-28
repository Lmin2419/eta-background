// Interop with Android EtaBackupRepository + EtaBackupJsonStreams @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { createCipheriv, createDecipheriv, randomBytes, pbkdf2Sync, hkdfSync, randomUUID } from 'node:crypto';
import { mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { SqliteConversationConnection } from '../eta/support/sqliteConversationConnection';
import type { SqlRow, SqlValue } from '../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { backupContainer } from '../../entry/src/main/ets/core/import/backupInventory';
import { inspectAndroidInventory } from '../../entry/src/main/ets/core/import/streamBackupInventory';
import { RuntimeConversations, readBackupPayloads } from '../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { BackupCrypto, encryptBackup } from '../../entry/src/main/ets/core/pang/data/backupEncryption';
import { installAndroidBackup, streamAndroidBackup } from '../../entry/src/main/ets/core/pang/data/androidBackup';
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
