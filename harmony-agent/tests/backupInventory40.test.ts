import test from 'node:test';
import assert from 'node:assert/strict';
import { backupContainer, inspectBackupJson, BACKUP_PREVIEW_MAX_BYTES } from '../entry/src/main/ets/core/import/backupInventory';
import { crc32, prepareBackup } from '../entry/src/main/ets/core/backup';
const emptyExtensions=()=>({version:1 as const,skills:[],roles:[],mcp:[],apps:[],roleSelections:{},secondaryProfileId:'',subtasks:false});
const fixture=(schema=6)=>({format:'eta-backup',schemaVersion:schema,exportedAt:1,
  providers:[{provider:{id:'p',apiKey:'synthetic-not-for-output'},models:[{id:'m',providerId:'p',modelId:'model-fixture'}]}],
  conversations:[{id:'c',title:'Private synthetic title',group_id:'g'}],conversationGroups:[{id:'g',name:'synthetic group',working_dir_path:'/private/fixture'}],
  messages:[{id:'message',conversationId:'c',sortIndex:0,type:'user',content:'synthetic hidden body',imagesJson:'["/private/fixture"]'}],
  contextCheckpoints:[{conversationId:'c',historyJson:'synthetic omitted'}],memoryMd:'synthetic memory',
  roleplay:{characters:[{id:'ch'}],assets:[{characterId:'ch',avatarBase64:'deliberately not decoded'}]}});
test('Android schema 6 inventory yields only counts; older missing fields unknown and future rejected',()=>{
 const value=inspectBackupJson(JSON.stringify(fixture()));
 assert.deepEqual(value,{status:'metadata',source:'pang',schema:6,counts:{conversations:1,records:1,projects:1,providers:1,models:1,checkpoints:1,characters:1,assets:1,workspaceFiles:null,verifiedWorkspaceBytes:null}});
 assert.ok(!JSON.stringify(value).includes('synthetic'));
 const old=inspectBackupJson(JSON.stringify({format:'eta-backup',schemaVersion:1,exportedAt:1}));
 assert.equal(old.status,'metadata');if(old.status==='metadata')assert.ok(Object.values(old.counts).every(v=>v===null));
 assert.deepEqual(inspectBackupJson(JSON.stringify(fixture(7))),{status:'unsupported'});
 assert.deepEqual(inspectBackupJson(JSON.stringify([{title:'external chat fixture'}])),{status:'invalid'});
});
test('duplicate normalized keys, excessive depth/bytes, wrong ownership or duplicate sort indices rejected',()=>{
 assert.deepEqual(inspectBackupJson('{"format":"eta-backup","\\u0066ormat":"eta-backup","schemaVersion":6,"exportedAt":1}'),{status:'invalid'});
 assert.deepEqual(inspectBackupJson('{"format":"eta-backup","schemaVersion":6,"exportedAt":1,"other":'+'['.repeat(50)+'0'+']'.repeat(50)+'}'),{status:'invalid'});
 assert.deepEqual(inspectBackupJson(' '.repeat(BACKUP_PREVIEW_MAX_BYTES+1)),{status:'too-large'});
 const multibyte=JSON.stringify({...fixture(),unknown:'中'.repeat(2_666_667)});
 assert.ok(multibyte.length<BACKUP_PREVIEW_MAX_BYTES);
 assert.deepEqual(inspectBackupJson(multibyte),{status:'too-large'});
 const orphan=fixture();orphan.messages[0].conversationId='missing';
 assert.deepEqual(inspectBackupJson(JSON.stringify(orphan)),{status:'invalid'});
 const duplicated=fixture();duplicated.messages.push({...duplicated.messages[0],id:'another'});
 assert.deepEqual(inspectBackupJson(JSON.stringify(duplicated)),{status:'invalid'});
 const model=fixture();model.providers[0].models[0].providerId='other';
 assert.deepEqual(inspectBackupJson(JSON.stringify(model)),{status:'invalid'});
});
test('Android selection references and optional catalog revision must agree with staged metadata',()=>{
 const referenced={...fixture(),catalogRevision:0,selectedProviderId:'p',selectedModelId:'m',
   conversationState:{id:'main',selectedConversationId:'c'}};
 const valid=inspectBackupJson(JSON.stringify(referenced));
 assert.equal(valid.status,'metadata');
 // Old serializers may omit the default singleton ID or optional selections.
 assert.deepEqual(inspectBackupJson(JSON.stringify({...referenced,conversationState:{selectedConversationId:'c'}})),valid);
 assert.deepEqual(inspectBackupJson(JSON.stringify({...referenced,conversationState:null,selectedProviderId:null,selectedModelId:null})),valid);
 const foreign={...referenced,providers:[...referenced.providers,
   {provider:{id:'q',apiKey:'synthetic-not-for-output'},models:[{id:'n',providerId:'q',modelId:'other-fixture'}]}]};
 assert.equal(inspectBackupJson(JSON.stringify(foreign)).status,'metadata');
 for(const patch of [
   {catalogRevision:-1},{catalogRevision:2147483648},{catalogRevision:1.5},{catalogRevision:null},
   {selectedProviderId:'missing'},{selectedModelId:'missing'},{selectedModelId:'n'},{selectedProviderId:null},
   {conversationState:{id:'other',selectedConversationId:'c'}},
   {conversationState:{id:'main',selectedConversationId:'missing'}},
   {conversationState:{id:'main'}}
 ]){
   assert.deepEqual(inspectBackupJson(JSON.stringify({...foreign,...patch})),{status:'invalid'});
 }
 assert.ok(!JSON.stringify(valid).includes('synthetic'));
});
test('encrypted and archive signatures are classified, never decrypted or decompressed',()=>{
 const encoded=(s:string)=>new TextEncoder().encode(s);
 assert.equal(backupContainer(encoded('ETABACK!\x01ignored')),'encrypted');
 assert.equal(backupContainer(encoded('ETABACK?')),'json');
 for(const prefix of [[80,75,3,4],[80,75,5,6],[31,139],[55,122,188,175,39,28],[82,97,114,33,26,7]])
   assert.equal(backupContainer(new Uint8Array(prefix)),'archive');
 assert.equal(backupContainer(encoded('{"format"')),'json');
});
test('actual native-format backup helper uses flat names and CRC; preview reveals no path, bytes or token',()=>{
 const backup=prepareBackup({version:1,selectedId:'',conversations:[],projects:[]},
  {profiles:[],selectedId:''},emptyExtensions(),[{name:'synthetic-file.txt',base64:'aGVsbG8=',crc32:crc32(new TextEncoder().encode('hello'))}]);
 const result=inspectBackupJson(JSON.stringify(backup));
 assert.deepEqual(result,{status:'metadata',source:'harmony',schema:1,counts:{conversations:0,records:0,projects:0,providers:0,models:0,checkpoints:null,characters:null,assets:null,workspaceFiles:1,verifiedWorkspaceBytes:5}});
 assert.ok(!JSON.stringify(result).includes('synthetic-file'));
 for(const name of ['../outside','/outside','.hidden','a/b','a\\b']){
   assert.deepEqual(inspectBackupJson(JSON.stringify({...backup,files:[{...backup.files[0],name}]})),{status:'invalid'});
 }
 assert.deepEqual(inspectBackupJson(JSON.stringify({...backup,files:[{...backup.files[0],base64:'aGVsbGE='}]})),{status:'invalid'});
 assert.deepEqual(inspectBackupJson(JSON.stringify({...backup,files:[backup.files[0],backup.files[0]]})),{status:'invalid'});
});
