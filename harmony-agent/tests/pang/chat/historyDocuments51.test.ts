// DocumentShelf.kt and DocumentTools.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { attachmentAlias,attachmentKey,attachmentLabel } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { prepareAttachments,type AttachmentShelf } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import { RunControl } from '../../../entry/src/main/ets/core/types';

interface Reference {path:string;name:string;history?:boolean;preview:boolean}
const key=(i:number,name='history-'+i+'.txt')=>attachmentKey('00000000-0000-0000-0000-'+String(i).padStart(12,'0'),name);
const path=(id:string)=>'/attachments/'+attachmentAlias(id);
function references(text:string):Reference[]{
  const data=text.match(/<document_data>([\s\S]*)<\/document_data>/);
  assert.ok(data,'document references missing');
  return JSON.parse(data[1]) as Reference[];
}
test('history lists every distinct alias beyond 24 without rereading or resending file content',async()=>{
  const history=Array.from({length:37},(_,i)=>key(i));
  const reads:string[]=[];
  const shelf:AttachmentShelf={
    async select(){return [];},thumbnail(){return '';},async remove(){},
    async read(owner,id){assert.equal(owner,'chat');reads.push(id);return {text:'Private file body'};}
  };
  const input=await prepareAttachments(shelf,'chat',[],false,false,[...history,history[0],history[28]]);
  assert.deepEqual(reads,[]);
  assert.deepEqual(references(input.parts[0].text!),history.map(id=>({path:path(id),name:attachmentLabel(id),history:true,preview:false})));
  assert.doesNotMatch(input.parts[0].text!,/Private file body/);
  const read=(id:string)=>input.tools!.device.execute('read_file',{path:path(id)},new RunControl());
  await assert.rejects(read(key(99)));
  assert.match(String((await read(history[0])).data?.document),/Private file body/);
  assert.deepEqual(reads,[history[0]]);
});
test('a past label cannot replace a newly selected grant for the same alias',async()=>{
  const current=key(7,'new.txt'),old=key(7,'old.txt');
  const shelf:AttachmentShelf={
    async select(){return [];},thumbnail(){return '';},async remove(){},
    async read(_owner,id){assert.equal(id,current);return {text:'Current file'};}
  };
  const input=await prepareAttachments(shelf,'chat',[current],false,false,[old,key(9),old]);
  assert.deepEqual(references(input.parts[0].text!).map(row=>row.name),['new.txt','history-9.txt']);
  assert.equal((await input.tools!.device.execute('read_file',{path:path(current)},new RunControl())).ok,true);
});
test('the reopened home sends the oldest document reference only in the original conversation',async()=>{
  const sample=previewController();await sample.initialize();
  const {profiles,attachments,uuid}=sample.ports;
  let history='',draft='';
  const store={async read(){return history;},async write(value:string){history=value;}};
  const chats=new ConversationRepository(store,uuid);await chats.load();
  const id=await chats.create('preview','chat');
  const keys:string[]=[];
  for(let i=0;i<27;i++)keys.push(...await attachments!.select(id,'file'));
  const first=await chats.begin(id,'initial','preview','preview','chat','history-51','',keys);
  await chats.finish(id,first.turnId,'completed','answer');
  const reopened=new ConversationRepository(store,uuid);
  const drafts=new DraftRepository({async read(){return draft;},async write(value:string){draft=value;}});
  const requests:string[]=[];
  const c=new FoundationController({chats:reopened,profiles,uuid,attachments,drafts,
    load:async()=>{await reopened.load();await drafts.load();},
    transport:()=>({async post(_url,_headers,body){
      requests.push(body);return JSON.stringify({choices:[{message:{role:'assistant',content:'ok'},finish_reason:'stop'}]});
    },cancel(){}})});
  await c.initialize();
  assert.deepEqual(reopened.get(id)?.turns[0].attachments,keys);
  c.draft('Find the first document');await c.send();await c.runtime.idle();
  assert.equal(requests.length,1);
  for(const grant of keys)assert.ok(requests[0].includes(path(grant)),attachmentLabel(grant));
  await reopened.create('preview','chat');
  c.draft('Another conversation');await c.send();await c.runtime.idle();
  assert.equal(requests.length,2);
  for(const grant of keys)assert.ok(!requests[1].includes(path(grant)));
});
