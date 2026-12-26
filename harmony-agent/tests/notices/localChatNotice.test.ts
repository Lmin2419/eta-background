import test from 'node:test';
import assert from 'node:assert/strict';
import { LocalChatNotice, LocalNoticePhase, LocalNoticePort, NoticeActivity } from '../../entry/src/main/ets/core/notices/localChatNotice';

class Port implements LocalNoticePort {
  allowed = true;
  registered = false;
  fail = false;
  failCancel = false;
  calls: Array<[LocalNoticePhase, boolean]> = [];
  cancels = 0;
  async enabled() { return this.allowed; }
  async active() { return this.registered; }
  async publish(phase: LocalNoticePhase, updateOnly: boolean) {
    this.calls.push([phase, updateOnly]); this.registered = true;
    if (this.fail) throw Error('synthetic secret');
  }
  async cancel() {
    this.cancels++;
    if (this.failCancel) throw Error('synthetic secret');
    this.registered = false;
  }
}
const activity = (phase = '正在准备'): NoticeActivity => ({
  id: 'run-secret', conversationId: 'conversation-secret', active: true, phase,
});
const drain = async () => { for (let i = 0; i < 12; i++) await Promise.resolve(); };

test('explicit visible enable only; fixed phase and no identifiers, content or duplicate updates', async () => {
  const port = new Port(), notice = new LocalChatNotice(port);
  notice.observe(activity(), true);
  assert.equal(notice.enable(activity(), false), false);
  assert.deepEqual(port.calls, []);
  assert.equal(notice.enable(activity(), true), true);
  await drain();
  assert.equal(notice.status, 'request-accepted');
  notice.observe(activity('fake secret text'), true); await drain();
  notice.observe(activity('another raw secret'), true); await drain();
  assert.deepEqual(port.calls, [['preparing', false], ['replying', true]]);
  notice.observe(activity('正在停止…'), true); await drain();
  assert.deepEqual(port.calls.at(-1), ['stopping', true]);
  notice.observe({ ...activity(), active: false }, true); await drain();
  assert.equal(port.cancels, 1); assert.equal(notice.status, 'off');
  notice.observe(activity(), true); await drain();
  assert.equal(port.calls.length, 3);
});

test('existing system disabled, no permission request and no retry when system later enabled', async () => {
  const port = new Port(), notice = new LocalChatNotice(port);
  port.allowed = false;
  notice.enable(activity(), true); await drain();
  assert.equal(notice.status, 'disabled');
  port.allowed = true; notice.observe(activity(), true); await drain();
  assert.deepEqual(port.calls, []); assert.equal(port.cancels, 0);
});

test('dismissed card never recreated on later phase, switching or foreground return', async () => {
  const port = new Port(), notice = new LocalChatNotice(port);
  notice.enable(activity(), true); await drain();
  port.registered = false;
  notice.observe(activity('正在整理上下文'), true); await drain();
  assert.equal(notice.status, 'dismissed');
  notice.observe(activity(), false); notice.observe(activity(), true); await drain();
  assert.deepEqual(port.calls, [['preparing', false]]);
});

test('hidden while permission check pending never publishes, hidden during publish cleans exclusively owned card', async () => {
  const port = new Port();
  let allowed!: (v: boolean) => void;
  port.enabled = () => new Promise(resolve => { allowed = resolve; });
  const notice = new LocalChatNotice(port);
  notice.enable(activity(), true); notice.observe(activity(), false);
  allowed(true); await drain();
  assert.deepEqual(port.calls, []);
  port.enabled = async () => true;
  let published!: () => void;
  port.publish = (phase, updateOnly) => {
    port.calls.push([phase, updateOnly]); port.registered = true;
    return new Promise(resolve => { published = resolve; });
  };
  notice.enable(activity(), true); await drain();
  notice.observe(activity(), false);
  assert.equal(notice.enable(activity(), true), false);
  published(); await drain();
  assert.equal(port.registered, false); assert.equal(port.cancels, 1);
  assert.equal(notice.status, 'off');
});

test('failure is fixed, one publication attempt and cleanup; uncertain cleanup blocks new opt-in', async () => {
  const port = new Port(), notice = new LocalChatNotice(port);
  port.fail = true; port.failCancel = true;
  notice.enable(activity(), true); await drain();
  assert.equal(notice.status, 'cleanup-failed');
  notice.observe(activity('正在停止…'), true); await drain();
  assert.equal(notice.enable(activity(), true), false);
  assert.equal(port.calls.length, 1); assert.equal(port.cancels, 1);
});

test('changing selected run cancels rather than automatically opting into replacement', async () => {
  const port = new Port(), notice = new LocalChatNotice(port);
  notice.enable(activity(), true); await drain();
  notice.observe({ ...activity(), id: 'replacement' }, true); await drain();
  assert.equal(notice.status, 'off'); assert.equal(port.cancels, 1);
  assert.deepEqual(port.calls, [['preparing', false]]);
});

test('in-flight phase changes coalesce to current state; explicit off never schedules another update', async () => {
  const port = new Port(), notice = new LocalChatNotice(port);
  let complete!: () => void;
  port.publish = (phase, updateOnly) => {
    port.calls.push([phase, updateOnly]); port.registered = true;
    return new Promise(resolve => { complete = resolve; });
  };
  notice.enable(activity(), true); await drain();
  notice.observe(activity('正在整理上下文'), true);
  notice.observe(activity('正在停止…'), true);
  complete(); await drain();
  assert.deepEqual(port.calls, [['preparing', false], ['stopping', true]]);
  notice.disable(); complete(); await drain();
  notice.observe(activity(), true); await drain();
  assert.equal(notice.status, 'off');
  assert.equal(port.calls.length, 2);
  assert.equal(port.cancels, 1);
});

test('explicit status check observes dismissal without creating or updating a card', async () => {
  const port = new Port(), notice = new LocalChatNotice(port);
  assert.equal(notice.canEnable, true);
  assert.equal(notice.refresh(), false);
  notice.enable(activity(), true); await drain();
  assert.equal(notice.optedIn, true);
  notice.refresh(); await drain();
  assert.deepEqual(port.calls, [['preparing', false]]);
  port.registered = false;
  assert.equal(notice.refresh(), true); await drain();
  assert.equal(notice.status, 'dismissed');
  assert.equal(notice.optedIn, false);
  assert.equal(notice.canEnable, true);
  assert.deepEqual(port.calls, [['preparing', false]]);
});

test('cleanup status remains working until exact cancellation settles, no new enable meanwhile', async () => {
  const port = new Port(), notice = new LocalChatNotice(port);
  notice.enable(activity(), true); await drain();
  let complete!: () => void;
  port.cancel = () => new Promise(resolve => { complete = resolve; });
  notice.disable();
  assert.equal(notice.optedIn, false);
  assert.equal(notice.working, true);
  assert.equal(notice.canEnable, false);
  assert.equal(notice.enable(activity(), true), false);
  complete(); await drain();
  assert.equal(notice.working, false);
  assert.equal(notice.canEnable, true);
});
