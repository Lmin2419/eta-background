import test from 'node:test';
import assert from 'node:assert/strict';
import { PangProbeController, ProbeSampler, ProbeStorage } from '../../entry/src/main/ets/core/probe/pangProbe';

class Memory implements ProbeStorage {
  raw = '';
  failedRead = false;
  failedWrite = false;
  writes = 0;
  async read(): Promise<string> {
    if (this.failedRead) throw new Error('synthetic-private-read');
    return this.raw;
  }
  async write(raw: string): Promise<void> {
    if (this.failedWrite) throw new Error('synthetic-private-write');
    this.raw = raw;
    this.writes++;
  }
}

class Sampler implements ProbeSampler {
  callback: (() => void) | undefined;
  late: (() => void) | undefined;
  starts = 0;
  stops = 0;
  start(observe: () => void): void { this.callback = observe; this.late = observe; this.starts++; }
  stop(): void { this.callback = undefined; this.stops++; }
  emit(): void { this.callback?.(); }
}

function setup(store = new Memory(), environment: 'app' | 'preview' = 'app') {
  let time = 1000;
  const sampler = new Sampler();
  const probe = new PangProbeController(store, sampler, () => time, environment);
  return { store, sampler, probe, advance: (ms: number) => { time += ms; } };
}

async function open(probe: PangProbeController): Promise<void> {
  probe.setForeground(true);
  probe.setPageVisible(true);
  await probe.initialize();
}

test('only explicit foreground page interaction starts samples or counts manual clicks', async () => {
  const { probe, sampler, advance } = setup();
  assert.equal(probe.start(), false);
  assert.equal(probe.manualClick(), false);
  await probe.initialize();
  probe.setPageVisible(true);
  assert.equal(probe.start(), false); // real foreground callback absent
  probe.setForeground(true);
  assert.equal(sampler.starts, 0);
  assert.equal(probe.manualClick(), true);
  assert.equal(probe.start(), true);
  assert.equal(probe.start(), false);
  advance(1050);
  sampler.emit();
  advance(1420);
  sampler.emit();
  assert.equal(probe.snapshot().manualClicks, 1);
  assert.equal(probe.snapshot().samples, 2);
  assert.equal(probe.snapshot().maxSampleGapMs, 1420);
  probe.pause();
  sampler.late?.();
  assert.equal(probe.snapshot().samples, 2);
  assert.equal(probe.snapshot().stop, 'manual');
});

// User changed the previous pause-on-background contract. The original negative
// assertions are now replaced by exact passive observations and no auto restart.
test('actual background/foreground callbacks observe only delivered timer callbacks, never infer samples', async () => {
  const { probe, sampler, advance } = setup();
  await open(probe);
  probe.start();
  advance(1000);
  sampler.emit();
  probe.setForeground(false);
  advance(1000);
  sampler.emit();
  advance(599000);
  // No timer callback in the remaining real interval: do not fabricate 599 samples.
  assert.equal(probe.snapshot().samples, 2);
  assert.equal(probe.snapshot().backgroundSamples, 1);
  assert.equal(probe.manualClick(), false);
  probe.setForeground(true);
  const s = probe.snapshot();
  assert.equal(s.samples, 2);
  assert.equal(s.running, true);
  assert.equal(s.stop, 'none');
  assert.equal(s.foregroundEvents, 1);
  assert.equal(s.backgroundEvents, 1);
  assert.equal(s.lastAwayMs, 600000);
  assert.equal(s.maxSampleGapMs, 1000);
  assert.equal(sampler.starts, 1);
  assert.equal(sampler.stops, 0);
  sampler.emit(); // actual next callback measures the gap; still not a count estimate
  assert.equal(probe.snapshot().samples, 3);
  assert.equal(probe.snapshot().lastSampleGapMs, 599000);
  assert.equal(probe.snapshot().maxSampleGapMs, 599000);
  assert.equal(probe.snapshot().backgroundSamples, 1);
  assert.match(probe.report(), /continuous_background=not-tested/);
  assert.match(probe.report(), /real_transfer=not-tested/);
  assert.match(probe.report(), /system_stop_reason=unavailable/);
  assert.match(probe.report(), /float_ball=unavailable/);
  probe.pause();
  assert.equal(sampler.stops, 1);
});

test('departing page stops; returning requires a new explicit start', async () => {
  const { probe, sampler } = setup();
  await open(probe);
  probe.start();
  const previousCallback = sampler.late;
  probe.setPageVisible(false);
  assert.equal(probe.snapshot().stop, 'page-left');
  assert.equal(probe.manualClick(), false);
  probe.setPageVisible(true);
  sampler.late?.();
  assert.equal(probe.snapshot().samples, 0);
  assert.equal(sampler.starts, 1);
  assert.equal(probe.start(), true);
  assert.equal(sampler.starts, 2);
  previousCallback?.();
  assert.equal(probe.snapshot().samples, 0);
  probe.pause();
});

