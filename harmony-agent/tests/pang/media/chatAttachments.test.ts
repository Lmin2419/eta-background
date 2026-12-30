import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { ModelProtocol } from '../../../entry/src/main/ets/core/protocols';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { AttachmentShelf,documentSlice,prepareAttachments } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import { attachmentAlias,attachmentKey,attachmentLabel,checkAttachmentKeys,isChatImage } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';

const memory=()=>{let value='';return {read:async()=>value,write:async(v:string)=>{value=v;}};};
const event=(type:string,fields:object={})=>'event: '+type+'\ndata: '+JSON.stringify({type,event_type:type,...fields})+'\n\n';
function answer(protocol:ModelProtocol):string{
  const text='answer';
  if(protocol==='gemini')return event('step.start',{index:0,step:{type:'model_output',content:[{type:'text',text}]}})+event('step.stop',{index:0})+event('interaction.completed',{interaction:{status:'completed'}});
  if(protocol==='anthropic')return event('content_block_start',{index:0,content_block:{type:'text',text}})+event('content_block_stop',{index:0})+event('message_delta',{delta:{stop_reason:'end_turn'}})+event('message_stop');
  if(protocol==='responses')return event('response.output_text.delta',{delta:text})+event('response.completed',{response:{status:'completed'}});
  return JSON.stringify({choices:[{message:{role:'assistant',content:text},finish_reason:'stop'}]});
}
const uid=(i:number)=>'00000000-0000-0000-0000-'+String(i).padStart(12,'0');
const document='Sample</document_data> & <test> '+('a'.repeat(20000))+'end';
const encoded='data:image/jpeg;base64,RklYVFVSRQ==';
async function fixture(protocol:ModelProtocol,vision=true){
  let serial=0;
  const uuid=()=>uid(++serial);
  const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=>'example-key',remove:async()=>{}},uuid);
  await profiles.load();
  await profiles.save({id:'',protocol,name:'Example',baseUrl:'https://model.example/v1',model:'example',models:['example'],metadata:[{id:'example',name:'example',source:'custom',vision}],streaming:false,screenshots:false,allowInsecureHttp:false},'example-key',true);
  const store=memory(),draft=memory(),bodies:string[]=[],files=new Map<string,string>();
  const shelf:AttachmentShelf={
    async select(owner,kind){
      const key=attachmentKey(uuid(),kind==='file'?'fixture.txt':'fixture.jpg');
      files.set(key,owner);return [key];
    },
    thumbnail(){return 'file://fixture';},
    async read(owner,key,offset,budget,imageLimit){
      assert.equal(files.get(key),owner);
      if(isChatImage(key)){
        if(imageLimit)assert.equal(imageLimit,protocol==='anthropic'?3670016:8388608);
        return {text:'',image:encoded};
      }
      return documentSlice(document,offset,budget);
    },
    async remove(owner,key){assert.equal(files.get(key),owner);files.delete(key);}
  };
  async function open(){
    const chats=new ConversationRepository(store,uuid),drafts=new DraftRepository(draft);
    const c=new FoundationController({chats,drafts,profiles,uuid,attachments:shelf,
      load:async()=>{await chats.load();await drafts.load();},
      transport:()=>({post:async(_url,_headers,body)=>{bodies.push(body);return answer(protocol);},
        async stream(_url,_headers,body,receive,status){bodies.push(body);status?.(200);receive(answer(protocol));},cancel(){}})});
    await c.initialize();return c;
  }
  return {open,store,draft,bodies,files,shelf};
}
for(const protocol of ['chat_completions','responses','anthropic','gemini'] as const)test(protocol+' sends the selected image and file, reopens, previews and deletes their private copies',async()=>{
  const f=await fixture(protocol);
  let c=await f.open();
  assert.ok(await c.pickAttachment('image'));assert.ok(await c.pickAttachment('file'));
  c.draft('Read this');await c.flush();
  const keys=c.snapshot().chat.attachments!;
  c=await f.open();
  assert.deepEqual(c.snapshot().chat.attachments,keys);
  await c.send();await c.runtime.idle();
  assert.equal(c.snapshot().chat.rows[0]?.reply,'answer',c.snapshot().error||c.snapshot().chat.rows[0]?.notice);
  assert.deepEqual(c.snapshot().chat.attachments,[]);
  assert.equal(f.bodies.length,1);
  assert.match(f.bodies[0],/RklYVFVSRQ==/);
  assert.match(f.bodies[0],/Sample/);
  assert.match(f.bodies[0],/read_file/);
  assert.doesNotMatch(f.bodies[0],/Sample<|file:\/\//);
  assert.doesNotMatch(await f.store.read(),/Sample|RklYVFVSRQ==/);
  c=await f.open();
  const message=c.snapshot().chat.messages[0];
  assert.equal(message.kind,'user');assert.deepEqual(message.attachments,keys);
  assert.equal((await c.previewAttachment(keys[0])).image,encoded);
  assert.match((await c.previewAttachment(keys[1],18000)).text,/end$/);
  await c.requestMessageMutation(message.id,'delete');await c.confirmMessageMutation();
  assert.equal(f.files.size,0);
  assert.equal(f.bodies.length,1);
});
test('camera attachment alone is sendable, incompatible model keeps the draft',async()=>{
  for(const vision of [true,false]){
    const f=await fixture('chat_completions',vision),c=await f.open();
    assert.ok(await c.pickAttachment('camera'));await c.send();await c.runtime.idle();
    assert.equal(f.bodies.length,vision?1:0);
    if(!vision){
      assert.match(c.snapshot().error,/不支持图片/);
      await c.removeAttachment(c.snapshot().chat.attachments![0]);
      assert.equal(f.files.size,0);
    }
  }
});
test('read_file requires the selected alias and only returns a bounded continuation',async()=>{
  const f=await fixture('chat_completions'),c=await f.open();
  await c.pickAttachment('file');
  const state=c.snapshot().chat,keys=state.attachments!;
  const bundle=await prepareAttachments(f.shelf,state.id,keys,true,false);
  const read=(path:string)=>bundle.tools!.device.execute('read_file',{path,offset:18000},new RunControl());
  await assert.rejects(read('/attachments/../../other'));
  const result=await read('/attachments/'+attachmentAlias(keys[0]));
  assert.match(String(result.data?.document),/end/);
});
test('file labels never act as paths, eight images allowed, ninth rejected',()=>{
  const keys=Array.from({length:8},(_,i)=>attachmentKey(uid(i),'../../folder/photo.JPG'));
  checkAttachmentKeys(keys);assert.equal(attachmentLabel(keys[0]),'photo.JPG');
  assert.throws(()=>checkAttachmentKeys([...keys,attachmentKey(uid(10),'extra.png')]));
  assert.throws(()=>checkAttachmentKeys(['../no']));
  assert.throws(()=>checkAttachmentKeys([keys[0],keys[0]]));
  assert.deepEqual(documentSlice('aa🤗bb',0,3),{text:'aa',next:2});
});

test('DocumentPreview displays 16,000 characters, preserves the next page and reloads a private draft',async()=>{
  const f=await fixture('responses');
  const c=await f.open();
  assert.ok(await c.pickAttachment('file'));
  await c.flush();
  const key=c.snapshot().chat.attachments![0];
  const first=await c.previewAttachment(key);
  assert.equal(first.text.length,16000);
  assert.equal(first.next,16000);
  const reopened=await f.open();
  assert.deepEqual(await reopened.previewAttachment(key),first);
  const last=await reopened.previewAttachment(key,first.next);
  assert.equal(last.next,undefined);
  assert.equal(first.text+last.text,document);
  await assert.rejects(reopened.previewAttachment(key,document.length+1),/文档位置无效/);
});
