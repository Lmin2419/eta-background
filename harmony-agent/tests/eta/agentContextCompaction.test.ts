// Ported from app/src/test/kotlin/io/github/mangi/eta/agent/model/AgentContextCompactionTest.kt @ 3b1794d (16 tests).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Full original long-text fixture sizes retained.
import test from 'node:test';
import assert from 'node:assert/strict';
import { compactContext, canSplit, ContextProvider } from '../../entry/src/main/ets/core/eta/context/agentContextCompactor';
import { AgentContextSession, ContextCompactionEvent, encodeContextSnapshot, decodeContextSnapshot } from '../../entry/src/main/ets/core/eta/context/agentContextSession';
import { runTextContext, ContextExecutionFailure } from '../../entry/src/main/ets/core/eta/context/textContextRunner';
import { transcript, toWire, completeInterrupted } from '../../entry/src/main/ets/core/eta/context/conversationWireCodec';
import { attachScreenContext, projectScreenContext, ANTHROPIC_BLOCKS } from '../../entry/src/main/ets/core/eta/context/ephemeralContext';
import { attachOutputItems } from '../../entry/src/main/ets/core/eta/protocol/responsesRequestBuilder';
import { AgentModelFailure } from '../../entry/src/main/ets/core/eta/protocol/agentModelFailure';
import { ProviderModelConfig, JsonObject } from '../../entry/src/main/ets/core/eta/protocol/providerTypes';
import { AgentContextSnapshot, conversationMessage } from '../../entry/src/main/ets/core/eta/model/conversation';
import { encodeTranscript } from '../../entry/src/main/ets/core/eta/storage/conversationCodec';
import { RunControl } from '../../entry/src/main/ets/core/types';
const config: ProviderModelConfig = { baseUrl: 'https://example.invalid', apiKey: 'fixture', model: 'fixture', systemPrompt: '固定约束', contextWindow: 128000 };
const history = () => Array.from({ length: 6 }, (_, i) => [{ ...conversationMessage('user', `问题 ${i + 1}`) }, conversationMessage('assistant', '事实 '.repeat(1000))]).flat();
const jsonHistory = (): JsonObject[] => [{ role: 'system', content: '固定规则' }, ...history().map(toWire)];
const response = (content: string, finish_reason = 'stop'): JsonObject => ({ role: 'assistant', content, finish_reason });
const noPersist = async (): Promise<void> => {};
function run(messages: JsonObject[], provider: ContextProvider, opts: { config?: ProviderModelConfig; events?: ContextCompactionEvent[]; snapshots?: AgentContextSnapshot[]; compactOnly?: boolean } = {}) { return runTextContext({ config: opts.config || config, messages, tools: [], sessionId: 'operation' }, new RunControl(), provider, () => {}, { operationId: 'operation', compactOnly: opts.compactOnly, onSnapshot: async s => { opts.snapshots?.push(s); }, onCompaction: e => opts.events?.push(e) }); }
test('automaticScreenContentIsNotCopiedIntoCompactionInput', async () => { const messages = jsonHistory(), user = { role: 'user', content: '保留最新问题' }; attachScreenContext(user, 'PRIVATE_AUTOMATIC_SCREEN_CONTENT'); messages.push(user); const compacted = await compactContext(config, async r => { assert.ok(!JSON.stringify(r.messages).includes('PRIVATE_AUTOMATIC_SCREEN_CONTENT')); return response('已完成此前的任务。'); }, new RunControl(), messages, 1, new Set()); assert.ok(!encodeTranscript(transcript(compacted, 1)).includes('PRIVATE_AUTOMATIC_SCREEN_CONTENT')); assert.ok(JSON.stringify(projectScreenContext(compacted)).includes('PRIVATE_AUTOMATIC_SCREEN_CONTENT')); });
test('largeHistoryWithoutUsageDoesNotTriggerCompaction', async () => { const original = '历史事实'.repeat(40000); let requests = 0; const result = await run([{ role: 'system', content: '固定约束' }, { role: 'assistant', content: original }, { role: 'user', content: '继续' }], async r => { requests++; assert.equal(r.purpose || 'chat', 'chat'); assert.ok(JSON.stringify(r.messages).includes(original)); return response('完成'); }); assert.equal(requests, 1); assert.equal(result.contextSnapshot, null); });
test('interruptedToolBatchKeepsCompletedResultAndMarksOnlyUnknownResults', () => { const call = { ...conversationMessage('assistant'), toolCallsJson: '[{"id":"a","type":"function","function":{"name":"fixture","arguments":"{}"}},{"id":"b","type":"function","function":{"name":"fixture","arguments":"{}"}}]' }, completed = { ...conversationMessage('tool', '真实完成结果'), toolCallId: 'a' }, restored = completeInterrupted([call, completed]); assert.deepEqual(restored[1], completed); assert.equal(restored[restored.length - 1].toolCallId, 'b'); assert.match(restored[restored.length - 1].content, /TOOL_INTERRUPTED/); assert.deepEqual(completeInterrupted(restored), restored); });
test('automaticCompactionPreservesIncrementalTranscriptAndLatestRequest', async () => { const history = Array.from({ length: 8 }, (_, i) => [{ role: 'user', content: `第 ${i + 1} 个任务` }, { role: 'assistant', content: `事实 ${i + 1} `.repeat(2200) }]).flat(), events: ContextCompactionEvent[] = [], snapshots: AgentContextSnapshot[] = []; let summaries = 0;
  const result = await run([{ role: 'system', content: '固定约束' }, ...history, { role: 'user', content: '最新请求必须保留' }], async (request, _c, emit) => { if (request.purpose === 'compaction') { summaries++; assert.equal(request.tools.length, 0); return response('已完成前面的任务，继续处理最新请求。'); } assert.ok(JSON.stringify(request.messages).includes('最新请求必须保留')); assert.ok(JSON.stringify(request.messages).includes('固定约束')); emit({ type: 'Usage', usage: { contextTokens: null, inputTokens: 45000, outputTokens: null, cachedTokens: null, reasoningTokens: null } }); return response('完成最新请求'); }, { config: { ...config, contextWindow: 50000 }, events, snapshots });
  assert.ok(summaries > 0); assert.deepEqual(result.transcript.map(m => m.content), ['完成最新请求']); const snapshot = result.contextSnapshot!; assert.ok(snapshot.messages.some(m => m.contextSummary)); assert.equal(snapshot.messages[snapshot.messages.length - 2].content, '最新请求必须保留'); assert.equal(snapshot.messages[snapshot.messages.length - 1].content,'完成最新请求'); assert.equal(snapshot.consumedUserTurns, 9); assert.ok(events.some(e => e.phase === 'completed')); assert.ok(snapshots.every(s => { assert.deepEqual(decodeContextSnapshot(encodeContextSnapshot(s)), s); return true; }));
});
test('manualCompactionDoesNotCreateUserOrAssistantTranscript', async () => { const result = await run(jsonHistory(), async r => { assert.equal(r.purpose, 'compaction'); return response('历史工作已完成，保留后续问题。'); }, { compactOnly: true }); assert.deepEqual(result.transcript, []); assert.equal(result.assistant, null); assert.ok(result.contextSnapshot); assert.ok(!result.contextSnapshot.messages.some(m => m.role === 'user' && !m.content.trim())); });
test('truncatedSummaryNeverReplacesOriginalContext', async () => { const original = jsonHistory(), before = JSON.stringify(original), session = new AgentContextSession(config, original, 1, 'operation', async () => response('半截摘要', 'length'), new RunControl(), () => new Set(), () => {}, async () => { assert.fail('不应提交快照'); }); await assert.rejects(session.compact(true), AgentModelFailure); assert.equal(JSON.stringify(original), before); assert.equal(session.snapshot(), null); });
test('cancellationAndPersistenceFailureKeepOriginalContext', async () => { for (const cancel of [true, false]) { const original = jsonHistory(), before = JSON.stringify(original), control = new RunControl(), session = new AgentContextSession(config, original, 1, 'operation', async () => { if (cancel) control.stop(); return response('有界摘要'); }, control, () => new Set(), () => {}, async () => { throw Error('fixture storage failure'); }); await assert.rejects(session.compact(true)); assert.equal(JSON.stringify(original), before); assert.equal(session.snapshot(), null); } });
test('summaryInputRedactsSensitiveToolsAndOpaqueReasoningAndImages', async () => { const messages: JsonObject[] = [{ role: 'system', content: '规则' }, { role: 'user', content: '旧任务' }], assistant: JsonObject = { role: 'assistant', content: '读取结果', reasoning_content: 'PRIVATE_THINKING', tool_calls: [{ id: 'sensitive', type: 'function', function: { name: 'read_secret', arguments: 'SECRET_ARGUMENT' } }] }; attachOutputItems(assistant, [{ encrypted: 'OPAQUE_SECRET' }]); messages.push(assistant, { role: 'tool', tool_call_id: 'sensitive', content: 'SECRET_RESULT' }, ...history().map(toWire)); const pending = { role: 'user', content: [{ type: 'text', text: '瞬时观察' }, { type: 'image_url', image_url: { url: 'data:image/png;base64,PRIVATE_IMAGE' } }], _eta_observation: true }; messages.push(pending); const compacted = await compactContext(config, async r => { for (const secret of ['SECRET_ARGUMENT', 'SECRET_RESULT', 'PRIVATE_THINKING', 'OPAQUE_SECRET', 'PRIVATE_IMAGE']) assert.ok(!JSON.stringify(r.messages).includes(secret), secret); return response('已读取过信息，原始敏感结果未保留。'); }, new RunControl(), messages, 1, new Set(['sensitive'])); assert.equal(compacted[compacted.length - 1], pending); assert.ok(!JSON.stringify(compacted).includes('OPAQUE_SECRET')); });
test('toolBatchCannotBeSplitUntilEveryResultIsPresent', () => { const messages = [{ role: 'assistant', tool_calls: ['a', 'b'].map(id => ({ id, type: 'function', function: { name: 'fixture', arguments: '{}' } })) }, { role: 'tool', tool_call_id: 'a' }, { role: 'tool', tool_call_id: 'b' }, { role: 'user', content: '继续' }]; assert.equal(canSplit(messages, 1), false); assert.equal(canSplit(messages, 2), false); assert.equal(canSplit(messages, 3), true); });
test('signedAnthropicToolRoundCannotCompactBeforeReturningToolResults', async () => { const messages = jsonHistory(); messages.push({ role: 'user', content: '继续查询' }, { role: 'assistant', content: '', tool_calls: [{ id: 'toolu_current', type: 'function', function: { name: 'device_info', arguments: '{}' } }], [ANTHROPIC_BLOCKS]: [{ type: 'thinking', thinking: '', signature: 'CURRENT_SIGNATURE' }, { type: 'tool_use', id: 'toolu_current', name: 'device_info', input: {} }] }, { role: 'tool', tool_call_id: 'toolu_current', content: '工具结果' }); const before = JSON.stringify(messages), session = new AgentContextSession(config, messages, 1, 'operation', async () => { assert.fail('签名未用前不能改写历史'); }, new RunControl(), () => new Set(), () => {}, async () => { assert.fail('不应提交快照'); }); await assert.rejects(session.compact(true), e => e instanceof AgentModelFailure && e.code === 'ANTHROPIC_THINKING_CONTEXT_LOCKED'); assert.equal(JSON.stringify(messages), before); assert.equal(session.snapshot(), null); });
test('compactionDropsCompletedAnthropicSignaturesAfterChangingPrefix', async () => { const messages = jsonHistory(); messages.push({ role: 'user', content: '已完成的工具任务' }, { role: 'assistant', content: '读取中', tool_calls: [{ id: 'toolu_old', type: 'function', function: { name: 'device_info', arguments: '{}' } }], [ANTHROPIC_BLOCKS]: [{ type: 'thinking', thinking: '', signature: 'STALE_SIGNATURE' }, { type: 'tool_use', id: 'toolu_old', name: 'device_info', input: {} }] }, { role: 'tool', tool_call_id: 'toolu_old', content: '完成' }, { role: 'assistant', content: '查询完成' }, { role: 'user', content: '新的问题' }); const compacted = await compactContext(config, async () => response('此前任务已完成。'), new RunControl(), messages, 1, new Set()); const raw = JSON.stringify(compacted); assert.ok(!raw.includes('STALE_SIGNATURE')); assert.ok(raw.includes('新的问题')); assert.ok(!raw.includes('toolu_old')); });
test('overflowClassificationDoesNotTreatEveryBadRequestAsCapacityFailure', () => { assert.equal(AgentModelFailure.http(400, '{"error":{"code":"context_length_exceeded","message":"private fixture"}}').code, 'CONTEXT_OVERFLOW'); assert.equal(AgentModelFailure.http(400, '{"error":{"type":"invalid_request_error","message":"prompt is too long: fixture"}}').code, 'CONTEXT_OVERFLOW'); assert.equal(AgentModelFailure.http(400, '{"error":{"message":"invalid tool parameter"}}').code, 'HTTP_400'); });
test('explicitOverflowFailsWithoutCompactionOrReplay', async () => { let normal = 0, summaries = 0; await assert.rejects(run([...jsonHistory(), { role: 'user', content: '继续' }], async (r, _c, emit) => { if (r.purpose === 'compaction') { summaries++; return response('之前的任务已完成。'); } if (normal++ === 0) { emit({ type: 'BlockDelta', kind: 'THINKING', index: 0, delta: '失败思考' }); throw new AgentModelFailure('CONTEXT_OVERFLOW', false, 'fixture'); } return response('完成'); }), e => { assert.ok(e instanceof ContextExecutionFailure); assert.equal((e.cause as AgentModelFailure).code, 'CONTEXT_OVERFLOW'); assert.deepEqual(e.transcript, []); return true; }); assert.equal(normal, 1); assert.equal(summaries, 0); });
test('hostedToolOverflowDoesNotReplayOrStartCompaction', async () => { let requests = 0; await assert.rejects(run([...jsonHistory(), { role: 'user', content: '查询' }], async (_r, _c, emit) => { requests++; emit({ type: 'HostedToolStarted', id: 'hosted', name: 'web_search' }); throw new AgentModelFailure('CONTEXT_OVERFLOW', false, 'fixture'); }), e => e instanceof ContextExecutionFailure && (e.cause as AgentModelFailure).retryable === false); assert.equal(requests, 1); });
test('summaryRequestIncludesAllCompletedHistoryInOneRequest', async () => { let requests = 0; const seen: string[] = []; const result = await compactContext(config, async r => { requests++; seen.push(String(r.messages[1].content)); return response('之前的工作已完成。'); }, new RunControl(), jsonHistory(), 1, new Set()); assert.equal(requests, 1); for (let turn = 1; turn <= 4; turn++) assert.ok(seen.some(t => t.includes('问题 ' + turn))); assert.ok(JSON.stringify(result).includes('问题 6')); });
test('completedAnswerRemainsSuccessfulWhenFinalCompactionFails', async () => { const events: ContextCompactionEvent[] = [], finalText = '完整结果'.repeat(17000); const result = await run([...jsonHistory(), { role: 'user', content: '继续' }], async (r, _c, emit) => { if (r.purpose === 'compaction') return response('不完整', 'length'); emit({ type: 'Usage', usage: { contextTokens: null, inputTokens: 70000, outputTokens: null, cachedTokens: null, reasoningTokens: null } }); return response(finalText); }, { config: { ...config, contextWindow: 80000 }, events }); assert.equal(result.assistant?.content, finalText); assert.ok(events.some(e => e.phase === 'failed')); assert.ok(result.contextSnapshot); assert.equal(result.contextSnapshot.messages[result.contextSnapshot.messages.length - 1].content, finalText); assert.equal(result.transcript[result.transcript.length - 1].content, finalText); });

