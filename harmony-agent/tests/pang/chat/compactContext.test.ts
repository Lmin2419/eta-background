import test from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository,conversationContext } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { RuntimePreferencesRepository } from '../../../entry/src/main/ets/core/eta/runtimePreferences';
import { WEB_TOOLS } from '../../../entry/src/main/ets/core/webTools';
import { emptySessionPerformance,sessionPerformance } from '../../../entry/src/main/ets/core/pang/chat/chatStats';
import { pangContextRing } from '../../../entry/src/main/ets/core/pang/chat/contextRing';
import { savedSummary,summaryDetails } from '../../../entry/src/main/ets/core/pang/chat/contextCompaction';

const storage=()=>{let data='';return {read:async()=>data,write:async(raw:string)=>{data=raw;}};};
const reply=(content:string,tokens=0)=>JSON.stringify({choices:[{message:{role:'assistant',content},finish_reason:'stop'}],
  usage:{prompt_tokens:tokens,completion_tokens:12,total_tokens:tokens+12}});
async function fixture(hold=false,withTools=false){
  const history=storage(),preferences=storage(),requests:string[]=[];
  let serial=0,started=()=>{},release=(_value:string)=>{},cancelled=false;
  const uuid=()=>String(++serial);
  const running=new Promise<void>(resolve=>{started=resolve;}),wait=new Promise<string>(resolve=>{release=resolve;});
  const profiles=new ProfileRepository(storage(),{put:async()=>{},get:async()=>'',remove:async()=>{}},uuid);
  await profiles.load();
  const profile=await profiles.save({id:'',name:'Example',baseUrl:'https://model.example/v1',model:'sample',models:['sample','tiny'],
    metadata:[{id:'sample',name:'Test',source:'custom',contextWindow:10000}],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  async function open(){
    const chats=new ConversationRepository(history,uuid),drafts=new DraftRepository(storage());
    const runtimePreferences=new RuntimePreferencesRepository(preferences);
    const c=new FoundationController({chats,drafts,profiles,uuid,runtimePreferences,
      load:async()=>{await chats.load();await drafts.load();await runtimePreferences.load();},
      chatTools:()=>withTools?{definitions:WEB_TOOLS,device:{invalidate(){},async execute(){return {ok:true,message:'tool-result-'.repeat(100)};}}}:undefined,
      transport:()=>({cancel(){cancelled=true;},post:async(_url,_headers,body)=>{
        requests.push(body);
        if(body.includes('你负责为随身助手生成继续任务所需的上下文摘要')){started();return hold?wait:reply('Summary');}
        if(withTools&&requests.length===1)return JSON.stringify({choices:[{message:{role:'assistant',content:null,
          tool_calls:[{id:'a',type:'function',function:{name:'web_search',arguments:'{"query":"example"}'}}]},finish_reason:'tool_calls'}],
          usage:{prompt_tokens:9000,completion_tokens:50,total_tokens:9050}});
        return reply('Answer',withTools?100:6100);
      }})});
    await c.initialize();return c;
  }
  const c=await open(),id=c.snapshot().chat.id;
  for(let i=0;i<4;i++){
    const {turnId}=await c.ports.chats.begin(id,'original question '+i,'sample',profile.id,'chat');
    await c.ports.chats.finish(id,turnId,'completed','original reply '+i+' data'.repeat(100));
  }
  return {open,c,id,release,requests,running,profile,cancelled:()=>cancelled};
}
test('manual action creates no chat turn, survives restart and replaces only the model context',async()=>{
  const f=await fixture(),initial=f.c.ports.chats.get(f.id)!,before=(await f.open()).ports.chats.get(f.id)!;
  await f.c.updateRuntimePreferences({autoCompactionEnabled:false});
  assert.equal(f.c.snapshot().chat.canCompact,true);
  await f.c.compactContext(f.id);
  assert.equal(f.requests.length,1);assert.equal(JSON.parse(f.requests[0]).tools,undefined);
  assert.equal(f.c.snapshot().chat.compaction,'saved');
  assert.deepEqual(f.c.ports.chats.get(f.id)?.turns,initial.turns);
  assert.equal(f.c.compactionSummary(f.id),'Summary');
  const restored=await f.open(),after=restored.ports.chats.get(f.id)!;
  assert.deepEqual(after.turns,before.turns);
  const details=summaryDetails(after);
  assert.equal(details.covered,3);assert.equal(details.summaryTokens,12);
  assert.deepEqual(details.lines,['original question 0','original question 1','original question 2']);
  assert.equal(savedSummary(after),'Summary');assert.ok(!restored.snapshot().chat.canCompact);
  const history=conversationContext(after).messages;
  assert.deepEqual(history.slice(-2).map(m=>m.content),['original question 3',before.turns[3].reply]);
  assert.doesNotMatch(JSON.stringify(history.slice(0,-2)),/original reply/);
  restored.draft('next');await restored.send();await restored.runtime.idle();
  assert.match(f.requests[1],/Summary/);assert.doesNotMatch(f.requests[1],/original reply [012]/);
  assert.equal(JSON.parse(f.requests[1]).messages.filter((m:{content:string})=>m.content===before.turns[3].reply).length,1);
});
test('user cancellation and history edits prevent a late summary from overriding durable state',async()=>{
  const f=await fixture(true),run=f.c.compactContext(f.id);
  await f.running;assert.equal(f.c.snapshot().chat.compaction,'manual');
  f.c.cancelCompaction(f.id);assert.ok(f.cancelled());f.release(reply('Late'));await run;
  assert.equal(f.c.ports.chats.get(f.id)?.modelCheckpoint,undefined);
  const g=await fixture(true),changed=g.c.compactContext(g.id);await g.running;
  await g.c.ports.chats.truncateFrom(g.id,g.c.snapshot().chat.rows[2].id);
  g.release(reply('Late'));await changed;
  assert.equal(g.c.ports.chats.get(g.id)?.modelCheckpoint,undefined);
  assert.equal(g.c.snapshot().chat.rows.length,2);
});
test('background compaction uses the secondary model and preserves recent turns without blocking chat',async()=>{
  const f=await fixture(true);
  await f.c.updateRuntimePreferences({backgroundCompaction:true,compactionModel:f.profile.id+':tiny',startPercent:60,keepRecentTurns:2});
  f.c.draft('latest');await f.c.send();await f.c.runtime.idle();await f.running;
  assert.equal(f.c.snapshot().chat.compaction,'background');assert.equal(f.c.snapshot().busy,false);
  assert.equal(JSON.parse(f.requests[1]).model,'tiny');assert.doesNotMatch(f.requests[1],/latest|original question 3/);
  f.release(reply('Summary'));await new Promise(resolve=>setImmediate(resolve));
  const c=await f.open(),context=JSON.stringify(conversationContext(c.ports.chats.get(f.id)!));
  assert.match(context,/Summary/);assert.match(context,/original question 3/);assert.match(context,/latest/);
  assert.doesNotMatch(context,/original question 2/);
  const details=summaryDetails(c.ports.chats.get(f.id));
  assert.deepEqual(details.lines,['original question 0','original question 1','original question 2']);
  assert.equal(details.body,'Summary');
  assert.equal(details.summaryTokens,12);
  assert.equal(c.snapshot().runtimePreferences.keepRecentTurns,2);
});
test('tool boundaries compact full responses, then commit only the summary and terminal text',async()=>{
  const f=await fixture(false,true);
  f.c.draft('new goal');await f.c.send();await f.c.runtime.idle();
  assert.equal(f.requests.length,3);assert.match(f.requests[1],/tool-result-/);
  assert.match(f.requests[2],/Summary/);assert.match(f.requests[2],/new goal/);assert.doesNotMatch(f.requests[2],/tool-result-/);
  const c=await f.open(),chat=c.ports.chats.get(f.id)!;
  assert.equal(c.compactionSummary(f.id),'Summary');assert.equal(chat.turns[4].reply,'Answer');
  assert.doesNotMatch(JSON.stringify(chat.modelCheckpoint),/tool-result-/);
});

test('an open summary keeps the chosen text across background compaction until close or conversation change',async()=>{
  const raw=readFileSync('entry/src/main/ets/ui/pang/chat/ContextCompactionNotice.ets','utf8');
  assert.match(raw,/\.id\('context-compaction-notice'\)\s*\.bindSheet\(\$\$this\.visible,this\.detail/);
  assert.match(raw,/@Watch\('phaseChanged'\) phase:/);
  assert.match(raw,/onDisappear:\(\)=>this\.sheetClosed\(\)/);
  const methods=raw.slice(raw.indexOf('  private resetCopy('),raw.indexOf('  private formatted('))
    .replaceAll('private ','').replaceAll(':void','');
  const card=runInNewContext('new class {'+methods+'}',{clearTimeout,summaryDetails});
  const f=await fixture();
  await f.c.compactContext(f.id);
  Object.assign(card,{conversationId:f.id,controller:f.c,phase:'saved',visible:false});
  card.phaseChanged();
  assert.equal(card.details.body,'Summary');
  const chosen=card.details;
  card.visible=true;
  card.phase='background';
  card.phaseChanged();
  assert.equal(card.details,chosen);
  assert.equal(card.details.body,'Summary');
  card.phase='saved';
  card.phaseChanged();
  assert.equal(card.details,chosen);
  card.visible=false;
  card.sheetClosed();
  assert.notEqual(card.details,chosen);
  assert.deepEqual(card.details,summaryDetails(f.c.ports.chats.get(f.id)));
  card.visible=true;
  card.conversationId='other';
  card.conversationChanged();
  assert.equal(card.visible,false);
  assert.equal(card.details.body,'');
});

test('finishing compaction invalidates live usage but leaves an open previous response measurement readable',async()=>{
  const f=await fixture(true);
  await f.c.updateRuntimePreferences({backgroundCompaction:true,compactionModel:f.profile.id+':tiny',startPercent:60,keepRecentTurns:2});
  f.c.draft('latest');await f.c.send();await f.c.runtime.idle();await f.running;
  const running=f.c.snapshot();
  assert.equal(running.chat.compaction,'background');
  assert.equal(running.contextUsage.contextTokens,6100);
  const top=readFileSync('entry/src/main/ets/ui/eta/navigation/AgentTopBar.ets','utf8');
  assert.match(top,/if\(this.conversationTitle.length>0\)\{\s*AgentContextUsageButton\(/);
  const raw=readFileSync('entry/src/main/ets/ui/eta/components/AgentChatModelControls.ets','utf8');
  assert.match(raw,/@Watch\('usageClosed'\) conversationId/);
  assert.match(raw,/onDisappear:\(\)=>this\.usageClosed\(\)/);
  assert.equal(raw.match(/if\(this.hasRing\(\)\)/g)?.length,2);
  const methods=raw.slice(raw.indexOf('  private reading('),raw.indexOf('  onCompact:'))
    .replaceAll('private ','').replace(/:(AgentContextUsageUi|boolean|void)\{/g,'{');
  const ring=runInNewContext('new class {'+methods+'}',{pangContextRing,sessionPerformance,emptySessionPerformance});
  Object.assign(ring,{controller:f.c,conversationId:f.id,usage:running.contextUsage,backgroundCompacting:true});
  assert.equal(ring.hasRing(),true);
  ring.show();
  f.release(reply('Summary'));await new Promise(resolve=>setImmediate(resolve));
  const completed=f.c.snapshot();
  assert.equal(completed.chat.compaction,'saved');
  assert.equal(completed.contextUsage.contextTokens,null);
  ring.usage=completed.contextUsage;
  ring.backgroundCompacting=false;
  assert.equal(ring.hasRing(),true);
  assert.equal(ring.visible,true);
  assert.equal(ring.reading().contextTokens,6100);
  assert.equal(ring.reading().contextWindow,10000);
  ring.usageClosed();
  assert.equal(ring.hasRing(),false);
  assert.equal(ring.visible,false);
  assert.equal(ring.reading().contextTokens,null);
});

test('overlong background summary keeps the completed answer and shows counts only on the matching chat',async()=>{
  const f=await fixture(true);
  await f.c.updateRuntimePreferences({backgroundCompaction:true,compactionModel:f.profile.id+':tiny',startPercent:60,keepRecentTurns:2});
  f.c.draft('latest');await f.c.send();await f.c.runtime.idle();await f.running;
  f.release(reply('X'.repeat(32111)));
  await new Promise(resolve=>setImmediate(resolve));
  const view=f.c.snapshot().chat;
  assert.equal(view.compactionProblem,'failed');
  assert.equal(view.compactionReason,'CONTEXT_SUMMARY_TOO_LONG');
  assert.equal(view.summarySize,32111);
  assert.ok(view.summaryLimit&&view.summaryLimit<=32000);
  assert.equal(view.rows.at(-1)?.reply,'Answer');
  assert.equal(view.rows.at(-1)?.resultStatus,'completed');
  assert.equal(f.c.ports.chats.get(f.id)?.modelCheckpoint,undefined);
  await f.c.newConversation();
  const other=f.c.snapshot().chat;
  assert.equal(other.compactionProblem,undefined);
  assert.equal(other.summarySize,undefined);
  f.c.dismissCompactionProblem(other.id);
  await f.c.selectConversation(f.id);
  assert.equal(f.c.snapshot().chat.summarySize,32111);
  f.c.dismissCompactionProblem(f.id);
  assert.equal(f.c.snapshot().chat.compactionProblem,undefined);
});
