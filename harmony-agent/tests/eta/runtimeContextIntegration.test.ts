// Harmony integration of RuntimeConfigRepository.kt / AgentContextSession.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Additional adapter tests, not counted as Eta originals.
import test from 'node:test';
import assert from 'node:assert/strict';
import { RuntimePreferencesRepository, defaultRuntimePreferences } from '../../entry/src/main/ets/core/eta/runtimePreferences';
import { FoundationChatRuntime } from '../../entry/src/main/ets/core/foundation/chatRuntime';
import { ConversationRepository, conversationContext, MAX_ACTIVE_CHAT_RUNS } from '../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../entry/src/main/ets/core/profiles';
import { HttpTransport } from '../../entry/src/main/ets/core/model';
import { DiagnosticLog, DiagnosticTransport } from '../../entry/src/main/ets/core/diagnostics';
import { event, latch } from './support/providerHttpFixture';
import { runTextContext } from '../../entry/src/main/ets/core/eta/context/textContextRunner';
import { RunControl } from '../../entry/src/main/ets/core/types';
class Storage { raw = ''; fail = false; rejectCheckpoint = false; async read() { return this.raw; } async write(raw: string) { if (this.fail || this.rejectCheckpoint && raw.includes('modelCheckpoint')) throw Error('fixture disk full'); this.raw = raw; } }
async function fixture(io: () => HttpTransport,concurrency?:number) {
  let next = 0; const chat = new Storage(), prefsStorage = new Storage(), prefs = new RuntimePreferencesRepository(prefsStorage); await prefs.load(); const profiles = new ProfileRepository(new Storage(), { async get() { return ''; }, async put() {}, async remove() {} }, () => 'p' + ++next); await profiles.load();
  const profile = await profiles.save({ id: '', name: 'Relay', baseUrl: 'https://fixture.example/v1', model: 'gpt-6-sol', models: ['gpt-6-sol'], protocol: 'responses', screenshots: false, allowInsecureHttp: false, metadata: [{ id: 'gpt-6-sol', name: 'Sol', source: 'custom', contextWindow: 10000 }] }, '', false);
  const chats = new ConversationRepository(chat, () => 'c' + ++next,Date.now,()=>{},concurrency); await chats.load(); const id = await chats.create(profile.id);
  const runtime = new FoundationChatRuntime(chats, profiles, io, () => 'run' + ++next, () => {}, undefined, () => 0, async () => {}, () => prefs.snapshot());
  return { chat, chats, id, runtime, profile, profiles, prefs, prefsStorage };
}
function sse(text: string, tokens?: number): string { return event('response.completed', { response: { status: 'completed', output: [{ type: 'message', id: 'm', content: [{ type: 'output_text', text }] }], ...(tokens === undefined ? {} : { usage: { input_tokens: tokens, output_tokens: 5, total_tokens: tokens + 5 } }) } }); }
function io(handler: (body: Record<string, unknown>) => string): HttpTransport { return { async post() { throw Error('SSE required'); }, async stream(_url, _headers, body, chunk, status) { status?.(200); chunk(handler(JSON.parse(body))); }, cancel() {} }; }
async function seed(f: Awaited<ReturnType<typeof fixture>>) { for (let i = 0; i < 4; i++) { const { turnId } = await f.chats.begin(f.id, '旧问题' + i, 'gpt-6-sol', f.profile.id, 'chat'); await f.chats.finish(f.id, turnId, 'completed', '原始事实'.repeat(500)); } }
test('runtime preferences commit before publishing; failures retain old values and reload restores both flags', async () => { const storage = new Storage(), prefs = new RuntimePreferencesRepository(storage); await prefs.load(); assert.deepEqual(prefs.snapshot(), defaultRuntimePreferences()); await Promise.all([prefs.update({ thinkingEnabled: false }), prefs.update({ autoCompactionEnabled: false })]); assert.deepEqual(prefs.snapshot(), { thinkingEnabled: false, autoCompactionEnabled: false }); storage.fail = true; await assert.rejects(prefs.update({ thinkingEnabled: true }), /disk/); assert.equal(prefs.snapshot().thinkingEnabled, false); storage.fail = false; const reopened = new RuntimePreferencesRepository(storage); await reopened.load(); assert.deepEqual(reopened.snapshot(), prefs.snapshot()); });
test('real runtime applies persisted default thinking to Responses without changing provider configuration', async () => { const bodies: Record<string, unknown>[] = []; const f = await fixture(() => io(body => { bodies.push(body); return sse('OK'); })); await f.prefs.update({ autoCompactionEnabled: false }); f.runtime.start(f.id, 'first', f.profile.id, 'gpt-6-sol'); await f.runtime.idle(); assert.deepEqual(bodies[0].reasoning, { summary: 'auto' }); await f.prefs.update({ thinkingEnabled: false }); f.runtime.start(f.id, 'second', f.profile.id, 'gpt-6-sol'); await f.runtime.idle(); assert.deepEqual(bodies[1].reasoning, { effort: 'none' }); assert.equal(f.profiles.document.profiles[0].reasoningEffort, undefined); assert.equal(f.chats.get(f.id)!.turns[1].status, 'completed'); });
test('automatic compaction uses an independent durable checkpoint and keeps original transcript and next-turn continuity', async () => { let calls = 0; const bodies: Record<string, unknown>[] = []; const f = await fixture(() => io(body => { calls++; bodies.push(body); return sse(String(body.instructions).includes('上下文摘要') ? '摘要保留了此前四项任务及最新答案。' : '当前答案', String(body.instructions).includes('上下文摘要') ? undefined : 9000); })); await seed(f); const original = f.chats.get(f.id)!.turns.map(t => ({ ...t })); f.runtime.start(f.id, '新问题', f.profile.id, 'gpt-6-sol'); await f.runtime.idle(); assert.equal(calls, 2); const c = f.chats.get(f.id)!; assert.deepEqual(c.turns.slice(0, 4), original); assert.equal(c.turns[4].reply, '当前答案'); assert.equal(c.turns[4].status, 'completed'); assert.ok(c.modelCheckpoint); assert.ok(JSON.stringify(conversationContext(c)).includes('摘要保留了此前四项任务')); const tail=conversationContext(c).messages; assert.deepEqual(tail.slice(-4).map(m=>m.content),['旧问题3','原始事实'.repeat(500),'新问题','当前答案']); assert.ok(!JSON.stringify(tail.slice(0,-4)).includes('原始事实'.repeat(50))); const reopened = new ConversationRepository(f.chat, () => 'restored'); await reopened.load(); assert.ok(reopened.get(f.id)!.modelCheckpoint); assert.equal(calls, 2); await f.prefs.update({ autoCompactionEnabled: false }); f.runtime.start(f.id, '下一问', f.profile.id, 'gpt-6-sol'); await f.runtime.idle(); assert.equal(calls, 3); assert.ok(JSON.stringify(bodies[2].input).includes('摘要保留了此前四项任务')); assert.ok(f.chat.raw.includes('原始事实'.repeat(100))); });
test('checkpoint persistence failure still delivers completed answer and leaves original history and next context intact', async () => { let calls = 0; const f = await fixture(() => io(body => { calls++; return String(body.instructions).includes('上下文摘要') ? sse('有界摘要') : sse('完整结果', 9000); })); await seed(f); f.chat.rejectCheckpoint = true; f.runtime.start(f.id, '新问题', f.profile.id, 'gpt-6-sol'); await f.runtime.idle(); const c = f.chats.get(f.id)!; assert.equal(calls, 2); assert.equal(c.modelCheckpoint, undefined); assert.equal(c.turns[4].status, 'completed'); assert.equal(c.turns[4].reply, '完整结果'); assert.ok(JSON.stringify(conversationContext(c)).includes('原始事实')); });
test('stopping a summary preserves received answer and original history without publishing or replaying a checkpoint', async () => { const entered = latch(); let reject: (e: Error) => void = () => {}, calls = 0; const f = await fixture(() => ({ async post() { return ''; }, async stream(_u, _h, body, chunk) { calls++; if (String(JSON.parse(body).instructions).includes('上下文摘要')) { entered.done(); await new Promise<void>((_r, j) => { reject = j; }); } else chunk(sse('已完成答案', 9000)); }, cancel() { reject(Error('CANCELLED')); } })); await seed(f); f.runtime.start(f.id, '新问题', f.profile.id, 'gpt-6-sol'); await entered.wait(); f.runtime.stop(f.id); await f.runtime.idle(); const c = f.chats.get(f.id)!; assert.equal(calls, 2); assert.equal(c.turns[4].status, 'stopped'); assert.equal(c.turns[4].reply, '已完成答案'); assert.equal(c.modelCheckpoint, undefined); assert.ok(f.chat.raw.includes('原始事实')); });
test('history revision invalidates a saved checkpoint before the revised turn is sent', async () => { const f = await fixture(() => io(body => String(body.instructions).includes('上下文摘要') ? sse('旧摘要') : sse('answer', 9000))); await seed(f); f.runtime.start(f.id, '新问题', f.profile.id, 'gpt-6-sol'); await f.runtime.idle(); const c = f.chats.get(f.id)!; assert.ok(c.modelCheckpoint); const oldFirst = c.turns[0]; await f.chats.truncateFrom(f.id, c.turns[2].id); const context = conversationContext(f.chats.get(f.id)!); assert.ok(!JSON.stringify(context).includes('旧摘要')); assert.ok(JSON.stringify(context).includes(oldFirst.reply)); });
test('diagnostic transport forwards terminal decision and status without logging request or response bodies', async () => { const storage = new Storage(), log = new DiagnosticLog(storage); await log.load(); let afterTerminal = false, receivedStatus = 0; const transport = new DiagnosticTransport({ async post() { return ''; }, async stream(_u, _h, _b, chunk, status) { status?.(200); if (chunk('secret-response') === false) return; afterTerminal = true; }, cancel() {} }, log); await transport.stream!('https://fixture.example/responses', { Authorization: 'Bearer private-key' }, 'private-question', () => false, status => { receivedStatus = status; }); assert.equal(afterTerminal, false); assert.equal(receivedStatus, 200); assert.ok(!JSON.stringify(log.events()).includes('secret-response')); assert.ok(!JSON.stringify(log.events()).includes('private-question')); });
test('compaction requires provider usage at the 85 percent boundary and both persisted flags affect only later runs', async () => { for (const [tokens, enabled, expected] of [[8499, true, 0], [8500, true, 1], [9999, false, 0]] as const) { let summaries = 0; await runTextContext({ config: { baseUrl: 'https://fixture.example', apiKey: '', model: 'fixture', systemPrompt: '', contextWindow: 10000, autoCompactionEnabled: enabled }, messages: [{ role: 'system', content: 'rule' }, { role: 'user', content: 'old' }, { role: 'assistant', content: 'facts'.repeat(500) }, { role: 'user', content: 'new' }], tools: [], sessionId: 's' }, new RunControl(), async (r, _c, emit) => { if (r.purpose === 'compaction') { summaries++; return { role: 'assistant', content: 'summary', finish_reason: 'stop' }; } emit({ type: 'Usage', usage: { contextTokens: tokens, inputTokens: tokens, outputTokens: null, cachedTokens: null, reasoningTokens: null } }); return { role: 'assistant', content: 'answer', finish_reason: 'stop' }; }, () => {}, { operationId: 'op', onSnapshot: async () => {} }); assert.equal(summaries, expected); } });