test('263f2bc56 first rejected chat request compacts once, never after a provider event or an earlier round',async()=>{
  const overflow=AgentModelFailure.http(413,'{"error":{"code":"REQUEST_TOO_LARGE"}}');
  assert.equal(overflow.rejectedBeforeGeneration,true);
  const history=[...jsonHistory(),{role:'user',content:'keep latest'}];
  for(const mode of ['initial','disabled','unknown','later','tool','started','twice','sse','title'] as const){
    const calls:string[]=[];
    const request={config:{...config,autoCompactionEnabled:mode!=='disabled',contextWindow:mode==='unknown'?undefined:128000},
      sessionId:'test',messages:history.slice(),purpose:mode==='title'?'title_generation' as const:'chat' as const,tools:[]};
    const task=runTextContext(request,new RunControl(),async(req,_run,emit)=>{
      calls.push(req.purpose||'chat');
      if(req.purpose==='compaction')return response('saved');
      if(calls.length===3&&mode==='initial'){
        assert.equal(req.messages.at(-1)?.content,'keep latest');
        assert.ok(req.messages.some(m=>m._eta_context_summary));
        return response('answer');
      }
      emit({type:'RequestStarted'});emit({type:'ResponseHeaders',httpCode:413});
      if(mode==='tool')emit({type:'HostedToolStarted',id:'h',name:'test'});
      if(mode==='started')emit({type:'BlockDelta',kind:'TEXT',index:0,delta:'seen'});
      if(mode==='sse')throw AgentModelFailure.stream({code:'prompt_too_long'});
      throw overflow;
    },()=>{},{operationId:'o',afterFirstRequest:mode==='later',onSnapshot:noPersist});
    if(mode==='initial')assert.equal((await task).assistant?.content,'answer');
    else await assert.rejects(task,ContextExecutionFailure);
    assert.deepEqual(calls,mode==='initial'||mode==='twice'?['chat','compaction','chat']:[request.purpose],mode);
  }
});

