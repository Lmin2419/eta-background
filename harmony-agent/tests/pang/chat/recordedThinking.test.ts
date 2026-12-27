// The actual ordinary-chat controller and repository, with in-memory synthetic
// provider data only. No external service, tools, or device work.
import test from 'node:test';
import assert from 'node:assert/strict';
import { recordedThinkingCount } from '../../../entry/src/main/ets/core/pang/chat/recordedThinking';
import { AgentChatMessageUi,thinkingMessage,agentMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { HttpTransport } from '../../../entry/src/main/ets/core/model';
import { toTimelineEntries } from '../../../entry/src/main/ets/core/eta/agentChatTimelineEntries';
import { MarkdownRenderSession } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';

class Storage {raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;}}
function latch(){let open=()=>{};const wait=new Promise<void>(resolve=>open=resolve);return {open:()=>open(),wait};}
function chunk(delta:Record<string,string>):string{return 'data: '+JSON.stringify({choices:[{delta,finish_reason:null}]})+'\n\n';}
const done='data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n';
const first='Recorded fixture thought A. ',second='Recorded fixture thought B.',answer='Synthetic final answer.';
async function until(check:()=>boolean):Promise<void>{
  for(let i=0;i<100;i++){if(check())return;await new Promise(resolve=>setTimeout(resolve,20));}
  assert.fail('expected genuine controller projection');
}
function thought(messages:AgentChatMessageUi[]){return messages.find(message=>message.kind==='thinking');}
test('recorded thought count excludes empty wait placeholders, repeated stable identities and non-thinking message content',()=>{
  const recorded=thinkingMessage('r-think',first+second,false);
  assert.equal(recordedThinkingCount([thinkingMessage('pending','',true),thinkingMessage('white','   ',false),agentMessage('a','thinking text',false)]),0);
  assert.equal(recordedThinkingCount([recorded,{...recorded},thinkingMessage('','unknown identity',false)]),1);
  assert.equal(recordedThinkingCount([recorded,thinkingMessage('other','other actual received record')]),2);
});
test('manual work section starts collapsed even if the actual nested thinking tail is streaming and can toggle independently',()=>{
  const work=new MarkdownRenderSession(),nested=new MarkdownRenderSession();
  try{
    assert.equal(work.thinkingExpanded(false),false);
    assert.equal(nested.thinkingExpanded(true),true);
    work.toggleWork(false);assert.equal(work.thinkingExpanded(false),true);
    assert.equal(nested.thinkingExpanded(true),true);assert.equal(nested.thinkingAutomatic(),true);
    assert.equal(work.thinkingExpanded(false),true); // user-open state survives settlement
    work.toggleWork(false);assert.equal(work.thinkingExpanded(false),false);
    assert.equal(nested.thinkingExpanded(false),false);
  }finally{work.dispose();nested.dispose();}
});
for(const outcome of ['completed','stopped','withoutThinking'] as const){
  test('A5 '+outcome+' preserves only genuine received reasoning in stable local turn records',{timeout:10000},async()=>{
    let seq=0,calls=0;const id=()=> 'fixture-'+String(++seq);
    const storage=new Storage(),draftStorage=new Storage(),profiles=new ProfileRepository(new Storage(),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
    await profiles.load();
    await profiles.save({id:'',name:'Synthetic',baseUrl:'https://fixture.invalid/v1',model:'fixture',models:['fixture'],streaming:true,screenshots:false,allowInsecureHttp:false},'',false);
    const chats=new ConversationRepository(storage,id),drafts=new DraftRepository(draftStorage);
    const entered=latch(),sendThought=latch(),sendAnswer=latch(),finish=latch();
    let cancelled=false;
    const transport=():HttpTransport=>({
      cancel(){cancelled=true;sendThought.open();sendAnswer.open();finish.open();},
      async post(){assert.fail('fixture only allows streaming');},
      async stream(_url,_headers,body,onChunk){
        calls++;assert.equal(calls,1);assert.equal(JSON.parse(body).tools,undefined);
        entered.open();await sendThought.wait;if(cancelled)throw Error('CANCELLED');
        if(outcome!=='withoutThinking'){
          onChunk(chunk({reasoning_content:first}));onChunk(chunk({reasoning_content:second}));
        }
        await sendAnswer.wait;if(cancelled)throw Error('CANCELLED');
        onChunk(chunk({content:answer}));
        await finish.wait;if(cancelled)throw Error('CANCELLED');
        onChunk(done);
      }
    });
    const controller=new FoundationController({chats,profiles,drafts,uuid:id,transport,load:async()=>{await chats.load();await drafts.load();}});
    await controller.initialize();
    try{
      controller.draft('ordinary synthetic question');await controller.send();
      await entered.wait;
      const conversation=controller.snapshot().chat.id;
      let state=controller.snapshot().chat;
      assert.equal(state.active,true);assert.equal(recordedThinkingCount(state.messages),0);
      assert.ok(state.messages.every(m=>m.kind!=='tool'&&m.kind!=='toolSummary'));
      sendThought.open();
      if(outcome!=='withoutThinking'){
        await until(()=>thought(controller.snapshot().chat.messages)?.content===first+second);
        const received=controller.snapshot().chat.messages;
        const row=thought(received)!;
        assert.equal(row.isStreaming,true);
        assert.equal(recordedThinkingCount(received),1);
        assert.equal(row.id,controller.snapshot().chat.rows[0].id+'-thinking');
        const timeline=toTimelineEntries(received);assert.equal(timeline.filter(entry=>entry.kind==='work').length,1);
        assert.ok(received.every(m=>m.kind!=='tool'&&m.kind!=='toolSummary'));
        if(outcome==='stopped'){controller.stop();}
      }
      if(outcome!=='stopped'){sendAnswer.open();await until(()=>controller.snapshot().chat.rows[0]?.reply===answer);finish.open();}
      await controller.runtime.idle();await controller.flush();state=controller.snapshot().chat;
      assert.equal(state.active,false);assert.equal(calls,1);assert.equal(state.rows.length,1);
      assert.equal(state.rows[0].resultStatus,outcome==='stopped'?'stopped':'completed');
      assert.equal(state.rows[0].reply,outcome==='stopped'?'':answer);
      if(outcome==='withoutThinking'){assert.equal(thought(state.messages),undefined);assert.equal(recordedThinkingCount(state.messages),0);}
      else{
        assert.equal(thought(state.messages)?.content,first+second);
        assert.equal(thought(state.messages)?.isStreaming,false);
        assert.equal(recordedThinkingCount(state.messages),1);
        assert.ok(!((thought(state.messages)?.elapsedSeconds??0)>0)); // no clock supplied; no invented duration
      }
      assert.ok(state.messages.every(m=>m.kind!=='tool'&&m.kind!=='toolSummary'));
      const reopened=new ConversationRepository(storage,id),newDrafts=new DraftRepository(draftStorage);
      const cold=new FoundationController({chats:reopened,profiles,drafts:newDrafts,uuid:id,transport:()=>{assert.fail('no implicit resumed request');},load:async()=>{await reopened.load();await newDrafts.load();}});
      await cold.initialize();const restored=cold.snapshot().chat;
      assert.equal(restored.id,conversation);assert.equal(restored.rows[0].reply,state.rows[0].reply);
      assert.equal(restored.rows[0].reasoning,outcome==='withoutThinking'?'':first+second);
      assert.equal(recordedThinkingCount(restored.messages),outcome==='withoutThinking'?0:1);
      assert.equal(thought(restored.messages)?.id,thought(state.messages)?.id);
      assert.ok(!((thought(restored.messages)?.elapsedSeconds??0)>0));
      assert.ok(restored.messages.every(m=>m.kind!=='tool'&&m.kind!=='toolSummary'));
      assert.equal(calls,1);
    }finally{controller.stop();sendThought.open();sendAnswer.open();finish.open();await controller.runtime.idle();await controller.flush();}
  });
}
