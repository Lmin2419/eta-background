import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController, previewReplyChunks, previewTerminalChunk, LOCAL_USAGE_FIXTURE_REQUEST, LOCAL_ARTIFACT_FIXTURE_REQUEST } from '../../entry/src/main/ets/core/foundation/previewFixture';
import { localUsageSummary } from '../../entry/src/main/ets/core/eta/presentation/localUsage';
const frame=(...messages:unknown[])=>JSON.stringify({messages});
const trigger={role:'user',content:LOCAL_USAGE_FIXTURE_REQUEST};
const normal='data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n';
const known='data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\n'+
 'data: '+JSON.stringify({choices:[],usage:{prompt_tokens:12,completion_tokens:3,total_tokens:15}})+'\n\ndata: [DONE]\n\n';

test('old terminal SSE bytes unchanged; usage fixture exact last user text only',()=>{
 for(const body of ['invalid',frame(),frame({role:'assistant',content:LOCAL_USAGE_FIXTURE_REQUEST}),
   frame({role:'user',content:'x'+LOCAL_USAGE_FIXTURE_REQUEST}),frame(trigger,{role:'user',content:'hello'}),
   frame({role:'user',content:LOCAL_ARTIFACT_FIXTURE_REQUEST}),frame({role:'user',content:[{type:'text',text:LOCAL_USAGE_FIXTURE_REQUEST},{type:'text',text:'other'}]})])
   assert.equal(previewTerminalChunk(body),normal);
 assert.equal(previewTerminalChunk(frame(trigger)),known);
 assert.equal(previewTerminalChunk(frame({role:'user',content:[{type:'text',text:LOCAL_USAGE_FIXTURE_REQUEST}]})),known);
 assert.deepEqual(previewReplyChunks(frame(trigger)),previewReplyChunks(frame({role:'user',content:'hello'})));
});

test('actual preview controller streaming protocol persists two usage events, aggregates exact known figures; later ordinary turn remains unknown',async()=>{
 const controller=previewController();await controller.initialize();
 for(let i=0;i<2;i++){controller.draft(LOCAL_USAGE_FIXTURE_REQUEST);await controller.send();await controller.runtime.idle();}
 const snapshot=controller.ports.chats.snapshot(),turns=snapshot.conversations.find(c=>c.id===snapshot.selectedId)!.turns;
 assert.equal(turns.length,2);
 for(const turn of turns){assert.equal(turn.status,'completed');assert.equal(turn.modelLabel,'示例模型');assert.deepEqual(turn.usage,{input:12,output:3,total:15});}
 const report=localUsageSummary(snapshot,Date.now());
 assert.deepEqual(report.today,{input:24,output:6,total:30,knownTurns:2,unknownTurns:0});
 assert.deepEqual(report.days[6].totals,report.today);
 assert.deepEqual(report.models,[{label:'示例模型',totals:report.today}]);
 assert.deepEqual(controller.snapshot().chat.rows.map(row=>row.usage?.inputTokens),[12,12]);
 controller.draft('hello');await controller.send();await controller.runtime.idle();
 const latest=controller.ports.chats.snapshot();
 assert.equal(latest.conversations.find(c=>c.id===latest.selectedId)!.turns[2].usage,undefined);
 assert.deepEqual(localUsageSummary(latest,Date.now()).today,{input:24,output:6,total:30,knownTurns:2,unknownTurns:1});
 await controller.flush();
});
