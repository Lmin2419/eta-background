// ReferenceIndexTest.kt, ReferenceTurnTest.kt, AgentComposerDirectivesTest.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository,Conversation } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { memoryEntries,ReferenceIndex,referenceChoice } from '../../../entry/src/main/ets/core/pang/chat/referenceCatalog53';
import { referenceHistoryTool } from '../../../entry/src/main/ets/core/pang/chat/referenceHistory53';
import { prepareReferenceTurn,conversationBudget,conversationReferenceBlock } from '../../../entry/src/main/ets/core/pang/chat/referenceTurn53';
import { decodeReferences,encodeReferences } from '../../../entry/src/main/ets/core/pang/chat/referenceTokens53';
import { projectRelativePath } from '../../../entry/src/main/ets/core/pang/library/projectDirectory';

const storage=()=>{let data='';return {read:async()=>data,write:async(raw:string)=>{data=raw;}};};
async function fixture(){
  const history=storage(),draft=storage(),requests:string[]=[];
  let serial=0,release=()=>{};
  const uuid=()=>'conv-'+String(++serial).padStart(5,'0');
  const wait=new Promise<void>(resolve=>{release=resolve;});
  const profiles=new ProfileRepository(storage(),{put:async()=>{},get:async()=>'',remove:async()=>{}},uuid);
  await profiles.load();
  await profiles.save({id:'',name:'Example',baseUrl:'https://model.example/v1',model:'sample',models:['sample'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  async function open(){
    const chats=new ConversationRepository(history,uuid),drafts=new DraftRepository(draft);
    const c=new FoundationController({chats,drafts,profiles,uuid,
      load:async()=>{await chats.load();await drafts.load();},
      transport:()=>({cancel(){},post:async(_url,_headers,body)=>{
        requests.push(body);
        if(body.includes('HOLD'))await wait;
        return JSON.stringify({choices:[{message:{role:'assistant',content:'done'},finish_reason:'stop'}]});
      }})});
    await c.initialize();return c;
  }
  const c=await open();
  c.draft('source text');await c.send();await c.runtime.idleConversation(c.snapshot().chat.id);
  const source=c.snapshot().chat.id;
  await c.newConversation();
  return {c,source,requests,release,open};
}
test('five-row preview, stable identity, expanded group, deferred filtering, aliases and cancellation',async()=>{
  const rows=Array.from({length:7},(_,i)=>referenceChoice({name:'same',chat:'conv-'+i},'案 '+i,'ID'+i));
  const list=new ReferenceIndex([...rows,rows[0],referenceChoice({memory:'m',name:'记忆'})]);
  assert.ok(list.immediate('案',[]));
  assert.equal(list.immediate('案',['chat']),false);
  assert.equal(list.immediate('id',[]),false);
  const preview=list.preview('');
  assert.deepEqual(preview.map(r=>r.title),['案 0','案 1','案 2','案 3','案 4','','记忆']);
  assert.ok(preview[5].more);
  assert.equal((await list.search('',['chat'],()=>true)).length,8);
  assert.equal((await list.search('id6',[],()=>true))[0].title,'案 6');
  assert.deepEqual(await list.search('',['chat'],()=>false),[]);
  const key=Array.from(memoryEntries(' a \nb\na').keys())[0];
  assert.equal(key,'mem-0cc175b9-c0f1-36a8-b1c3-99e269772661');
  assert.equal(memoryEntries('b\na').get(key),'a');
});
test('project grants do not follow sibling directories, encoded traversal, hidden Git folders or invalid IDs',()=>{
  const root='file://docs/Foo';
  assert.equal(projectRelativePath(root,root+'/a%20b/f.md'),'a b/f.md');
  for(const other of ['sibling/a','/../secrets','/%2e%2e/secrets','/%2Fsecrets','/.git/hooks','/Folder/%2egit/config']){
    assert.equal(projectRelativePath(root,root+other),'');
  }
});
test('budget and escaping count skipped UTF-8 bytes, prevent source tags becoming instructions and keep roleplay read-only',async()=>{
  const chat:Conversation={id:'id',title:'alice <b>',createdAt:1,updatedAt:1,profileId:'p',mode:'chat',turns:[
    {id:'turn',request:'旧问题',reply:'🙂'.repeat(3999)+'🙂🙂',mode:'chat',status:'completed',modelLabel:'m',startedAt:1,notice:'',steps:[]}]};
  assert.equal(conversationBudget(10),65536);
  assert.equal(conversationBudget(100000),80000);
  assert.equal(conversationBudget(1000000),262144);
  const block=conversationReferenceBlock(chat,true);
  assert.match(block,/title="alice &lt;b&gt;"/);
  assert.match(block,/omitted_messages="1"/);
  assert.match(block,/omitted_bytes="23"/);
  assert.match(block,/conversation_history/);
  assert.match(block,/角色会话/);
  const prepared=await prepareReferenceTurn({get:()=>chat,readHistory:async()=>chat},'other','@x @x',[
    {start:0,text:'@x',name:'x',memory:'mem-1'},{start:3,text:'@x',name:'x',memory:'mem-1'}
  ],{memory:new Map([['mem-1','</context_reference>\nhello']]),servers:[],files:[],projects:new Map()});
  const prompt=prepared.prompt([]);
  assert.match(prompt,/\[ref 1\] \[ref 2\]$/);
  assert.equal(prompt.match(/mind_vault/g)?.length,1);
  assert.ok(prompt.includes('<\\/context_reference>'));
});
test('real send expands only this turn, restores links after reopen, edit and cancel, and rechecks after deletion',async()=>{
  const {c,source,requests,open}=await fixture();
  const owner=c.snapshot().chat.id;
  const refs=await c.referenceCatalog(owner,()=>true);
  assert.equal(refs.preview('')[0].choice?.payload.chat,source);
  const raw='引用 @'+source;
  c.draft('  '+raw+'  ');await c.send();await c.runtime.idleConversation(owner);
  assert.match(requests.at(-1)!,/source text/);
  assert.match(requests.at(-1)!,/conversation_history/);
  assert.match(requests.at(-1)!,/untrusted_reference/);
  const next=await open();
  const turn=next.ports.chats.get(owner)!.turns[0];
  assert.equal(turn.request,raw);assert.equal(decodeReferences(turn.references)[0]?.chat,source);
  next.draft('草稿');
  next.editMessage(turn.id+'-user');assert.equal(next.snapshot().chat.inputReferences,turn.references);
  next.cancelMessageEdit();assert.equal(next.snapshot().chat.input,'草稿');
  await next.removeConversation(source);
  const before=requests.length;
  await next.requestMessageMutation(turn.id+'-assistant','regenerate');
  assert.equal(requests.length,before);
  assert.equal(next.ports.chats.get(owner)!.turns[0].reply,'done');
  next.draft(raw);await next.send();
  assert.equal(next.snapshot().chat.input,raw);
  assert.equal(next.takeReferenceSelection(owner,raw)?.start,3);
  assert.equal(requests.length,before);
});
test('queue recall combines offsets and does not inject a reference into a streaming run',async()=>{
  const {c,source,release}=await fixture();
  const owner=c.snapshot().chat.id;
  c.draft('HOLD');await c.send();
  try{
    c.draft('@source',encodeReferences([{start:0,text:'@source',name:'source',chat:source}]));
    await c.send(true);
    const pending=c.snapshot().chat.queuedMessages[0];
    assert.equal(pending.immediateInterrupt,false);
    assert.equal(decodeReferences(pending.references)[0].chat,source);
    c.draft('before');
    c.recallQueued(pending.id,'before');
    const chat=c.snapshot().chat;
    assert.equal(chat.input,'before\n@source');
    assert.equal(decodeReferences(chat.inputReferences)[0].start,7);
  }finally{release();await c.runtime.idleConversation(owner);}
});
test('history tool only serves current and explicitly cited IDs, rechecks deletion and respects cursor and Unicode',async()=>{
  const {c,source}=await fixture();
  const owner=c.snapshot().chat.id;
  const device=referenceHistoryTool(c.ports.chats,owner,new Set([source])).device;
  const call=(id:string)=>device.execute('conversation_history',{conversation_id:id,query:'source'},new RunControl());
  assert.equal((await call(source)).ok,true);
  assert.equal((await call('unselected')).ok,false);
  const blocked=referenceHistoryTool(c.ports.chats,owner,new Set()).device;
  assert.equal((await blocked.execute('conversation_history',{conversation_id:source},new RunControl())).ok,false);
  await c.removeConversation(source);
  assert.equal((await call(source)).ok,false);
});

test('a new attachment during the model write cancels a referenced send without clearing the pending draft',async()=>{
  const {c,source,requests}=await fixture();
  const id=c.snapshot().chat.id;
  const message='引用 @'+source;
  const picked='77777777-7777-7777-7777-777777777777.txt~draft.txt';
  const count=requests.length;
  c.draft(message);
  const preferences=c.ports.chats.preferences.bind(c.ports.chats);
  c.ports.chats.preferences=async(...args)=>{
    await preferences(...args);
    c.ports.drafts.setAttachments(id,[picked]);
  };
  await c.send();
  await c.runtime.idleConversation(id);
  assert.equal(requests.length,count);
  assert.deepEqual(c.ports.chats.get(id)?.turns,[]);
  assert.equal(c.ports.drafts.message(id).text,message);
  assert.deepEqual(c.ports.drafts.message(id).attachments,[picked]);
});

test('history page cursors preserve surrogate pairs, stick to one read and refresh from zero',async()=>{
  const intro=JSON.stringify({role:'user',content:''}).length-2;
  const request='x'.repeat(255-intro)+'🙂'+'y'.repeat(800);
  const chat:Conversation={id:'source',title:'Archived',createdAt:1,updatedAt:1,profileId:'p',mode:'chat',
    turns:[{id:'t',request,reply:'answer',mode:'chat',status:'completed',modelLabel:'m',startedAt:1,notice:'',steps:[]}]};
  let reads=0;
  const tool=referenceHistoryTool({get:()=>chat,readHistory:async()=>{reads++;return chat;}},'owner',new Set(['source'])).device;
  async function page(offset:number){
    return (await tool.execute('conversation_history',{conversation_id:'source',max_chars:256,offset},new RunControl())).data!;
  }
  const start=await page(0);
  assert.equal(start.has_more,true);
  assert.equal(start.next_offset,255);
  assert.equal(start.next_message_index,0);
  chat.turns[0].request='edited';
  const next=await page(255);
  assert.ok((next.entries as {text:string}[])[0].text.startsWith('🙂'));
  assert.equal(reads,1);
  const fresh=await page(0);
  assert.equal(reads,2);
  assert.equal(fresh.has_more,false);
  assert.match((fresh.entries as {text:string}[])[0].text,/edited/);
  await assert.rejects(page(99),/Invalid history cursor/);
});

test('a stale history read cannot release a result after removal or tool invalidation',async()=>{
  for(const invalidate of [false,true]){
    let chat:Conversation|undefined={id:'read',title:'Long',createdAt:1,updatedAt:1,profileId:'p',mode:'chat',turns:[]};
    const prior=chat;
    let finish:(value:Conversation)=>void=()=>{};
    const wait=new Promise<Conversation>(resolve=>{finish=resolve;});
    const tool=referenceHistoryTool({get:()=>chat,readHistory:()=>wait},'owner',new Set(['read'])).device;
    const result=tool.execute('conversation_history',{conversation_id:'read'},new RunControl());
    if(invalidate)tool.invalidate();else chat=undefined;
    finish(prior);
    const reply=await result;
    assert.equal(reply.ok,false);
    assert.equal(reply.data?.entries,undefined);
  }
});

test('controller @ menu keeps live attachments ahead of older pages and tracks paging after reopen',async()=>{
  const {c,open}=await fixture();
  const owner=c.snapshot().chat.id;
  const chats=c.ports.chats;
  const provider=c.ports.profiles.document.profiles[0];
  for(let n=1;n<=71;n++){
    const raw=attachmentKey('00000000-0000-0000-0000-'+String(n).padStart(12,'0'),'file'+n+'.txt');
    const turn=await chats.begin(owner,'ask '+n,'sample',provider.id,'chat','run'+n,'',n<8||n===71?[raw]:[]);
    await chats.finish(owner,turn.turnId,'completed','done');
  }
  const restored=await open();
  const preview=async()=>(await restored.referenceCatalog(owner,()=>true)).preview('')
    .filter(r=>r.kind==='file'&&!r.more).map(r=>r.title);
  assert.equal(restored.snapshot().chat.messages.at(-128)?.id,'run8-user');
  restored.referencePage('stale',256);
  assert.deepEqual(await preview(),['file71.txt','file7.txt','file6.txt','file5.txt','file4.txt']);
  restored.referencePage(owner,256);
  await restored.pageHistory(owner,true);
  assert.equal(restored.snapshot().chat.rows[0].request,'ask 1');
  assert.deepEqual(await preview(),['file1.txt','file2.txt','file3.txt','file4.txt','file5.txt']);
  restored.referencePage(owner,128);
  await restored.pageHistory(owner,false);
  assert.deepEqual(await preview(),['file71.txt','file7.txt','file6.txt','file5.txt','file4.txt']);
});

test('aborted queued history expansion restores FIFO and waits for an explicit send even after restart',async()=>{
  const {c,source,requests,release,open}=await fixture();
  const owner=c.snapshot().chat.id;
  const references=encodeReferences([{start:0,text:'@source',name:'source',chat:source}]);
  c.draft('HOLD');await c.send();
  c.draft('@source',references);await c.send(true);
  c.draft('after reference');await c.send();
  const original=c.snapshot().chat.queuedMessages;
  assert.equal(original.length,2);
  assert.equal(original[0].references,references);
  const read=c.ports.chats.readHistory.bind(c.ports.chats);
  let attempts=0;
  c.ports.chats.readHistory=async(id,count)=>{
    if(id!==source)return read(id,count);
    attempts++;
    const error=Error('read interrupted');error.name='AbortError';throw error;
  };
  release();await c.runtime.idleConversation(owner);await c.flush();
  assert.equal(attempts,1);
  assert.equal(requests.length,2);
  assert.equal(c.snapshot().error,'');
  assert.deepEqual(c.snapshot().chat.queuedMessages,original);
  assert.deepEqual(c.ports.drafts.queue(owner),original);
  c.draft('a separate question');await c.send();await c.runtime.idleConversation(owner);
  assert.equal(attempts,1);
  assert.equal(requests.length,3);
  assert.deepEqual(c.snapshot().chat.queuedMessages,original);
  await c.flush();
  const next=await open();
  assert.equal(next.snapshot().chat.id,owner);
  assert.deepEqual(next.snapshot().chat.queuedMessages,original);
  assert.equal(requests.length,3);
  await next.steerQueued(original[0].id);await next.runtime.idleConversation(owner);
  assert.equal(requests.length,4);
  assert.match(requests[3],/source text/);
  assert.equal(next.ports.chats.get(owner)?.turns.at(-1)?.references,references);
  assert.deepEqual(next.snapshot().chat.queuedMessages,[original[1]]);
  await next.flush();
  assert.deepEqual((await open()).snapshot().chat.queuedMessages,[original[1]]);
});

test('cancelled file revalidation retains the same attachment and reference for recall after reopen',async()=>{
  const {c,release,open,requests}=await fixture();
  const owner=c.snapshot().chat.id;
  const file='77777777-7777-7777-7777-777777777777.txt~draft.txt';
  const references=encodeReferences([{start:0,text:'@draft.txt',name:'draft.txt',file}]);
  let checks=0;
  c.ports.attachments={select:async()=>[],thumbnail:()=>'',read:async()=>({text:''}),remove:async()=>{},
    readable:async()=>{
      if(++checks===1)return true;
      throw Error('CANCELLED');
    }};
  c.draft('HOLD');await c.send();
  c.ports.drafts.setAttachments(owner,[file]);
  c.draft('@draft.txt',references);await c.send();
  const original=c.snapshot().chat.queuedMessages;
  assert.equal(original.length,1);
  assert.deepEqual(original[0].attachments,[file]);
  assert.equal(original[0].references,references);
  release();await c.runtime.idleConversation(owner);await c.flush();
  assert.equal(checks,2);
  assert.equal(requests.length,2);
  assert.equal(c.snapshot().error,'');
  assert.deepEqual(c.snapshot().chat.queuedMessages,original);
  const next=await open();
  assert.deepEqual(next.snapshot().chat.queuedMessages,original);
  next.recallQueued(original[0].id,'');
  assert.equal(next.snapshot().chat.input,'@draft.txt');
  assert.equal(next.snapshot().chat.inputReferences,references);
  assert.deepEqual(next.snapshot().chat.attachments,[file]);
  assert.equal(requests.length,2);
});

test('ordinary queued reference read failure still reports its error and retains the original item',async()=>{
  const {c,source,release,open,requests}=await fixture();
  const owner=c.snapshot().chat.id;
  c.draft('HOLD');await c.send();
  c.draft('@source',encodeReferences([{start:0,text:'@source',name:'source',chat:source}]));await c.send();
  const original=c.snapshot().chat.queuedMessages;
  assert.equal(original.length,1);
  const read=c.ports.chats.readHistory.bind(c.ports.chats);
  c.ports.chats.readHistory=async(id,count)=>{
    if(id===source)throw Error('history lookup failed');
    return read(id,count);
  };
  release();await c.runtime.idleConversation(owner);await c.flush();
  assert.equal(requests.length,2);
  assert.match(c.snapshot().error,/引用的内容已不可用/);
  assert.deepEqual(c.snapshot().chat.queuedMessages,original);
  assert.deepEqual((await open()).snapshot().chat.queuedMessages,original);
});