test('saved synthetic counters restore without automatically replaying a running probe', async () => {
  const first = setup();
  await open(first.probe);
  first.probe.manualClick();
  first.probe.start();
  first.advance(1000);
  first.sampler.emit();
  await first.probe.flush();
  const second = setup(first.store);
  await open(second.probe);
  assert.equal(second.probe.snapshot().manualClicks, 1);
  assert.equal(second.probe.snapshot().samples, 1);
  assert.equal(second.probe.snapshot().restored, true);
  assert.equal(second.probe.snapshot().previousInterrupted, true);
  assert.equal(second.probe.snapshot().stop, 'interrupted');
  assert.equal(second.probe.snapshot().running, false);
  assert.equal(second.sampler.starts, 0);
  first.probe.pause();
});

test('storage errors and invalid document are explicit without raw or personal content', async () => {
  const memory = new Memory();
  memory.raw = '{"version":1,"personal":"synthetic-private-address"}';
  const { probe } = setup(memory);
  await open(probe);
  assert.equal(probe.snapshot().storage, 'invalid');
  await probe.flush();
  assert.equal(probe.snapshot().storage, 'invalid');
  assert.equal(memory.raw, '{"version":1,"personal":"synthetic-private-address"}');
  assert.equal(probe.report().includes('synthetic-private-address'), false);
  memory.failedWrite = true;
  probe.manualClick();
  await probe.flush();
  assert.equal(probe.snapshot().storage, 'write-failed');
  assert.equal(probe.report().includes('synthetic-private-write'), false);
  memory.failedWrite = false;
  await probe.flush();
  assert.equal(probe.snapshot().storage, 'ready');
  assert.match(memory.raw, /"manualClicks":1/);
  assert.equal(memory.raw.includes('synthetic-private'), false);
  const broken = new Memory();
  broken.failedRead = true;
  const other = setup(broken);
  await open(other.probe);
  assert.equal(other.probe.snapshot().storage, 'unavailable');
  assert.equal(other.probe.report().includes('synthetic-private-read'), false);
});

test('clock reversal and sample ceiling cannot pretend continuous activity', async () => {
  const { probe, sampler, advance } = setup();
  await open(probe);
  probe.start();
  advance(-100);
  sampler.emit();
  assert.equal(probe.snapshot().clockUncertain, true);
  assert.equal(probe.snapshot().maxSampleGapMs, 0);
  for (let i = 1; i < 1200; i++) { advance(1000); sampler.emit(); }
  assert.equal(probe.snapshot().samples, 1200);
  assert.equal(probe.snapshot().running, false);
  assert.equal(probe.snapshot().stop, 'sample-limit');
  sampler.late?.();
  assert.equal(probe.snapshot().samples, 1200);
});

test('preview cannot claim actual notification delivery; report stays fixed fields', async () => {
  const { probe } = setup(new Memory(), 'preview');
  await open(probe);
  probe.notification('request-accepted');
  assert.equal(probe.snapshot().notification, 'unavailable');
  assert.match(probe.report(), /environment=preview/);
  assert.match(probe.report(), /notification=unavailable/);
  const app = setup();
  await open(app.probe);
  app.probe.notification('disabled');
  assert.match(app.probe.report(), /notification=disabled/);
  app.probe.notification('request-accepted');
  assert.match(app.probe.report(), /notification=request-accepted/);
  assert.doesNotMatch(app.probe.report(), /notification=(displayed|success)/);
});

test('flush coalesces pending saves and keeps latest actual counters', async () => {
  const { probe, store } = setup();
  await open(probe);
  for (let i = 0; i < 100; i++) probe.manualClick();
  await probe.flush();
  assert.equal(JSON.parse(store.raw).manualClicks, 100);
  assert.ok(store.writes < 100);
});

test('no delivered background callback until return: observed time limit stops without inventing samples', async () => {
  const { probe, sampler, advance } = setup();
  await open(probe);
  probe.start();
  advance(1000); sampler.emit();
  probe.setForeground(false);
  advance(25 * 60 * 1000);
  assert.equal(probe.snapshot().running, true); // no process callback means no claim of a stop
  probe.setForeground(true);
  assert.equal(probe.snapshot().running, false);
  assert.equal(probe.snapshot().stop, 'time-limit');
  assert.equal(probe.snapshot().samples, 1);
  assert.equal(probe.snapshot().backgroundSamples, 0);
  sampler.late?.();
  assert.equal(probe.snapshot().samples, 1);
});

test('background interruption persists only actually observed samples; legacy v1 reads without replay', async () => {
  const first = setup();
  await open(first.probe);
  first.probe.start();
  first.probe.setForeground(false);
  first.advance(1000); first.sampler.emit();
  await first.probe.flush();
  const second = setup(first.store);
  await open(second.probe);
  assert.equal(second.probe.snapshot().previousInterrupted, true);
  assert.equal(second.probe.snapshot().backgroundSamples, 1);
  assert.equal(second.probe.snapshot().running, false);
  assert.equal(second.sampler.starts, 0);
  first.probe.pause();

  const legacy = new Memory();
  legacy.raw = JSON.stringify({ ...JSON.parse(first.store.raw), version: 1, backgroundSamples: undefined, running: false, stop: 'background' });
  const restored = setup(legacy);
  await open(restored.probe);
  assert.equal(restored.probe.snapshot().restored, true);
  assert.equal(restored.probe.snapshot().stop, 'background');
  assert.equal(restored.probe.snapshot().backgroundSamples, 0);
  assert.equal(restored.sampler.starts, 0);
});
