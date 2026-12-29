import { queuedPreview } from '../../../entry/src/main/ets/core/pang/chat/queuePreview';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { queuedMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import test from 'node:test';
import assert from 'node:assert/strict';
import { maskPangQueuePreview } from '../../../entry/src/main/ets/core/pang/chat/queuePreview';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';

// These are intentionally fabricated strings, not actual credentials.
const fakeKey='sk-'+'fixture1'.repeat(4);
const mask=(value:string)=>value.slice(0,8)+'•'.repeat(value.length-8);
test('fixed Android recognized-key display masking and queue single-line whitespace; ordinary text stays literal',()=>{
  const github='ghp_'+'A'.repeat(36),jwt='eyJ'+'A'.repeat(12)+'.eyJ'+'B'.repeat(12)+'.'+'C'.repeat(14);
  const aws='AKIA'+'A'.repeat(16);
  for(const value of [fakeKey,github,jwt,aws]){
    assert.equal(maskPangQueuePreview('  use\n'+value+'  please '),'use '+mask(value)+' please');
    assert.equal(maskPangQueuePreview(value),mask(value));
  }
  for(const value of ['sk-ordinary-nondigit-label-abcdefgh','password=fixture','otp 123456','look https://user@example.invalid']){
    assert.equal(maskPangQueuePreview(value),value);
  }
});
test('display masks recognized URL password and private-key body, including overlapping token and one-line key without exposing raw body',()=>{
  const endpoint='https://fixture:'+fakeKey+'@example.invalid/path';
  assert.equal(maskPangQueuePreview(endpoint),'https://fixture:'+'•'.repeat(fakeKey.length)+'@example.invalid/path');
  const head='-----BEGIN RSA PRIVATE KEY-----',foot='-----END RSA PRIVATE KEY-----';
  const body='ABCDEF\nABCD';
  assert.equal(maskPangQueuePreview(head+'\n'+body+'\n'+foot),head+' •••••• •••• '+foot);
  assert.equal(maskPangQueuePreview(head+'ABCD'+foot),head+'••••'+foot);
});

class Storage {raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;}}
test('actual local controller queue privacy projection does not change the original recalled draft; manual stop keeps it unsent', {timeout:10000}, async()=>{
  let seq=0,requests=0,entered:()=>void=()=>{},finish:()=>void=()=>{};
  const started=new Promise<void>(resolve=>{entered=resolve;});
  const reply=new Promise<void>(resolve=>{finish=resolve;});
  const profiles=new ProfileRepository(new Storage(),{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'fixture-profile');
  await profiles.load();
  await profiles.save({id:'',name:'fixture',baseUrl:'https://fixture.invalid/v1',model:'fixture',models:['fixture'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  const chats=new ConversationRepository(new Storage(),()=> 'c'+ ++seq),drafts=new DraftRepository(new Storage());
  const c=new FoundationController({chats,profiles,drafts,uuid:()=> 'r'+ ++seq,load:async()=>{await chats.load();await drafts.load();},
    transport:()=>({async post(){
      requests++;entered();await reply;
      return JSON.stringify({choices:[{message:{role:'assistant',content:'synthetic first reply'},finish_reason:'stop'}]});
    },cancel(){finish();}})});
  await c.initialize();
  try{
    c.draft('first fixture');await c.send();await started;
    const unsent='review '+fakeKey+'\nfixture only';
    c.draft(unsent);await c.send();
    const queued=c.snapshot().chat.queuedMessages[0];
    assert.equal(requests,1);assert.equal(queued.content,unsent);
    assert.equal(maskPangQueuePreview(queued.content),'review '+mask(fakeKey)+' fixture only');
    assert.equal(c.snapshot().chat.queuedMessages[0].content,unsent);
    c.stop();await c.runtime.idle();
    assert.equal(requests,1);assert.equal(c.snapshot().chat.rows[0].resultStatus,'stopped');
    assert.equal(c.snapshot().chat.queuedMessages[0].id,queued.id);
    c.draft('draft fixture');c.recallQueued(queued.id,'draft fixture');
    assert.equal(c.snapshot().chat.input,'draft fixture\n'+unsent);
    assert.equal(c.snapshot().chat.queuedMessages.length,0);
    assert.equal(requests,1);
  }finally{finish();await c.runtime.idle();await c.flush();}
});

test('attachment-only queued previews count images and documents, hide file names and survive draft reopening',async()=>{
  let raw='';
  const store={async read(){return raw;},async write(value:string){raw=value;}};
  const keys=['private.pdf','private.png','secret.jpg'].map((name,i)=>attachmentKey('12345678-1234-1234-1234-12345678900'+i,name));
  const photos={...queuedMessage('queue-photos','   '),attachments:keys.slice(1)};
  const files={...queuedMessage('queue-files',''),attachments:[keys[0]]};
  const mixed={...queuedMessage('queue-mixed',' next\n message '),attachments:keys};
  const repo=new DraftRepository(store);await repo.load();repo.setQueue('chat',[photos,files,mixed]);await repo.flush();
  const reopened=new DraftRepository(store);await reopened.load();
  const rows=reopened.queue('chat');
  assert.deepEqual(rows.map(queuedPreview),[{text:'',images:2,files:0},{text:'',images:0,files:1},{text:'next message',images:2,files:1}]);
  assert.deepEqual(rows[2].attachments,keys);
  assert.equal(rows[2].content,mixed.content);
});
