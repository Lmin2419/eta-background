// App-local chat stop and disconnected-response regression using only an in-memory fake transport.
// No network, device tools, or implicit sends.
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
async function untilVisible(check:()=>boolean){
  for(let i=0;i<100;i++){if(check())return;await new Promise(resolve=>setTimeout(resolve,20));}
  assert.fail('expected live partial text to be displayed');
}

for(const reason of ['stop','disconnect'] as const){
  test('A3 '+reason+' keeps received partial, prior history and unsent draft over a cold load, never resends',{timeout:10000},async()=>{
    let seq=0,requests=0,unexpected=0;
    const chatStorage=new Storage(),draftStorage=new Storage(),profileStorage=new Storage();
    const profiles=new ProfileRepository(profileStorage,{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'fixture-profile');
    await profiles.load();
    await profiles.save({id:'',name:'fixture',baseUrl:'https://fixture.invalid/v1',model:'fixture',models:['fixture'],streaming:true,screenshots:false,allowInsecureHttp:false},'',false);
    const chats=new ConversationRepository(chatStorage,()=> 'c'+ ++seq);
    const drafts=new DraftRepository(draftStorage);
    const partialReceived=gate(),release=gate();
    let controller:FoundationController;
    const transport=():HttpTransport=>({
      async post(){unexpected++;throw Error('fixture never permits non-stream transport');},
      cancel(){release.release();},
      async stream(_url,_headers,body,onChunk){
        const call=++requests;
        const payload=JSON.parse(body);
        assert.equal(payload.tools,undefined);
        if(call===1){onChunk(delta('previous complete fixture reply'));onChunk(done);return;}
        if(call!==2){unexpected++;throw Error('unexpected repeated fake request');}
        onChunk(delta('received partial fixture reply'));partialReceived.release();
        await release.wait();
        if(reason==='disconnect')throw Error('synthetic streaming disconnection');
        // A cancelled provider can still deliver a buffered final chunk. It must
        // not become a completed result or obscure the already received partial.
        onChunk(delta(' late response must not appear'));onChunk(done);
      }
    });
    controller=new FoundationController({chats,profiles,drafts,uuid:()=> 'r'+ ++seq,transport,
      load:async()=>{await chats.load();await drafts.load();}});
    await controller.initialize();
    try{
      controller.draft('first fixture');await controller.send();await controller.runtime.idle();
      assert.equal(requests,1);
      const prior=controller.snapshot().chat.rows[0];
      assert.equal(prior.reply,'previous complete fixture reply');assert.equal(prior.resultStatus,'completed');
      const conversationId=controller.snapshot().chat.id;
      controller.draft('second fixture');await controller.send();await partialReceived.wait();
      await untilVisible(()=>controller.snapshot().chat.rows[1]?.reply==='received partial fixture reply');
      assert.equal(controller.snapshot().chat.active,true);
      controller.draft('unsent fixture draft');
      if(reason==='stop')controller.stop();else release.release();
      await controller.runtime.idle();await controller.flush();
      const state=controller.snapshot().chat,row=state.rows[1];
      assert.equal(state.active,false);assert.equal(state.id,conversationId);
      assert.equal(row.resultStatus,reason==='stop'?'stopped':'failed');
      assert.equal(row.reply,'received partial fixture reply');
      assert.equal(state.input,'unsent fixture draft');assert.equal(requests,2);assert.equal(unexpected,0);
      assert.equal(state.queuedMessages.length,0);assert.equal(state.rows.length,2);assert.deepEqual(state.rows[0],prior);
      assert.match(row.notice,/已保留收到的部分内容，不代表任务已完成/);
      assert.equal(state.error,reason==='disconnect'?'synthetic streaming disconnection':'已停止生成，收到的内容已保留');
      if(reason==='disconnect')assert.match(row.notice,/不会自动重复执行/);
      else assert.match(row.notice,/已停止生成/);
      const recovered=new ConversationRepository(chatStorage,()=> 'unused');
      const recoveredDrafts=new DraftRepository(draftStorage);
      assert.equal(await recovered.load(),0);await recoveredDrafts.load();
      assert.equal(recovered.selectedId,conversationId);
      assert.equal(recovered.get(conversationId)?.turns[0].reply,prior.reply);
      assert.equal(recovered.get(conversationId)?.turns[1].reply,row.reply);
      assert.equal(recovered.get(conversationId)?.turns[1].status,row.resultStatus);
      assert.equal(recovered.get(conversationId)?.turns[1].notice,row.notice);
      assert.equal(recoveredDrafts.message(conversationId).text,'unsent fixture draft');
      assert.equal(requests,2);
    }finally{release.release();await controller.runtime.idle();await controller.flush();}
  });
}
