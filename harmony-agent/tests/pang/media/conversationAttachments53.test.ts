// Ported from ui/app/composer/ConversationAttachmentsTest.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import type { ChatTurn, Conversation } from '../../../entry/src/main/ets/core/conversations';
import type { AttachmentShelf } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { availableAttachment53, referenceAttachments53 } from '../../../entry/src/main/ets/core/pang/media/conversationAttachments53';

const key=(n:number)=>attachmentKey('00000000-0000-0000-0000-00000000000'+n,'page'+n+'.txt');
const turn=(id:string,attachments:string[]=[]):ChatTurn=>({id,request:'文'.repeat(18000),reply:key(8),
  modelLabel:'',status:'completed',mode:'chat',steps:[],startedAt:1,notice:'',attachments});
const current:Conversation={id:'here',profileId:'p',mode:'chat',title:'here',createdAt:1,updatedAt:2,turns:[
  turn('old',[key(1)]),turn('edit',[key(2)]),turn('plain',[key(3)]),turn('gone',[key(7)]),
  {...turn('deleted',[key(5)]),deletedUser:true},...Array.from({length:137},(_,i)=>turn('m'+i))
]};
const folder=key(6).replace('.txt~','.folder49~');

test('current user files include unpaged history, preferring live edits and exact pending display names',()=>{
  const renamed=key(4).replace('page4.txt','new.txt');
  const choices=referenceAttachments53([renamed,folder,'../file'],current,
    [turn('edit',[key(9),key(4)]),{...turn('gone'),deletedUser:true}]);
  assert.deepEqual(choices,[renamed,key(9),key(3),key(1)]);
  assert.deepEqual(referenceAttachments53([],{...current,id:''},[]),[]);
  assert.deepEqual(referenceAttachments53([],{...current,turns:[]},[]),[]);
});

test('submission rechecks exact identity, conversation, readability and deletion without opening unlisted paths',async()=>{
  let reads=0;
  const shelf:AttachmentShelf={async select(){return [];},thumbnail(){return '';},async remove(){},
    async read(owner,k){reads++; if(owner!=='here'||k!==key(1))throw Error('missing');return {text:'x'};}};
  const choices=referenceAttachments53([],current,[turn('edit')]);
  assert.equal(await availableAttachment53(shelf,'here',choices,key(1)),true);
  assert.equal(await availableAttachment53(shelf,'other',choices,key(1)),false);
  assert.equal(await availableAttachment53(shelf,'here',choices,key(1).replace('page1','changed')),false);
  assert.equal(await availableAttachment53(shelf,'here',[],key(1)),false);
  assert.equal(await availableAttachment53(shelf,'here',[folder],folder),false);
  assert.equal(reads,2);
  shelf.readable=async()=>false;
  assert.equal(await availableAttachment53(shelf,'here',choices,key(1)),false);
  assert.equal(reads,2);
});
