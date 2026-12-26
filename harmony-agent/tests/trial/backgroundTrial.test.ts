import test from 'node:test';
import assert from 'node:assert/strict';
import { BackgroundTrial, KeepMode, TRIAL_SECONDS, emptyRecord, parseRecord } from '../../entry/src/main/ets/core/trial/backgroundTrial';

function setup(raw = '', mode: KeepMode = 'continuous') {
  const s = { clock: 1000, raw, tick: undefined as (() => void) | undefined, link: true as boolean | null, progress: 0, keptStopped: 0 };
  const trial = new BackgroundTrial({ read: async () => s.raw, write: async v => { s.raw = v; } },
    { start: async say => { say('系统答应了'); s.clock += 5000; return mode; }, progress: d => { s.progress = d; }, stop: async () => { s.keptStopped++; } },
    { start: t => { s.tick = t; }, stop: () => { s.tick = undefined; } }, async () => s.link, () => {}, () => s.clock);
  const run = (n: number, step = 1000) => { for (let i = 0; i < n; i++) { s.clock += step; s.tick?.(); } };
  return { s, trial, run };
}
const settle = () => new Promise(resolve => setImmediate(resolve));

test('time spent on the permission dialog is not counted as a gap', async () => {
  const { trial, run } = setup(); await trial.load(); await trial.start(); run(3);
  const r = trial.snapshot(); assert.equal(r.ticks, 3); assert.equal(r.gaps.front, 1000); assert.equal(r.events[0].at, 0);
});
test('a pause is charged to where the phone was, and lock beats background', async () => {
  const { s, trial, run } = setup(); await trial.load(); await trial.start(); run(2);
  trial.setForeground(false); run(5); run(1, 42000);
  trial.setLocked(true); run(3); run(1, 90000); trial.setLocked(false); trial.setForeground(true); run(2);
  await trial.stop();
  const r = trial.snapshot();
  assert.deepEqual(r.gaps, { front: 1000, back: 42000, locked: 90000 });
  assert.match(trial.report().join('\n'), /切到后台：47 秒，最长断了 42 秒\n锁屏：1 分 33 秒，最长断了 1 分 30 秒/);
  assert.equal(s.keptStopped, 1); assert.equal(s.tick, undefined);
});
test('coming back after a freeze charges the freeze to the background, not the foreground', async () => {
  const { s, trial, run } = setup(); await trial.load(); await trial.start(); run(1); trial.setForeground(false);
  s.clock += 600000; trial.setForeground(true); run(1);
  assert.equal(trial.snapshot().gaps.back, 600000); assert.equal(trial.snapshot().gaps.front, 1000);
});
test('a killed process is reported with the last tick and what the system said', async () => {
  const first = setup(); await first.trial.load(); await first.trial.start(); first.trial.setForeground(false); first.run(65); await settle();
  const again = setup(first.s.raw); again.trial.lastExit('资源管控'); await again.trial.load();
  const r = again.trial.snapshot();
  assert.equal(r.running, false); assert.equal(r.end, 'PANG 被停掉，最后一笔在第 1 分 5 秒；系统说：资源管控');
  assert.equal(again.s.tick, undefined);
});
test('losing the background task is noted and counting goes on', async () => {
  const { trial, run } = setup(); await trial.load(); await trial.start(); trial.revoked('系统收回了长时任务，原因 4'); run(2);
  assert.equal(trial.snapshot().running, true); assert.match(trial.report().join('\n'), /原因 4/);
});
test('phone link checks are counted, and no phone means no checks', async () => {
  const { s, trial, run } = setup(); await trial.load(); await trial.start(); run(10); await settle(); s.link = false; run(10); await settle(); s.link = null; run(10); await settle();
  assert.equal(trial.snapshot().linkOk, 1); assert.equal(trial.snapshot().linkBad, 1);
});
test('it ends by itself and progress is the real elapsed time', async () => {
  const { s, trial, run } = setup(); await trial.load(); await trial.start(); run(100); assert.equal(s.progress, 100);
  run(TRIAL_SECONDS); await settle(); assert.equal(trial.snapshot().running, false); assert.match(trial.snapshot().end, /25 分钟/);
});
test('a second start is ignored while the first is still asking', async () => {
  const { trial } = setup(); await trial.load(); await Promise.all([trial.start(), trial.start()]); assert.equal(trial.snapshot().events.length, 1);
});
test('broken records are ignored', () => {
  assert.equal(parseRecord('{'), null); assert.equal(parseRecord('{"version":1}'), null);
  assert.equal(parseRecord(JSON.stringify({ ...emptyRecord(), ticks: -1 })), null); assert.ok(parseRecord(JSON.stringify(emptyRecord())));
});