test('default effort reaches the actual chat request, survives a cold load and failed edits, and switches off cleanly',async()=>{
  const bodies:Record<string,unknown>[]=[];
  const f=await fixture(()=>io(body=>{bodies.push(body);return sse('OK');}));
  await f.prefs.update({defaultEffort:'high',thinkingEnabled:true});
  const restored=new RuntimePreferencesRepository(f.prefsStorage);
  await restored.load();
  assert.equal(restored.snapshot().defaultEffort,'high');
  f.prefsStorage.fail=true;
  await assert.rejects(f.prefs.update({defaultEffort:'low'}));
  assert.equal(f.prefs.snapshot().defaultEffort,'high');
  f.prefsStorage.fail=false;
  f.runtime.start(f.id,'first',f.profile.id,'gpt-6-sol');
  await f.runtime.idle();
  assert.equal((bodies[0].reasoning as Record<string,unknown>).effort,'high');
  await f.prefs.update({defaultEffort:'off',thinkingEnabled:false});
  const next=await f.chats.create(f.profile.id);
  f.runtime.start(next,'second',f.profile.id,'gpt-6-sol');
  await f.runtime.idle();
  assert.deepEqual(bodies[1].reasoning,{effort:'none'});
  assert.equal(f.profiles.document.profiles[0].reasoningEffort,undefined);
});

