import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../entry/src/main/ets/core/drafts';
import { FoundationController, emptyShellState } from '../../entry/src/main/ets/core/foundation/controller';
import { ProfileRepository, SecretStorage } from '../../entry/src/main/ets/core/profiles';
import { HttpTransport } from '../../entry/src/main/ets/core/model';
import {
  LocalTaskActivity, localTasksFor, openLocalTask, projectLocalTasks, stopSelectedLocalTask,
} from '../../entry/src/main/ets/core/tasks/localTaskView';

test('not-ready, idle and unmapped runtime are distinct; no invented row', () => {
  const current = { id: 'c', title: 'Synthetic title' };
  const known = [{ id: 'other', title: 'Other' }];
  const missing = () => undefined;
  assert.equal(projectLocalTasks(false, false, true, current, known, missing).availability, 'unavailable');
  assert.equal(projectLocalTasks(true, false, false, current, known, missing).availability, 'idle');
  const unmapped = projectLocalTasks(true, false, true, current, known, missing);
  assert.equal(unmapped.availability, 'unmapped');
  assert.deepEqual(unmapped.rows, []);
  assert.equal(localTasksFor(undefined, emptyShellState()).availability, 'unavailable');
});

test('selected unadmitted identity and unfiltered known rows use strict live identifiers and fixed status', () => {
  const known = [{ id: 'b', title: 'Known B' }, { id: 'b', title: 'Duplicate' }, { id: 'c', title: 'Stale' }, { id: 'd', title: 'Misattributed' }];
  const live = new Map<string, LocalTaskActivity>([
    ['a', { id: 'r-a', conversationId: 'a', active: true, phase: '正在准备' }],
    ['b', { id: 'r-b', conversationId: 'b', active: true, phase: 'synthetic-private-error-text' }],
    ['c', { id: 'r-c', conversationId: 'c', active: false, phase: '正在停止…' }],
    ['d', { id: 'r-d', conversationId: 'another', active: true, phase: '正在整理上下文' }],
  ]);
  const view = projectLocalTasks(true, false, true, { id: 'a', title: 'Selected A' }, known, id => live.get(id));
  assert.deepEqual(view.rows, [
    { conversationId: 'a', runId: 'r-a', title: 'Selected A', phase: 'preparing', current: true },
    { conversationId: 'b', runId: 'r-b', title: 'Known B', phase: 'replying', current: false },
  ]);
  assert.equal(JSON.stringify(view).includes('synthetic-private-error-text'), false);
});

class Storage {
  raw = '';
  async read(): Promise<string> { return this.raw; }
  async write(value: string): Promise<void> { this.raw = value; }
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason: Error) => void;
  const promise = new Promise<T>((ok, no) => { resolve = ok; reject = no; });
  return { promise, resolve, reject };
}

const answer = JSON.stringify({ choices: [{ message: { role: 'assistant', content: 'synthetic-private-reply' }, finish_reason: 'stop' }] });

async function fixture() {
  let serial = 0;
  const secrets: SecretStorage = { put: async () => {}, get: async () => '', remove: async () => {} };
  const profiles = new ProfileRepository(new Storage(), secrets, () => 'profile-' + ++serial);
  await profiles.load();
  await profiles.save({
    id: '', name: 'Synthetic service', baseUrl: 'https://example.invalid/v1',
    model: 'fixture-model', models: ['fixture-model'], streaming: false,
    screenshots: false, allowInsecureHttp: false,
  }, '', false);
  let controller: FoundationController;
  const chats = new ConversationRepository(new Storage(), () => 'conversation-' + ++serial, Date.now,
    () => controller?.changed(), 2);
  const drafts = new DraftRepository(new Storage());
  const executions: Array<{ result: ReturnType<typeof deferred<string>>; cancelled: boolean }> = [];
  const transport = (): HttpTransport => {
    const execution = { result: deferred<string>(), cancelled: false };
    // No real sockets, model, filesystem or device. Only the explicit synthetic controller send
    // creates a pending response which this test can settle or cancel.
    return {
      post: async () => { executions.push(execution); return execution.result.promise; },
      cancel: () => { execution.cancelled = true; execution.result.reject(Error('CANCELLED')); },
    };
  };
  controller = new FoundationController({
    chats, drafts, profiles, transport, uuid: () => 'run-' + ++serial,
    load: async () => { await chats.load(); await drafts.load(); },
  });
  await controller.initialize();
  return { controller, chats, executions };
}

