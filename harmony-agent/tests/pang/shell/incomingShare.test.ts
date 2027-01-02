import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { AttachmentShelf } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import { attachmentKey, isChatImage } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { isShareAction,normalizeSharedContent } from '../../../entry/src/main/ets/core/pang/shell/incomingShare';

class Storage{
  raw='';fail=false;
  async read(){return this.raw;}
  async write(raw:string){if(this.fail)throw Error('fixture');this.raw=raw;}
}
const app='fixture.self';
const image='file://media/Photo/123/image.jpg';
const document='file://docs/Documents/report.txt';
function fixture(){
  const history=new Storage(),draftData=new Storage(),requests:string[]=[],copies=new Map<string,string>();
  let count=0;
  const uuid=()=>'00000000-0000-0000-0000-'+String(++count).padStart(12,'0');
  const profile=new ProfileRepository(new Storage(),{put:async()=>{},get:async()=>'test-only',remove:async()=>{}},uuid);
  const shelf:AttachmentShelf={
    async receive(owner,files){
      return files.map(file=>{
        const key=attachmentKey(uuid(),file.image?'image.jpg':'note.txt',file.image);
        copies.set(key,owner);return key;
      });
    },
    thumbnail(){return 'file://fixture';},
    async read(owner,key){
      assert.equal(copies.get(key),owner);
      return isChatImage(key)?{text:'',image:'data:image/jpeg;base64,RklYVFVSRQ=='}:{text:'report contents'};
    },
    async remove(owner,key){assert.equal(copies.get(key),owner);copies.delete(key);},
    async select(){throw Error('no picker for incoming shares');}
  };
  async function open(cold=false){
    if(!profile.document.selectedId){
      await profile.load();
      await profile.save({id:'',protocol:'chat_completions',name:'Example',baseUrl:'https://model.example/v1',model:'example',models:['example'],streaming:false,screenshots:false,allowInsecureHttp:false},'test-only',true);
    }
    const chats=new ConversationRepository(history,uuid),drafts=new DraftRepository(draftData);
    const c=new FoundationController({chats,drafts,profiles:profile,attachments:shelf,uuid,load:async()=>{await chats.load();await drafts.load();},
      transport:()=>({post:async(_url,_headers,body)=>{requests.push(body);return JSON.stringify({choices:[{message:{role:'assistant',content:'received'},finish_reason:'stop'}]});},cancel(){}})});
    if(!cold)await c.initialize();
    return c;
  }
  return {open,history,draftData,requests,copies,shelf};
}
test('incoming content accepts only the two launch actions, deduplicates grants and removes redundant text',()=>{
  assert.ok(isShareAction('ohos.want.action.sendData'));
  assert.ok(isShareAction('ohos.want.action.sendMultipleData'));
  assert.equal(isShareAction('ohos.want.action.viewData'),false);
  const content=normalizeSharedContent([{uri:image,type:'general.jpeg'},{uri:image,text:image},{uri:document},{text:'abc'},{text:'  xyz '}],app);
  assert.deepEqual(content,{files:[{uri:image,image:true},{uri:document,image:false}],text:'abc\nxyz'});
  for(const uri of ['file:///private/files','file://fixture.self/documents/data','file://docs/../private','file://docs/%2e%2e/list','https://fixture.example/image','file://docs/%00']){
    assert.throws(()=>normalizeSharedContent([{uri}],app));
  }
  assert.throws(()=>normalizeSharedContent(Array.from({length:9},(_,i)=>({uri:image+i,type:'general.image'})),app));
  assert.throws(()=>normalizeSharedContent([{text:' '.repeat(8)}],app));
  assert.throws(()=>normalizeSharedContent([{text:'x'.repeat(8001)}],app));
});
test('cold share opens the ordinary composer, persists text and private copies, and requires an explicit Send',async()=>{
  const f=fixture();let c=await f.open(true);
  assert.ok(await c.receiveShare([{text:'Ask this'},{uri:image,type:'general.image'},{uri:document}],app));
  const chat=c.snapshot().chat;
  assert.equal(chat.input,'Ask this');assert.equal(chat.attachments?.length,2);
  assert.equal(c.snapshot().screen,'chat');assert.equal(f.requests.length,0);
  for(const raw of [f.history.raw,f.draftData.raw])assert.doesNotMatch(raw,/file:\/\/|Documents\/report|Photo\/123/);
  c=await f.open();assert.equal(c.snapshot().chat.id,chat.id);assert.equal(c.snapshot().chat.input,'Ask this');
  assert.deepEqual(c.snapshot().chat.attachments,chat.attachments);
  assert.equal((await c.previewAttachment(chat.attachments![1])).text,'report contents');
  await c.send();await c.runtime.idle();assert.equal(f.requests.length,1);
  assert.match(f.requests[0],/Ask this/);assert.match(f.requests[0],/report contents/);assert.match(f.requests[0],/RklYVFVSRQ==/);
  assert.doesNotMatch(f.requests[0],/file:\/\//);assert.equal((await f.open()).snapshot().chat.rows[0].reply,'received');
});
test('consecutive shares preserve an unsent draft and reopen on the most recent text-only draft',async()=>{
  const f=fixture();let c=await f.open();const first=c.snapshot().chat.id;
  c.draft('typed');c.navigateHub('settings');c.openSettingsCategory('Assistant');c.openLinePage('SpeechSettings');
  const one=c.receiveShare([{text:'shared one'}],app),two=c.receiveShare([{text:'shared two'}],app);
  assert.ok(await one);assert.ok(await two);assert.equal(c.snapshot().screen,'chat');assert.equal(c.snapshot().linePages.length,0);
  c=await f.open();assert.equal(c.snapshot().chat.input,'shared two');
  assert.deepEqual(c.ports.drafts.editors().map(d=>d.text).sort(),['shared one','shared two','typed']);
  await c.selectConversation(first);assert.equal(c.snapshot().chat.input,'typed');assert.equal(f.requests.length,0);
});
test('a failing file read or durable write leaves the original conversation and discards staged copies',async()=>{
  const f=fixture();const c=await f.open();const id=c.snapshot().chat.id;
  c.draft('original');await c.flush();
  for(const storage of [f.history,f.draftData]){
    storage.fail=true;assert.equal(await c.receiveShare([{uri:image,type:'general.image'}],app),false);storage.fail=false;
    assert.equal(c.snapshot().chat.id,id);assert.equal(c.snapshot().chat.input,'original');
    assert.equal(f.copies.size,0);assert.equal(f.requests.length,0);
  }
  f.shelf.receive=async()=>{throw Error('file://private');};
  assert.equal(await c.receiveShare([{uri:document}],app),false);assert.doesNotMatch(c.snapshot().error,/file:/);
});
test('system share is declared and routed by both cold and warm UIAbility paths',()=>{
  const read=(name:string)=>readFileSync(new URL('../../../entry/src/main/'+name,import.meta.url),'utf8');
  const skills=JSON.parse(read('module.json5')).module.abilities[0].skills;
  const share=skills.find((skill:{actions:string[]})=>skill.actions.includes('ohos.want.action.sendData'));
  assert.ok(share.actions.includes('ohos.want.action.sendMultipleData'));
  assert.deepEqual(share.uris.map((row:{utd:string})=>row.utd),['general.plain-text','general.hyperlink','general.image','general.file']);
  const source=read('ets/entryability/EntryAbility.ets');
  assert.equal(source.split('this.receive(want)').length,3);
  assert.match(source,/isShareAction\(want.action\)[\s\S]*?acceptShare/);
});

test('a large document share deduplicates grants and reopens every private copy, without sending',async()=>{
  const f=fixture(),c=await f.open(true);
  const grants=Array.from({length:132},(_,i)=>({uri:'file://docs/Documents/section-'+i+'.txt'}));
  assert.ok(await c.receiveShare([...grants,...grants,{text:'review later'}],app));
  const initial=c.snapshot().chat;
  assert.equal(initial.attachments?.length,132);
  assert.equal(f.copies.size,132);
  const reopened=await f.open();
  assert.equal(reopened.snapshot().chat.id,initial.id);
  assert.deepEqual(reopened.snapshot().chat.attachments,initial.attachments);
  assert.equal((await reopened.previewAttachment(initial.attachments![131])).text,'report contents');
  assert.doesNotMatch(f.draftData.raw,/file:\/\/|Documents\/section/);
  assert.equal(f.requests.length,0);
});

test('Ask card never reads files on arrival. Rejection, close and direct draft are distinct',async()=>{
  const f=fixture(),c=await f.open();
  await c.askShared([{uri:'file://fixture.self/cache/private'}],app);
  assert.equal(c.snapshot().ask?.unreadable,true);
  assert.equal(await c.ask.prepare('open'),false);
  assert.ok(c.back());
  await c.askShared([{text:'caption'},{uri:image,type:'general.image'}],app);
  assert.equal(c.snapshot().ask?.files,1);
  await c.ask.submit('read',false,'reference only');
  assert.equal(f.copies.size,0);assert.equal(f.requests.length,0);
  assert.ok(await c.ask.prepare('review'));
  assert.equal(f.copies.size,1);
  const next=await f.open();
  assert.equal(next.snapshot().chat.input,'caption\n\nreview');
  assert.equal(next.snapshot().chat.attachments?.length,1);assert.equal(f.requests.length,0);
});

test('Ask prompt has no tools. Continue archives only final replies in one durable conversation, with retry on write failure',async()=>{
  const f=fixture(),c=await f.open();
  await c.askShared([{text:'quoted text'}],app);
  assert.equal(f.requests.length,0);
  await c.ask.submit('explain',false,'quoted material is reference only');
  assert.equal(c.snapshot().ask?.reply?.body,'received');
  const payload=JSON.parse(f.requests[0]);
  assert.equal(payload.tools?.length||0,0);
  assert.equal(payload.messages[0].content,'quoted material is reference only');
  assert.equal(payload.messages.at(-1).content,'explain\n{"quotation":"quoted text"}');
  await c.ask.submit('shorter',false,'quoted material is reference only');
  const question=JSON.parse(f.requests[1]).messages.at(-1).content;
  assert.deepEqual(JSON.parse(question.split('\n')[1]).earlier,[{asked:'explain',answered:'received'}]);
  assert.doesNotMatch(f.history.raw,/quoted text/);
  f.history.fail=true;assert.equal(await c.ask.prepare('shorter'),false);
  assert.ok(c.snapshot().ask?.openError);f.history.fail=false;
  assert.ok(await c.ask.prepare('shorter'));assert.equal(c.snapshot().ask,undefined);
  const next=await f.open(),chat=next.ports.chats.get(next.snapshot().chat.id)!;
  assert.deepEqual(chat.turns.map(t=>[t.request,t.reply]),[['explain\n\nquoted text','received'],['shorter','received']]);
  assert.equal(f.requests.length,2);
});

test('Ask replaces only a live editable quoted range and never overwrites a changed draft',async()=>{
  const f=fixture(),c=await f.open(),id=c.snapshot().chat.id;
  c.draft('a sentence here');
  assert.ok(c.askDraft(id,2,10));
  await c.ask.submit('rewrite',true,'only new text');
  assert.ok(c.snapshot().ask?.reply?.replace);
  c.draft('changed');
  assert.equal(await c.ask.prepare('',true),false);assert.equal(c.ports.drafts.message(id).text,'changed');
  assert.ok(c.back());c.draft('a sentence here');
  assert.ok(c.askDraft(id,2,10));await c.ask.submit('rewrite',true,'only new text');
  assert.ok(await c.ask.prepare('',true));
  assert.equal((await f.open()).snapshot().chat.input,'a received here');
});

test('a mixed share warns about unreadable entries, opens only the confirmed external file and keeps it after restart',async()=>{
  const f=fixture(),c=await f.open();
  await c.askShared([{text:'notes'}, {uri:'file://fixture.self.extra/cache/own'},
    {uri:document}, {uri:'file://docs/%zz/bad'}, {uri:document}],app);
  assert.equal(c.snapshot().ask?.unreadable,true);
  assert.equal(c.snapshot().ask?.files,1);
  assert.equal(c.snapshot().ask?.selection,'notes');
  assert.equal(f.copies.size,0);
  assert.equal(f.requests.length,0);
  assert.ok(await c.ask.prepare('read later'));
  assert.equal(f.copies.size,1);
  const resumed=await f.open();
  assert.equal(resumed.snapshot().chat.input,'notes\n\nread later');
  assert.equal(resumed.snapshot().chat.attachments?.length,1);
  assert.doesNotMatch(f.draftData.raw,/file:\/\/|cache|%zz/);
  assert.equal(f.requests.length,0);
});

test('unavailable share items leave valid plain text usable, a denied file by itself cannot be prepared',async()=>{
  const f=fixture(),c=await f.open();
  await c.askShared([{uri:'file://fixture.self.extra/cache/own'}],app);
  assert.equal(c.snapshot().ask?.unreadable,true);
  assert.equal(await c.ask.prepare('open'),false);
  assert.ok(c.back());
  await c.askShared([{uri:'file://fixture.self/cache/own',text:'notes'},{text:'more'}],app);
  assert.equal(c.snapshot().ask?.unreadable,true);
  assert.equal(c.snapshot().ask?.files,0);
  assert.equal(c.snapshot().ask?.selection,'notes\nmore');
  assert.ok(await c.ask.prepare(''));
  assert.equal(c.snapshot().chat.input,'notes\nmore');
  assert.equal(f.copies.size,0);
  assert.equal(f.requests.length,0);
});

function cited(chat:string,name='@A',start=0):string{
  return JSON.stringify([{start,text:name,name:name.slice(1),chat}]);
}

test('failed Ask replacement restores the original reference identities, retention and offsets on reopen',async()=>{
  const f=fixture(),c=await f.open(),id=c.snapshot().chat.id;
  const text='@A and @B';
  const refs=JSON.stringify([{start:0,text:'@A',name:'A',chat:'source-a'},{start:7,text:'@B',name:'B',chat:'source-b'}]);
  c.draft(text,refs);await c.flush();
  const original=c.ports.drafts.message(id);
  assert.ok(c.askDraft(id,0,2));await c.ask.submit('rewrite',true,'only new text');
  f.draftData.fail=true;
  assert.equal(await c.ask.prepare('',true),false);
  f.draftData.fail=false;
  assert.deepEqual(c.ports.drafts.message(id),original);
  await c.flush();
  const restored=await f.open();
  assert.equal(restored.snapshot().chat.input,text);
  assert.equal(restored.snapshot().chat.inputReferences,refs);
  assert.ok(await c.ask.prepare('',true));
  const updated=await f.open();
  assert.equal(updated.snapshot().chat.input,'received and @B');
  assert.equal(updated.snapshot().chat.inputReferences,cited('source-b','@B',13));
});

test('Ask rejects a same-label reference to a different object and never overwrites it',async()=>{
  const f=fixture(),c=await f.open(),id=c.snapshot().chat.id;
  c.draft('@A',cited('source-a'));
  assert.ok(c.askDraft(id,0,2));await c.ask.submit('rewrite',true,'only new text');
  c.draft('@A',cited('source-b'));
  assert.equal(await c.ask.prepare('',true),false);
  assert.equal(c.ports.drafts.message(id).references,cited('source-b'));
  await c.flush();
  assert.equal((await f.open()).snapshot().chat.inputReferences,cited('source-b'));
});

test('late Ask write failure cannot undo a newer same-text reference edit',async()=>{
  const f=fixture(),c=await f.open(),id=c.snapshot().chat.id;
  c.draft('rewrite @A',cited('source-a','@A',8));await c.flush();
  assert.ok(c.askDraft(id,0,7));await c.ask.submit('rewrite',true,'only new text');
  const write=f.draftData.write.bind(f.draftData);
  f.draftData.write=async(raw:string)=>{
    assert.ok(raw.includes('received @A'));
    c.draft('received @A',cited('source-b','@A',9));
    throw Error('interrupted write');
  };
  assert.equal(await c.ask.prepare('',true),false);
  f.draftData.write=write;
  await c.flush();
  const next=await f.open();
  assert.equal(next.snapshot().chat.input,'received @A');
  assert.equal(next.snapshot().chat.inputReferences,cited('source-b','@A',9));
});

test('share rollback releases imported files while keeping a newer referenced draft',async()=>{
  const f=fixture(),c=await f.open(),id=c.snapshot().chat.id;
  const write=f.draftData.write.bind(f.draftData);
  f.draftData.write=async(raw:string)=>{
    if(!raw.includes('incoming text'))return write(raw);
    f.draftData.write=write;
    c.draft('@A',cited('source-a'));
    throw Error('interrupted write');
  };
  assert.equal(await c.receiveShare([{text:'incoming text'},{uri:document}],app),false);
  assert.equal(f.copies.size,0);
  assert.equal(c.ports.drafts.message(id).text,'@A');
  assert.equal(c.ports.drafts.message(id).references,cited('source-a'));
  assert.deepEqual(c.ports.drafts.message(id).attachments,[]);
  await c.flush();
  assert.equal((await f.open()).snapshot().chat.inputReferences,cited('source-a'));
});

test('a rewrite that repeats a reference label leaves plain text instead of binding the old object',async()=>{
  const f=fixture(),c=await f.open(),id=c.snapshot().chat.id;
  c.ports.transport=()=>({cancel(){},post:async()=>JSON.stringify({choices:[
    {message:{role:'assistant',content:'@A'},finish_reason:'stop'}
  ]})});
  c.draft('@A',cited('source-a'));await c.flush();
  assert.ok(c.askDraft(id,0,2));await c.ask.submit('rewrite',true,'only new text');
  assert.ok(await c.ask.prepare('',true));
  const next=await f.open();
  assert.equal(next.snapshot().chat.input,'@A');
  assert.equal(next.snapshot().chat.inputReferences,undefined);
});

test('a file added while a share is being copied prevents replacing the live draft',async()=>{
  const f=fixture(),c=await f.open(),id=c.snapshot().chat.id;
  const keep=attachmentKey('77777777-7777-7777-7777-777777777777','notes.txt');
  const receive=f.shelf.receive!;
  f.shelf.receive=async(owner,files)=>{
    const keys=await receive(owner,files);
    // Mirror the picker, including committing the owner of a previously
    // empty conversation before the independent share callback returns.
    c.ports.drafts.setAttachments(id,[keep]);
    await c.ports.chats.select(id);
    await c.ports.drafts.flush();
    return keys;
  };
  assert.equal(await c.receiveShare([{text:'incoming text'},{uri:document}],app),false);
  assert.equal(f.copies.size,0);
  assert.equal(c.ports.drafts.message(id).text,'');
  assert.deepEqual(c.ports.drafts.message(id).attachments,[keep]);
  await c.flush();
  const next=await f.open();
  assert.equal(next.snapshot().chat.id,id);
  assert.deepEqual(next.snapshot().chat.attachments,[keep]);
});