test('263f2bc56 automatic and manual folds retain complete pairs and never split a tool call',async()=>{
  const msgs=jsonHistory();
  for(const mode of ['auto','latest','none'] as const){
    const candidate=await compactContext(config,async()=>response('Summary'),new RunControl(),msgs,1,new Set(),'',false,0,undefined,mode);
    const tail=mode==='auto'?4:mode==='latest'?2:0;
    assert.equal(candidate.length,2+tail);
    assert.deepEqual(candidate.slice(2).map(m=>[m.role,m.content]),msgs.slice(msgs.length-tail).map(m=>[m.role,m.content]));
    assert.match(String(candidate[1].content),/^\[PANG 上下文摘要 · 归档 fold-1/);
    assert.equal(candidate[1]._eta_compacted_users,6-tail/2);
  }
});

import { summarizeContext, OversizedSummary } from '../../entry/src/main/ets/core/eta/context/agentContextCompactor';
test('summary budget, refusal, truncation, filtering and retry of semantic failures',async()=>{
  const original=[conversationMessage('assistant','content'.repeat(5000))];
  for(const [content,reason,code] of [['x'.repeat(32001),'stop','TOO_LONG'],['','stop','EMPTY'],['a','length','TRUNCATED'],['b','content_filter','CONTENT_FILTER']]){
    let calls=0;
    await assert.rejects(summarizeContext(config,async()=>{calls++;return response(content,reason);},new RunControl(),original,'s'),
      e=>e instanceof AgentModelFailure&&e.code==='CONTEXT_SUMMARY_'+code&&
        (code!=='TOO_LONG'||e instanceof OversizedSummary&&e.limit===32000&&e.actual===32001));
    assert.equal(calls,1);
  }
  let count=0;
  const value=await summarizeContext(config,async()=>response(++count===1?'好的！':'a'.repeat(32000)),new RunControl(),original,'s');
  assert.equal(count,2);assert.equal(value.length,32000);
});

test('summary retries twice at most, never after a tool, refusal, excessive delay or stop',async()=>{
  const source=[conversationMessage('assistant','the original transcript')];
  for(const reason of ['recover','exhaust','tool','permanent','delay','stop']){
    let attempts=0;
    const control=new RunControl();
    const request=summarizeContext(config,async(req,_control,emit)=>{
      attempts++;
      assert.equal(req.purpose,'compaction');
      assert.deepEqual(req.tools,[]);
      if(reason==='recover'&&attempts===3)return response('a summary');
      if(reason==='tool'){
        try{emit({type:'BlockStart',index:1,kind:'TOOL_CALL',blockId:'tool',name:'x'});}catch{/* provider wraps a callback error */}
      }
      throw new AgentModelFailure('HTTP_429',reason!=='permanent','fixture',reason==='delay'?60001:reason==='stop'?60000:0);
    },control,source,'test');
    if(reason==='stop')setTimeout(()=>control.stop(),1);
    if(reason==='recover')assert.equal(await request,'a summary');
    else if(reason==='stop')await assert.rejects(request,/CANCELLED/);
    else await assert.rejects(request,error=>error instanceof AgentModelFailure&&error.code==='HTTP_429');
    assert.equal(attempts,reason==='recover'||reason==='exhaust'?3:1);
    assert.equal(source[0].content,'the original transcript');
  }
});

test('post-answer summary failure exposes the size and limit without exposing model output',async()=>{
  const events:ContextCompactionEvent[]=[];
  const result=await run([...jsonHistory(),{role:'user',content:'继续'}],async(r,_c,emit)=>{
    if(r.purpose==='compaction')return response('x'.repeat(34000));
    emit({type:'Usage',usage:{contextTokens:null,inputTokens:70000,outputTokens:null,cachedTokens:null,reasoningTokens:null}});
    return response('answer'.repeat(17000));
  },{config:{...config,contextWindow:80000},events});
  const event=events.find(e=>e.phase==='failed');
  assert.ok(event);
  assert.equal(event?.reasonCode,'CONTEXT_SUMMARY_TOO_LONG');
  assert.equal(event.size,34000);
  assert.ok(event.limit&&event.limit<=32000);
  assert.doesNotMatch(JSON.stringify(event),/xxxx/);
  assert.equal(result.assistant?.content,'answer'.repeat(17000));
});
