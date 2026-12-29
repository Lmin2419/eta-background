// Android reference: DesktopBridgeProtocol.kt, DesktopChatScreen.kt @ bc97071.
import assert from 'node:assert/strict';
import test from 'node:test';
import {DeskPeer} from './deskPeer';
import {desktopImage,mergeDesktopMessages} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';

test('image-only requests are native image payloads, rejected attachments never silently send text',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.reply=r=>r.op==='sessions.prompt'?{accepted:true}:undefined;
  const client=await peer.open(['image-preview']);
  assert.equal(await client.send('',['data:image/png;base64,YWJj']),true);
  assert.deepEqual(peer.all('sessions.prompt')[0].images,[{mediaType:'image/png',data:'YWJj'}]);
  assert.equal(await client.send('text',['file://not-selected']),false);
  assert.equal(peer.all('sessions.prompt').length,1);
  assert.equal(desktopImage('data:text/html;base64,YQ=='),null);
  assert.equal(desktopImage('data:image/jpeg;base64,YQ==\n!'),null);
});
test('all image references survive merge and a late preview cannot reopen a dismissed image',async t=>{
  const refs=Array.from({length:7},(_,i)=>({attachmentId:'img'+i}));
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.snapshot.items=['user','assistant','tool_result'].map((k,i)=>({seq:i+1,k,imageRefs:refs}));
  peer.reply=r=>r.op==='attachments.image'?{mediaType:'image/jpeg',data:'YQ=='}:undefined;
  const client=await peer.open(['image-preview']);
  const items=client.snapshot().items;
  assert.deepEqual(items.map(i=>i.images.length),[7,7,7]);
  const pending=client.image(items[0].images[0]);
  await client.image('');await pending;
  assert.equal(client.snapshot().image,'');
  await client.image(items[2].images[1]);
  assert.equal(client.snapshot().image,'data:image/jpeg;base64,YQ==');
  await client.image('{"attachmentId":"other"}');
  assert.equal(peer.all('attachments.image').length,2);
});
test('tool outputs retain metadata, full text, file changes and diff use the correct event sequence',async t=>{
  const frames=[
    {k:'tool_result',seq:1,exitCode:2,truncated:true,isError:true,text:'shown',omitted:18,
      error:{reason:'failed'},meta:{diffs:[{path:'sample',oldText:'old',newText:'new'}],sources:[{url:'https://example.invalid'}]}},
    {k:'changes',seq:2,turn:1}
  ];
  const item=mergeDesktopMessages([],frames)[0];
  assert.equal(item.exit,2);assert.equal(item.failed,true);
  assert.match(item.metadata,/sample\n- old\n\+ new/);assert.match(item.metadata,/example\.invalid/);
  const peer=new DeskPeer();t.after(()=>peer.client.stop());peer.snapshot.items=frames;
  peer.reply=r=>r.op==='tools.result'?{text:'everything'}:r.op==='changes.summary'?
    {available:true,files:[{path:'sample',added:1,deleted:1}]}:r.op==='changes.diff'?
    {available:true,hunks:[{oldStart:1,newStart:1,lines:['-old','+new']}]}:undefined;
  const client=await peer.open(['tool-result','changes']);
  assert.equal((await client.fullResult(1))?.text,'everything');
  assert.equal(await client.fullResult(2),null);
  assert.equal((await client.changes(2))?.files[0].name,'sample');
  assert.equal((await client.diff(2,0))?.content,'@@ -1 +1 @@\n-old\n+new');
  assert.equal(peer.all('changes.diff')[0].index,0);
  assert.equal(peer.all('changes.diff')[0].seq,2);
});

test('an unavailable desktop image can retry the same reference without displaying stale bytes',async t=>{
  const peer=new DeskPeer();t.after(()=>peer.client.stop());
  peer.snapshot.items=[{seq:1,k:'user',imageRefs:[{attachmentId:'first'},{attachmentId:'second'}]}];
  let fail=false;
  peer.reply=r=>r.op==='attachments.image'?{mediaType:'image/png',data:fail?'invalid!':'YQ=='}:undefined;
  const client=await peer.open(['image-preview']);
  const [a,b]=client.snapshot().items[0].images;
  await client.image(a);assert.equal(client.snapshot().image,'data:image/png;base64,YQ==');
  fail=true;await client.image(b);
  assert.equal(client.snapshot().image,'');assert.equal(client.snapshot().imageRef,b);
  assert.equal(client.snapshot().imagePending,false);
  fail=false;await client.image(client.snapshot().imageRef!);
  assert.equal(client.snapshot().image,'data:image/png;base64,YQ==');
  assert.equal(client.snapshot().error,'');
  await client.image('');assert.equal(client.snapshot().imageRef,undefined);
  assert.equal(client.snapshot().image,'');
  assert.deepEqual(peer.all('attachments.image').map(r=>r.ref),[{attachmentId:'first'},{attachmentId:'second'},{attachmentId:'second'}]);
});
