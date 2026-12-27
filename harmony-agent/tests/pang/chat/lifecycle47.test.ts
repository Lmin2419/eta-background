import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { HttpTransport } from '../../../entry/src/main/ets/core/model';

class Storage {
  raw='';
  async read(){return this.raw;}
  async write(raw:string){this.raw=raw;}
}
function gate(){
  let release:()=>void=()=>{};
  const promise=new Promise<void>(resolve=>{release=resolve;});
  return {release,wait:()=>promise};
}
const delta=(content:string)=>'data: '+JSON.stringify({choices:[{delta:{content},finish_reason:null}]})+'\n\n';
const done='data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n';
import { ChatNotifications } from '../../../entry/src/main/ets/core/notices/chatNotifications';
import { TaskLedger } from '../../../entry/src/main/ets/core/runtime';

for(const scenario of ['hidden','resume','timeout','stop']){
  test('A8/D2 '+scenario+' uses one request and one terminal notification',{timeout:10000},async()=>{
    let sequence=0,now=1,calls=0;
    const uuid=()=>String(++sequence).padStart(20,'0');
    const chatData=new Storage(),chats=new ConversationRepository(chatData,uuid),drafts=new DraftRepository(new Storage());
    const profiles=new ProfileRepository(new Storage(),{get:async()=>'',put:async()=>{},remove:async()=>{}},uuid);
    await profiles.load();
    await profiles.save({id:'',name:'sample',baseUrl:'https://fixture.invalid/v1',model:'fixture',models:['fixture'],
      streaming:true,screenshots:false,allowInsecureHttp:false},'',false);
    const ready=gate(),next=gate(),cards=new Set<number>();
    const ledger=new TaskLedger(new Storage(),uuid);await ledger.load();
    const notices=new ChatNotifications(ledger,new Storage(),{
      request:async()=>true,enabled:async()=>true,activeIds:async()=>[...cards],canAlert:async()=>false,
      publish:async v=>{cards.add(v.id);},cancel:async id=>{cards.delete(id);}
    },()=>{});
    await notices.load();await notices.toggle();
    const transport=():HttpTransport=>({
      async post(){throw Error('unexpected post');},cancel(){next.release();},
      async stream(_url,_headers,_body,chunk){
        calls++;chunk(delta('before'));ready.release();await next.wait();chunk(delta('after'));chunk(done);
      }
    });
    const c=new FoundationController({chats,drafts,profiles,uuid,transport,elapsed:()=>now,
      chatNotifications:notices,continueCurrentTextInBackground:true,load:async()=>{await chats.load();await drafts.load();}});
    c.subscribe(()=>c.runtime.publishProgress(row=>notices.observe(row)));
    await c.initialize();c.draft('continue');await c.send();await ready.wait();
    const id=c.snapshot().chat.id;
    c.foreground(false);await c.flush();await notices.flush();
    assert.equal(chats.get(id)?.turns[0].reply,'before');
    assert.equal(ledger.list()[0].state,'running');
    if(scenario==='stop')assert.ok(notices.stop(ledger.list()[0],c.runtime.activity(id)!.id,()=>c.runtime.stop(id)));
    now+=scenario==='timeout'?300001:299999;
    if(scenario!=='hidden')c.foreground(true);
    next.release();await c.runtime.idle();await notices.flush();c.foreground(true);await c.flush();
    const reopened=new ConversationRepository(chatData,uuid);await reopened.load();
    const turn=reopened.get(id)!.turns[0];
    assert.equal(calls,1);assert.equal(ledger.list().length,1);
    assert.equal(turn.status,scenario==='timeout'?'failed':scenario==='stop'?'stopped':'completed');
    assert.equal(turn.reply,turn.status==='completed'?'beforeafter':'before');
    assert.equal(ledger.list()[0].state,scenario==='stop'?'cancelled':turn.status);
    if(scenario==='timeout')assert.match(turn.notice,/超时/);
  });
}