test('RuntimeRunRegistry accepts eight distinct chats, refuses duplicate/ninth and releases after cancellation settles',async()=>{
  const admitted=latch(),release=latch();
  let count=0;
  const f=await fixture(()=>{
    let cancel=()=>{};
    const stopped=new Promise<void>(resolve=>{cancel=resolve;});
    return {cancel,post:async()=>{throw Error('stream required');},stream:async(_url,_headers,_body,chunk)=>{
      if(++count===8)admitted.done();
      await Promise.race([stopped,release.wait()]);
      chunk(sse('ok'));
    }};
  },MAX_ACTIVE_CHAT_RUNS);
  const ids=[f.id];
  for(let i=1;i<9;i++)ids.push(await f.chats.create(f.profile.id));
  function start(index:number){return f.runtime.start(ids[index],'query '+index,f.profile.id,'gpt-6-sol');}
  try{
    for(let i=0;i<8;i++)start(i);
    await admitted.wait();
    assert.equal(count,8);
    assert.throws(()=>start(0),/本会话/);
    assert.throws(()=>start(8),/上限/);
    assert.equal(f.chats.get(ids[8])!.turns.length,0);
    f.runtime.stop(ids[2]);
    assert.throws(()=>start(8),/上限/);
    await f.runtime.idleConversation(ids[2]);
    assert.equal(f.chats.get(ids[2])!.turns[0].status,'stopped');
    start(8);
  }finally{release.done();await f.runtime.idle();}
  assert.equal(count,9);
  for(const [index,id] of ids.entries()){
    const turns=f.chats.get(id)!.turns;
    assert.equal(turns.length,1);
    assert.equal(turns[0].request,'query '+index);
    assert.equal(turns[0].status,index===2?'stopped':'completed');
  }
});
