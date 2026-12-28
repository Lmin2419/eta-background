import test from 'node:test';
import assert from 'node:assert/strict';
import { BACKUP_PREVIEW_MAX_BYTES, inspectBackupJson } from '../../../entry/src/main/ets/core/import/backupInventory';
import { MAX_BACKUP_BYTES } from '../../../entry/src/main/ets/core/pang/data/backupEncryption';
import { inspectAndroidInventory } from '../../../entry/src/main/ets/core/import/streamBackupInventory';

function inspect(raw:string){
  const bytes=new TextEncoder().encode(raw);
  const decoder=new TextDecoder('utf-8',{fatal:true});
  let next=0;
  return inspectAndroidInventory({length:bytes.length,async read(offset,count){
    assert.equal(offset,next);
    assert.ok(count>0&&count<=65536);
    next+=count;
    return bytes.slice(offset,next);
  }},(part,more)=>decoder.decode(part,{stream:more}),()=>true);
}

const sample={
  messages:[{id:'q',type:'user',content:'合成消息',conversationId:'c',sortIndex:0}],
  roleplay:{assets:[],characters:[{id:'r',name:'合成角色'}]},
  conversations:[{id:'c',title:'合成标题',group_id:'g'}],conversationState:{selectedConversationId:'c'},
  selectedProviderId:'p',selectedModelId:'m',
  providers:[{provider:{id:'p',apiKey:'合成密钥'},models:[{id:'m',providerId:'p'}]}],
  conversationGroups:[{id:'g',name:'合成分组'}],contextCheckpoints:[{conversationId:'c'}],
  exportedAt:2,format:'eta-backup',schemaVersion:6
};

test('streaming inventory checks references after unordered rows and distinguishes empty and absent lists',async()=>{
  for(const value of [sample,{format:'eta-backup',schemaVersion:1,exportedAt:2},
    {format:'eta-backup',schemaVersion:2,exportedAt:2,conversations:[],providers:[],roleplay:{assets:[]}}]){
    const raw=JSON.stringify(value);
    const result=await inspect(raw);
    assert.equal(result?.status,'metadata');
    assert.deepEqual(result,inspectBackupJson(raw));
    assert.ok(!JSON.stringify(result).includes('合成'));
  }
});

test('large Android inventories span UTF-8 chunks and exceed the legacy bytes, row and conversation limits',async()=>{
  const conversations=Array.from({length:1001},(_,i)=>({id:'c'+i,title:'旧标题'}));
  const messages=Array.from({length:20001},(_,i)=>({id:'m'+i,conversationId:'c'+(i%1001),sortIndex:i,
    type:'user',content:'跨块😀'.repeat(40)}));
  const raw=JSON.stringify({messages,conversations,exportedAt:1,format:'eta-backup',schemaVersion:6});
  assert.ok(Buffer.byteLength(raw)>BACKUP_PREVIEW_MAX_BYTES);
  const result=await inspect(raw);
  assert.equal(result?.status,'metadata');
  if(result?.status==='metadata'){
    assert.equal(result.counts.conversations,1001);
    assert.equal(result.counts.records,20001);
    assert.equal(result.counts.checkpoints,null);
  }
});

test('missing parent, repeated sort position, non-string content and duplicate root key are rejected',async()=>{
  for(const patch of [{messages:[...sample.messages,{...sample.messages[0],id:'other'}]},
    {messages:[{...sample.messages[0],content:false}]},{conversationGroups:[]},
    {providers:[{provider:{id:'p'},models:[{id:'m',providerId:'bad'}]}]},
    {conversationState:{selectedConversationId:'missing'}},{roleplay:{assets:[{characterId:'a'},{characterId:'a'}]}}]){
    assert.deepEqual(await inspect(JSON.stringify({...sample,...patch})),{status:'invalid'});
  }
  assert.deepEqual(await inspect('{"format":"eta-backup","for\\u006dat":"eta-backup"}'),{status:'invalid'});
  assert.deepEqual(await inspect(JSON.stringify({...sample,schemaVersion:7})),{status:'unsupported'});
});

test('cancel, short read, malformed encoding and files over Android maximum cannot report inventory',async()=>{
  let active=true,reads=0;
  const result=await inspectAndroidInventory({length:65537,async read(_offset,n){
    reads++;active=false;return new Uint8Array(n);
  }},()=>{throw Error('cancelled');},()=>active);
  assert.equal(result,null);
  assert.equal(reads,1);
  const never=async()=>{reads++;throw Error('unexpected read');};
  assert.deepEqual(await inspectAndroidInventory({length:MAX_BACKUP_BYTES+1,read:never},()=>'',()=>true),{status:'too-large'});
  assert.equal(reads,1);
  assert.deepEqual(await inspectAndroidInventory({length:8,read:async()=>new Uint8Array(7)},()=>'{}',()=>true),{status:'invalid'});
  assert.deepEqual(await inspectAndroidInventory({length:1,read:async()=>new Uint8Array([255])},
    b=>new TextDecoder('utf-8',{fatal:true}).decode(b),()=>true),{status:'invalid'});
});
