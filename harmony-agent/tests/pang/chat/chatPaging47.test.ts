import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository, ConversationDocument, ChatTurn } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';

class ReadCounter extends ConversationRepository {
  reads=0;
  override get(id:string){this.reads++;return super.get(id);}
}
function memory(){let value='';return {read:async()=>value,write:async(raw:string)=>{value=raw;}};}
test('a 2000-turn page reuses its source across repeated snapshots and rechecks after commit or restore',async()=>{
  const turns:ChatTurn[]=Array.from({length:2000},(_,n)=>({
    id:'r'+n,mode:'chat',request:'q'+n,reply:'a'+n,status:'completed',steps:[],notice:'',modelLabel:'sample',startedAt:n,endedAt:n+1
  }));
  const doc:ConversationDocument={version:1,selectedId:'long',conversations:[{
    id:'long',title:'Original',createdAt:1,updatedAt:2000,profileId:'',mode:'chat',turns
  }]};
  const chats=new ReadCounter({...memory(),readDocument:async()=>doc,writeChanges:async()=>{}},()=> 'unused');
  const drafts=new DraftRepository(memory());
  const profiles=new ProfileRepository(memory(),{put:async()=>{},remove:async()=>{},get:async()=>''},()=> 'profile');
  const c=new FoundationController({chats,drafts,profiles,uuid:()=> 'fixture',transport:()=>{throw Error('offline');},
    load:async()=>{await chats.load();await drafts.load();}});
  await c.initialize();
  const first=c.snapshot().chat,reads=chats.reads;
  assert.ok(first.rows.length>0&&first.rows.length<2000);
  assert.equal(first.rows.at(-1)?.request,'q1999');
  assert.equal(first.earlierTurns,2000-first.rows.length);
  for(let i=0;i<10;i++)assert.equal(c.snapshot().chat.rows.at(-1)?.reply,'a1999');
  c.pageHistory('long',true);
  const older=c.snapshot().chat;
  assert.ok(older.rows.length>first.rows.length);
  assert.equal(chats.reads,reads);
  await chats.rename('long','Changed');
  assert.equal(c.snapshot().chat.title,'Changed');
  assert.equal(chats.reads,reads+1);
  chats.acceptDocument({...doc,conversations:[{...doc.conversations[0],title:'Restored',turns:turns.slice(0,1)}]});
  assert.equal(c.snapshot().chat.title,'Restored');
  assert.equal(c.snapshot().chat.rows[0].request,'q0');
  assert.equal(chats.reads,reads+2);
});
