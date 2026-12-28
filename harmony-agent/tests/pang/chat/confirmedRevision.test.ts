// Ordinary app-local conversation mutation regression. No external transport,
// device operation, automatic model request or change to confirmation logic.
import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';

class Storage {raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;}}
interface FixtureMessage {role:string;content:string}
async function fixture(){
  let seq=0;
  const requests:FixtureMessage[][]=[];
  const profiles=new ProfileRepository(new Storage(),{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'fixture-profile');
  await profiles.load();
  await profiles.save({id:'',name:'fixture',baseUrl:'https://fixture.invalid/v1',model:'fixture',models:['fixture'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  const chats=new ConversationRepository(new Storage(),()=> 'c'+ ++seq),drafts=new DraftRepository(new Storage());
  const c=new FoundationController({chats,profiles,drafts,uuid:()=> 'r'+ ++seq,
    load:async()=>{await chats.load();await drafts.load();},
    transport:()=>({async post(_url,_headers,body){
      const payload=JSON.parse(body);
      assert.equal(payload.tools,undefined);
      requests.push(payload.messages);
      return JSON.stringify({choices:[{message:{role:'assistant',content:'fixture answer '+requests.length},finish_reason:'stop'}]});
    },cancel(){}})});
  await c.initialize();
  for(const input of ['first fixture question','second fixture question','later fixture question']){
    c.draft(input);await c.send();await c.runtime.idle();
  }
  c.draft('unsent fixture draft');
  return {c,chats,requests};
}

test('prior-turn regeneration requires explicit confirmation, excludes obsolete replies/later turns from the one admitted request',async()=>{
  const f=await fixture();
  const before=f.c.snapshot().chat;
  assert.equal(f.requests.length,3);
  const target=before.rows[1].id+'-assistant';
  await f.c.requestMessageMutation(target,'regenerate');
  const pending=f.c.snapshot().mutation;
  assert.deepEqual(pending,{conversationId:before.id,messageId:target,turnId:before.rows[1].id,laterTurns:1,kind:'regenerate'});
  assert.equal(f.requests.length,3);assert.deepEqual(f.c.snapshot().chat.rows,before.rows);
  f.c.dismissMessageMutation();
  assert.equal(f.c.snapshot().mutation,null);assert.deepEqual(f.c.snapshot().chat.rows,before.rows);
  assert.equal(f.c.snapshot().chat.input,before.input);assert.equal(f.requests.length,3);
  await f.c.requestMessageMutation(target,'regenerate');
  assert.equal(f.c.snapshot().mutation?.laterTurns,1);assert.equal(f.requests.length,3);
  await f.c.confirmMessageMutation();await f.c.runtime.idle();
  assert.equal(f.requests.length,4);
  assert.deepEqual(f.requests[3].filter(m=>m.role==='user'||m.role==='assistant'),[
    {role:'user',content:'first fixture question'},{role:'assistant',content:'fixture answer 1'},
    {role:'user',content:'second fixture question'}
  ]);
  const after=f.c.snapshot().chat;
  assert.deepEqual(after.rows.map(row=>[row.request,row.reply]),[
    ['first fixture question','fixture answer 1'],['second fixture question','fixture answer 4']
  ]);
  assert.equal(after.input,'unsent fixture draft');assert.equal(f.c.snapshot().mutation,null);
  assert.equal(f.chats.get(after.id)?.turns[1].revisionOf,before.rows[1].id);
  const revisedMessage=after.rows[1].id+'-assistant';
  await f.c.requestMessageMutation(revisedMessage,'delete');
  assert.equal(f.c.snapshot().mutation?.turnId,after.rows[1].id);
  assert.equal(f.c.snapshot().mutation?.kind,'delete');
  f.c.dismissMessageMutation();
  assert.deepEqual(f.c.snapshot().chat.rows,after.rows);assert.equal(f.c.snapshot().chat.input,after.input);
  await f.c.requestMessageMutation(revisedMessage,'delete');await f.c.confirmMessageMutation();
  assert.deepEqual(f.c.snapshot().chat.rows,[after.rows[0]]);
  assert.equal(f.c.snapshot().chat.input,after.input);assert.equal(f.requests.length,4);
  await f.c.flush();
});
test('prior-turn deletion shows actual later-turn count, cancel retains history, explicit confirm alone truncates without a request',async()=>{
  const f=await fixture(),before=f.c.snapshot().chat;
  const target=before.rows[1].id+'-assistant';
  await f.c.requestMessageMutation(target,'delete');
  assert.deepEqual(f.c.snapshot().mutation,{conversationId:before.id,messageId:target,turnId:before.rows[1].id,laterTurns:1,kind:'delete'});
  assert.deepEqual(f.c.snapshot().chat.rows,before.rows);assert.equal(f.requests.length,3);
  f.c.dismissMessageMutation();
  assert.equal(f.c.snapshot().mutation,null);assert.deepEqual(f.c.snapshot().chat.rows,before.rows);
  assert.equal(f.c.snapshot().chat.input,before.input);
  await f.c.requestMessageMutation(target,'delete');assert.equal(f.c.snapshot().mutation?.laterTurns,1);
  await f.c.confirmMessageMutation();await f.c.runtime.idle();
  assert.equal(f.requests.length,3);assert.deepEqual(f.c.snapshot().chat.rows,[before.rows[0]]);
  assert.equal(f.c.snapshot().chat.input,before.input);assert.equal(f.c.snapshot().mutation,null);
  await f.c.flush();
});

test('a second tap cannot redirect the current confirmation to another message or action',async()=>{
  const {c,requests}=await fixture();
  const before=c.snapshot().chat;
  await c.requestMessageMutation(before.rows[1].id+'-assistant','delete');
  const original=c.snapshot().mutation;
  assert.equal(original?.kind,'delete');
  await c.requestMessageMutation(before.rows[2].id+'-assistant','regenerate');
  assert.deepEqual(c.snapshot().mutation,original);
  assert.equal(requests.length,3);
  assert.deepEqual(c.snapshot().chat.rows,before.rows);
  c.dismissMessageMutation();
  assert.equal(c.snapshot().mutation,null);
});
