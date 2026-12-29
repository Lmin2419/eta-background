// Ported from ui/components/ChatStatsPopover.kt and ui/model/CacheUsageDiagnostics.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { averageFirstToken,hitPercent,outputRate,sessionPerformance,shortDuration,turnPerformance } from '../../../entry/src/main/ets/core/pang/chat/chatStats';
import { usageOf,sumUsage,TokenUsage } from '../../../entry/src/main/ets/core/usage';
import { ChatTurn,Conversation,ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { contextSnapshot,conversationMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { encodeContextSnapshot } from '../../../entry/src/main/ets/core/eta/context/agentContextSession';
import { Subagents,childDefaults } from '../../../entry/src/main/ets/core/pang/tools/subagents';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { OpenAIClient } from '../../../entry/src/main/ets/core/model';

function turn(usage:TokenUsage):ChatTurn{
  return {id:'1',status:'completed',startedAt:1,endedAt:2500,usage,steps:[]} as unknown as ChatTurn;
}
test('The first response delta starts decode and ends first-token wait, then measured times survive aggregation',async()=>{
  let now=1;
  const client=new OpenAIClient({model:'demo',baseUrl:'https://example.org/v1',apiKey:'',screenshots:false,streaming:true,elapsedClock:()=>now},
    {cancel(){},post:async()=>'',async stream(_url,_headers,_body,onChunk){
      now=501;
      onChunk('data: '+JSON.stringify({choices:[{delta:{content:'first'},finish_reason:null}]})+'\n\n');
      now=2001;
      onChunk('data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}],usage:{
        prompt_tokens:24,completion_tokens:6,total_tokens:30,prompt_tokens_details:{cached_tokens:20},
        completion_tokens_details:{reasoning_tokens:4}}})+'\n\ndata: [DONE]\n\n');
    }},[]);
  const answer=await client.complete([{role:'user',content:'sample'}],new RunControl());
  const u=answer.usage!;
  assert.equal(u.llmMs,2000);assert.equal(u.ttftMs,500);assert.equal(u.decodeMs,1500);
  assert.equal(u.reasoningTokens,4);assert.equal(u.cachedTokens,20);
  const stored=sumUsage(u,{input:12,output:99,total:111,ttftMs:700,ttftSteps:1,llmMs:1300});
  const row=turn(usageOf(JSON.parse(JSON.stringify(stored)))!);
  row.steps=[{id:'test',tool:'test',status:'success',startedAt:100,endedAt:350}] as unknown as ChatTurn['steps'];
  const performance=turnPerformance(row)!;
  assert.equal(performance.steps,2);assert.equal(averageFirstToken(performance),600);
  assert.equal(outputRate(performance),'4 tok/s');assert.equal(performance.toolMs,250);
  assert.equal(performance.llmMs,3300);
  assert.equal(turnPerformance({...row,status:'interrupted'}),undefined);
  assert.equal(turnPerformance({...row,deletedAssistant:true}),undefined);
});
test('Session totals include compaction charges, cache write/read, prefix loss, reasoning and child counts once',()=>{
  const snap=contextSnapshot('sample',[conversationMessage('assistant','summary')]);
  snap.compactionStats={tokensBefore:20000,summaryTokens:200,costs:{count:2,total:2400,prompt:1100,cached:100,archiveId:'fold-2'}};
  const first=turn({input:18000,output:2000,total:20000,cachedTokens:10000,reasoningTokens:500});
  const after=turn({input:1000,output:200,total:8200,promptTokens:8000,cachedTokens:6000,cacheWriteTokens:1000});
  const miss=turn({input:9000,output:900,total:9900,cachedTokens:0});
  const chat={turns:[first,after,miss],modelCheckpoint:{sourceTurnIds:['1'],snapshot:encodeContextSnapshot(snap)}} as unknown as Conversation;
  const stats=sessionPerformance(chat,{count:1,input:400,cached:110,output:100});
  assert.equal(stats.prompt,35000);assert.equal(stats.output,3100);assert.equal(stats.total,41000);
  assert.equal(stats.cached,16000);assert.equal(stats.written,1000);assert.equal(stats.reasoning,500);
  assert.equal(stats.misses,8000);assert.equal(stats.turnsAfter,2);assert.equal(stats.payback,2);
  assert.equal(hitPercent(9999,10000),'99.9');assert.equal(hitPercent(0,0),'');assert.equal(hitPercent(0,100),'0');
  assert.equal(shortDuration(1999),'2.0s');assert.equal(shortDuration(61222),'1m 1s');
});
test('Child usage survives resume and reopen without recording private protocol annotations',async()=>{
  const memory=()=>{let value='';return {read:async()=>value,write:async(data:string)=>{value=data;}};};
  const db=memory(),profiles=new ProfileRepository(memory(),{put:async()=>{},remove:async()=>{},get:async()=>''},()=> 'one');
  await profiles.load();
  const p=await profiles.save({id:'',name:'Sample',baseUrl:'https://example.org/v1',model:'sample',models:['sample'],
    streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  const children=new Subagents(db);await children.save({...childDefaults(),enabled:true,maxSteps:8});
  const session=children.connect('chat',p,profiles,()=>({cancel(){},post:async()=>JSON.stringify({
    choices:[{message:{role:'assistant',content:'answer'},finish_reason:'stop'}],
    usage:{prompt_tokens:20,completion_tokens:8,total_tokens:28,prompt_tokens_details:{cached_tokens:16},debug:'never-save-this'}
  })}),()=>[])!;
  for(const task of [{name:'demo'},{resume:'demo'}]){
    const result=await session.device.execute('subagent',{description:'Example',prompt:'Prompt',...task},new RunControl());
    assert.equal(result.ok,true);
  }
  const reopened=new Subagents(db);await reopened.load();
  assert.doesNotMatch(await db.read(),/never-save-this/);
  assert.deepEqual(reopened.usageForChat('chat'),{count:1,input:40,cached:32,output:16});
  assert.equal(reopened.usageForChat('other').count,0);
  await reopened.forget('chat');assert.equal(reopened.usageForChat('chat').count,0);
});

test('reopening a stored conversation preserves timing without changing the token tuple',async()=>{
  let raw='',seq=0;
  const storage={async read(){return raw;},async write(v:string){raw=v;}};
  const open=async()=>{const repo=new ConversationRepository(storage,()=>String(++seq));await repo.load();return repo;};
  const repo=await open(),id=await repo.create('local'),{turnId}=await repo.begin(id,'sample','model','local','chat');
  await repo.annotate(id,turnId,{usage:{input:40,output:7,total:47,stepCount:1,ttftMs:300,llmMs:800,decodeMs:500,decodeTokens:7,cachedTokens:10}});
  await repo.finish(id,turnId,'completed','reply');
  const reopened=(await open()).get(id)!;
  assert.deepEqual(reopened.turns[0].usage,{input:40,output:7,total:47});
  assert.equal(reopened.turns[0].metrics?.cachedTokens,10);
  assert.equal(outputRate(turnPerformance(reopened.turns[0])!),'14 tok/s');
  assert.equal(sessionPerformance(reopened).ttftMs,300);
});
