// AgentChatFileAttachments.kt, DocumentIntake.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { DocumentReceipt, DocumentReceipts, receiptFor } from '../../../entry/src/main/ets/core/pang/chat/attachmentReceipt';
import { AttachmentUnavailableError } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import { readDelimited, readTextLines } from '../../../entry/src/main/ets/core/pang/media/tableReader';

test('show actual page, paragraph and line counts without retaining content or fabricating unknown totals',()=>{
  const rows=Array.from({length:14},(_,i)=>'Preview row '+(i+1));
  assert.deepEqual(receiptFor(readTextLines(rows.join('\n'),{},0,6000)),{status:'ready',unit:'lines',count:14});
  assert.deepEqual(receiptFor(readDelimited('Item,Value\nApple,1\nOrange,2','csv',{},0,80)),{status:'ready',unit:'lines',count:3});
  for(const unit of ['Page','Slide','Paragraph']){
    assert.deepEqual(receiptFor({text:'private',image:'bytes',unit,count:17}),
      {status:'ready',unit:unit==='Paragraph'?'paragraphs':'pages',count:17});
  }
  assert.deepEqual(receiptFor({text:'',opaque:true}),{status:'opaque'});
  for(const count of [-1,NaN,Infinity,undefined])assert.deepEqual(receiptFor({text:'',unit:'Page',count}),{status:'ready'});
});

test('failures report missing and corrupt documents separately, and do not block the next file',async()=>{
  const tasks=new DocumentReceipts(),shown:DocumentReceipt[]=[];
  const reader={
    async attachmentBytes(key:string){if(key==='denied')throw Error('denied');return 245;},
    async previewAttachment(key:string){
      if(key==='gone')throw new AttachmentUnavailableError('private');
      if(key==='broken')throw Error('private');
      return {text:'done',unit:'Line',count:1};
    }
  };
  await Promise.all(['denied','gone','broken','ok'].map(key=>tasks.inspect(reader,key,()=>true,row=>shown.push(row))));
  assert.deepEqual(shown,[{status:'unavailable'},{status:'reading',bytes:245},{status:'unavailable'},
    {status:'reading',bytes:245},{status:'invalid'},{status:'reading',bytes:245},{status:'ready',unit:'lines',count:1}]);
});

test('a prior preview finishing after navigation cannot repaint the next card or read unmounted documents',async()=>{
  const queue=new DocumentReceipts(),reads:string[]=[],shown:string[]=[];
  let stop!:()=>void,begin!:()=>void,old=true;
  const hold=new Promise<void>(resolve=>{stop=resolve;}),started=new Promise<void>(resolve=>{begin=resolve;});
  const reader={async attachmentBytes(){return 0;},async previewAttachment(key:string){
    reads.push(key);if(key==='old'){begin();await hold;}return {text:key};
  }};
  const all=['old','unmounted','next'].map(key=>queue.inspect(reader,key,()=>key==='next'||old,()=>shown.push(key)));
  await started;assert.deepEqual(reads,['old']);old=false;stop();await Promise.all(all);
  assert.deepEqual(reads,['old','next']);assert.deepEqual(shown,['next']);
});