async function until(check: () => boolean): Promise<void> {
  for (let i = 0; i < 500; i++) {
    if (check()) return;
    await new Promise(resolve => setImmediate(resolve));
  }
  assert.fail('synthetic state transition did not arrive');
}

test('actual local controller projection sees two explicit fake replies, and stop cannot switch or target a stale run', async () => {
  const { controller, chats, executions } = await fixture();
  const current = () => localTasksFor(controller, controller.snapshot());
  assert.equal(current().availability, 'idle');
  const a = controller.snapshot().chat.id;
  await chats.rename(a, 'Task A');
  controller.draft('synthetic-private-prompt-A');
  await controller.send();
  await until(() => executions.length === 1);
  const first = current();
  assert.equal(first.rows.length, 1);
  assert.equal(first.rows[0].title, 'Task A');
  assert.equal(first.rows[0].current, true);
  assert.equal(JSON.stringify(first).includes('synthetic-private-prompt-A'), false);

  await controller.newConversation();
  const b = controller.snapshot().chat.id;
  await chats.rename(b, 'Task B');
  controller.searchConversations('does-not-match');
  assert.equal(controller.snapshot().conversations.length, 0);
  assert.equal(current().rows[0].conversationId, a); // unfiltered real repository
  assert.equal(current().rows[0].current, false);
  assert.equal(stopSelectedLocalTask(controller, first.rows[0]), false);
  assert.equal(executions[0].cancelled, false);

  controller.draft('synthetic-private-prompt-B');
  await controller.send();
  await until(() => executions.length === 2);
  const both = current();
  assert.equal(both.rows.length, 2);
  assert.equal(both.rows[0].conversationId, b);
  const oldA = both.rows.find(r => r.conversationId === a)!;
  const oldB = both.rows.find(r => r.conversationId === b)!;
  assert.equal(await openLocalTask(controller, oldA), true);
  assert.equal(controller.ports.chats.selectedId, a);
  assert.equal(executions.length, 2); // opening did not send or schedule anything
  assert.equal(stopSelectedLocalTask(controller, oldB), false);
  assert.equal(stopSelectedLocalTask(controller, { ...oldA, runId: 'different-stale-run' }), false);
  assert.equal(stopSelectedLocalTask(controller, oldA), true);
  await controller.runtime.idleConversation(a);
  assert.equal(chats.get(a)?.turns[0].status, 'stopped');
  assert.equal(executions[0].cancelled, true);
  assert.equal(executions[1].cancelled, false);
  assert.equal(current().rows.length, 1);
  assert.equal(await openLocalTask(controller, oldA), false);
  assert.equal(stopSelectedLocalTask(controller, oldA), false);
  executions[1].result.resolve(answer);
  await controller.runtime.idle();
  assert.equal(current().availability, 'idle');
  assert.equal(current().rows.length, 0);
  assert.equal(executions.length, 2);
  assert.equal(chats.get(b)?.turns[0].reply, 'synthetic-private-reply');
  await controller.flush();
});

import { capsuleAction,performCapsuleAction } from '../../entry/src/main/ets/core/tasks/localTaskView';

test('D6 stop preserves the next draft, old taps cannot send twice, failure is retried explicitly',async()=>{
  const {controller:c,executions}=await fixture();
  const current=()=>{const shell=c.snapshot();return capsuleAction(shell,localTasksFor(c,shell));};
  c.draft('first');await c.send();await until(()=>executions.length===1);
  c.draft('second');await c.send();
  const stop=current();
  assert.equal(stop.kind,'stop');assert.equal(stop.queued,1);
  assert.ok(await performCapsuleAction(c,stop));await c.runtime.idle();
  assert.equal(executions.length,1);
  const next=current();assert.equal(next.kind,'queued');
  assert.ok(await performCapsuleAction(c,next));await until(()=>executions.length===2);
  assert.equal(await performCapsuleAction(c,next),false);
  assert.equal(await performCapsuleAction(c,stop),false);
  executions[1].result.reject(Error('offline'));await c.runtime.idle();
  const retry=current();assert.equal(retry.kind,'retry');
  assert.ok(await performCapsuleAction(c,retry));await until(()=>executions.length===3);
  assert.equal(await performCapsuleAction(c,retry),false);
  executions[2].result.resolve(answer);await c.runtime.idle();await c.flush();
  assert.equal(current().kind,'idle');assert.equal(c.snapshot().chat.rows.at(-1)?.reply,'synthetic-private-reply');
});
