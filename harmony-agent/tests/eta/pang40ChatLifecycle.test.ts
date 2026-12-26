import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../entry/src/main/ets/core/drafts';
import { ProfileRepository, SecretStorage } from '../../entry/src/main/ets/core/profiles';
import { HttpTransport } from '../../entry/src/main/ets/core/model';
import { event, latch } from './support/providerHttpFixture';

class Storage {
  raw = '';
  async read() { return this.raw; }
  async write(value: string) { this.raw = value; }
}
async function fixture(transport: () => HttpTransport, protocol: 'chat_completions'|'responses' = 'chat_completions', secretStore?: SecretStorage) {
  let seq = 0;
  const chat = new Storage();
  const profiles = new ProfileRepository(new Storage(), secretStore || {
    async get() { return ''; }, async put() {}, async remove() {}
  }, () => 'p' + ++seq);
  await profiles.load();
  const profile = await profiles.save({ id: '', name: 'Synthetic text provider', baseUrl: 'https://fixture.invalid/v1',
    model: 'fixture-model', models: ['fixture-model'], streaming: true, protocol, screenshots: false,
    allowInsecureHttp: false, metadata: [{ id: 'fixture-model', name: 'Fixture', source: 'custom', contextWindow: 10000 }] }, secretStore ? 'synthetic-test-key' : '', Boolean(secretStore));
  const chats = new ConversationRepository(chat, () => 'c' + ++seq);
  const drafts = new DraftRepository(new Storage());
  const c = new FoundationController({ chats, profiles, drafts, transport, uuid: () => 'r' + ++seq,
    load: async () => { await chats.load(); await drafts.load(); }, continueCurrentTextInBackground: true });
  await c.initialize();
  return { c, chats, profile, profiles, chat, id: c.snapshot().chat.id };
}
function chatChunk(text: string, stop: boolean = false): string {
  return 'data: ' + JSON.stringify({ choices: [{ delta: text ? { content: text } : {}, finish_reason: stop ? 'stop' : null }] }) + '\n\n';
}
function responsesFinal(text: string): string {
  return event('response.completed', { response: { status: 'completed', output: [{ type: 'message', id: 'm',
    content: [{ type: 'output_text', text }] }], usage: { input_tokens: 9000, output_tokens: 5, total_tokens: 9005 } } });
}

test('opted-in app text continues its already issued stream, persists partial before background, and never sends queued text hidden', async () => {
  const entered = latch(), release = latch();
  let requests = 0, cancellations = 0;
  const f = await fixture(() => ({ async post() { throw Error('stream expected'); },
    async stream(_url, _headers, body, chunk) {
      requests++;
      assert.equal(JSON.parse(body).tools, undefined);
      chunk(chatChunk('partial')); entered.done(); await release.wait();
      chunk(chatChunk(' complete')); chunk(chatChunk('', true)); chunk('data: [DONE]\n\n');
    }, cancel() { cancellations++; } }));
  try {
    f.c.draft('Question'); await f.c.send(); await entered.wait();
    f.c.draft('Queued synthetic question'); await f.c.send();
    assert.equal(f.c.snapshot().chat.queuedMessages.length, 1);
    f.c.foreground(false); await f.c.flush();
    assert.equal(f.c.runtime.active(f.id), true);
    assert.equal(f.chats.get(f.id)?.turns[0].reply, 'partial');
    // Recover an independent copy as if the process had been killed exactly now.
    const copied = new Storage(); copied.raw = f.chat.raw;
    const reopened = new ConversationRepository(copied, () => 'fresh');
    assert.equal(await reopened.load(), 1);
    assert.equal(reopened.get(f.id)?.turns[0].status, 'interrupted');
    assert.equal(reopened.get(f.id)?.turns[0].reply, 'partial');
    assert.equal(requests, 1);
    release.done(); await f.c.runtime.idle();
    assert.equal(f.chats.get(f.id)?.turns[0].status, 'completed');
    assert.equal(f.chats.get(f.id)?.turns[0].reply, 'partial complete');
    assert.equal(cancellations, 0);
    assert.equal(requests, 1);
    f.c.foreground(true);
    assert.equal(f.c.snapshot().chat.queuedMessages.length, 1);
    assert.equal(requests, 1);
    await f.c.flush();
  } finally { release.done(); await f.c.runtime.idle(); }
});

test('opted-in lifecycle still stops before secure-key lookup has sent text, and recovery does not resend', async () => {
  const entered = latch(), release = latch();
  let requests = 0;
  const f = await fixture(() => ({ async post() { requests++; return '{}'; }, cancel() {} }), 'chat_completions', {
    async get() { entered.done(); await release.wait(); return ''; }, async put() {}, async remove() {}
  });
  try {
    f.c.draft('Synthetic text'); await f.c.send(); await entered.wait();
    f.c.foreground(false); await f.c.flush(); release.done(); await f.c.runtime.idle();
    assert.equal(f.chats.get(f.id)?.turns[0].status, 'stopped');
    f.c.foreground(true); assert.equal(requests, 0);
    await f.c.flush();
  } finally { release.done(); await f.c.runtime.idle(); }
});

test('background connection loss retains partial text and never automatically repeats the request', async () => {
  const entered = latch(), release = latch();
  let requests = 0;
  const f = await fixture(() => ({ async post() { throw Error('stream expected'); },
    async stream(_url, _headers, _body, chunk) {
      requests++; chunk(chatChunk('received')); entered.done(); await release.wait();
      throw Error('synthetic connection lost');
    }, cancel() {} }));
  try {
    f.c.draft('Synthetic text'); await f.c.send(); await entered.wait();
    f.c.foreground(false); await f.c.flush(); release.done(); await f.c.runtime.idle();
    assert.equal(f.chats.get(f.id)?.turns[0].status, 'failed');
    assert.equal(f.chats.get(f.id)?.turns[0].reply, 'received');
    f.c.foreground(true);
    assert.equal(requests, 1);
    await f.c.flush();
  } finally { release.done(); await f.c.runtime.idle(); }
});

test('a final automatic summary cannot open a new request in background after an existing text response finishes', async () => {
  const entered = latch(), release = latch();
  let requests = 0;
  const f = await fixture(() => ({ async post() { throw Error('stream expected'); },
    async stream(_url, _headers, body, chunk) {
      requests++; assert.ok(!String(JSON.parse(body).instructions).includes('上下文摘要'));
      entered.done(); await release.wait(); chunk(responsesFinal('complete synthetic answer'));
    }, cancel() {} }), 'responses');
  try {
    for (let i = 0; i < 4; i++) {
      const { turnId } = await f.chats.begin(f.id, 'Old synthetic question ' + i, 'fixture-model', f.profile.id, 'chat');
      await f.chats.finish(f.id, turnId, 'completed', 'Synthetic facts '.repeat(300));
    }
    const original = f.chats.get(f.id)?.turns;
    const phases = new Set<string>();
    const unsubscribe = f.c.subscribe(() => { phases.add(f.c.runtime.activity(f.id)?.phase || ''); });
    f.c.draft('New question'); await f.c.send(); await entered.wait();
    f.c.foreground(false); await f.c.flush(); release.done(); await f.c.runtime.idle();
    assert.equal(requests, 1);
    const saved = f.chats.get(f.id)!;
    assert.deepEqual(saved.turns.slice(0, 4), original);
    assert.equal(saved.turns[4].reply, 'complete synthetic answer');
    assert.equal(saved.turns[4].status, 'completed');
    assert.equal(saved.modelCheckpoint, undefined);
    assert.ok(phases.has('正在整理上下文'));
    assert.ok(phases.has('上下文整理失败，保留原历史'));
    unsubscribe();
    f.c.foreground(true); assert.equal(requests, 1);
    await f.c.flush();
  } finally { release.done(); await f.c.runtime.idle(); }
});
