// 随身助手原创代码：PANG 40 号试验页，仅本应用自己的合成诊断。
// No device control, screenshot, model, network or privileged background capability.
export type ProbeEnvironment = 'app' | 'preview';
export type ProbeForeground = 'unknown' | 'foreground' | 'background';
export type ProbeStorageStatus = 'loading' | 'ready' | 'invalid' | 'unavailable' | 'write-failed';
export type ProbeStop = 'none' | 'manual' | 'background' | 'page-left' | 'sample-limit' | 'time-limit' | 'interrupted' | 'sampler-unavailable';
export type ProbeNotification = 'not-run' | 'disabled' | 'request-accepted' | 'failed' | 'unavailable';

export interface ProbeStorage {
  read(): Promise<string>;
  write(raw: string): Promise<void>;
}

/** Ordinary in-process timer; observations only, never a background service. */
export interface ProbeSampler {
  start(observe: () => void): void;
  stop(): void;
}

export interface PangProbeSnapshot {
  environment: ProbeEnvironment;
  ready: boolean;
  storage: ProbeStorageStatus;
  foreground: ProbeForeground;
  pageVisible: boolean;
  running: boolean;
  manualClicks: number;
  samples: number;
  backgroundSamples: number;
  lastSampleGapMs: number;
  maxSampleGapMs: number;
  foregroundEvents: number;
  backgroundEvents: number;
  lastAwayMs: number;
  maxAwayMs: number;
  clockUncertain: boolean;
  restored: boolean;
  previousInterrupted: boolean;
  stop: ProbeStop;
  notification: ProbeNotification;
}

interface ProbeDocument {
  version: 1 | 2;
  manualClicks: number;
  samples: number;
  backgroundSamples?: number;
  lastSampleGapMs: number;
  maxSampleGapMs: number;
  foregroundEvents: number;
  backgroundEvents: number;
  lastAwayMs: number;
  maxAwayMs: number;
  clockUncertain: boolean;
  running: boolean;
  stop: ProbeStop;
}

const MAX_COUNT = 1000000;
const MAX_GAP_MS = 24 * 60 * 60 * 1000;
const MAX_RUN_SAMPLES = 1200;
const MAX_RUN_MS = 25 * 60 * 1000;

export function emptyPangProbe(environment: ProbeEnvironment = 'app'): PangProbeSnapshot {
  return {
    environment, ready: false, storage: 'loading', foreground: 'unknown',
    pageVisible: false, running: false, manualClicks: 0, samples: 0, backgroundSamples: 0,
    lastSampleGapMs: 0, maxSampleGapMs: 0, foregroundEvents: 0, backgroundEvents: 0,
    lastAwayMs: 0, maxAwayMs: 0, clockUncertain: false, restored: false,
    previousInterrupted: false, stop: 'none', notification: 'not-run',
  };
}

function boundedCount(value: number): number { return Math.min(MAX_COUNT, value + 1); }
function integerIn(value: number, max: number): boolean {
  return Number.isInteger(value) && value >= 0 && value <= max;
}
function validDocument(d: ProbeDocument): boolean {
  return d !== null && typeof d === 'object' && (d.version === 1 || d.version === 2) &&
    (d.version === 1 || (d.backgroundSamples !== undefined && integerIn(d.backgroundSamples, d.samples))) &&
    [d.manualClicks, d.samples, d.foregroundEvents, d.backgroundEvents].every(n => integerIn(n, MAX_COUNT)) &&
    [d.lastSampleGapMs, d.maxSampleGapMs, d.lastAwayMs, d.maxAwayMs].every(n => integerIn(n, MAX_GAP_MS)) &&
    typeof d.clockUncertain === 'boolean' && typeof d.running === 'boolean' &&
    ['none', 'manual', 'background', 'page-left', 'sample-limit', 'time-limit', 'interrupted', 'sampler-unavailable'].includes(d.stop);
}

/**
 * Counts actual local button presses and observed timer callbacks only. Existing ordinary
 * callbacks may arrive in background; no keepalive or restart is requested. A stored active
 * flag from another process is an interrupted run, not success.
 * Only fixed numeric/boolean fields are persisted; reports never consume arbitrary text.
 */
export class PangProbeController {
  private state: PangProbeSnapshot;
  private listeners: Array<() => void> = [];
  private loading: Promise<void> | undefined;
  private lastObservedAt = 0;
  private runStartedAt = 0;
  private runSamples = 0;
  private generation = 0;
  private backgroundAt = 0;
  private pendingWrite: string | undefined;
  private writing: Promise<void> | undefined;

  constructor(
    private storage: ProbeStorage,
    private sampler: ProbeSampler,
    private now: () => number = Date.now,
    environment: ProbeEnvironment = 'app',
  ) { this.state = emptyPangProbe(environment); }

  snapshot(): PangProbeSnapshot { return { ...this.state }; }
  subscribe(listener: () => void): () => void {
    this.listeners.push(listener);
    return () => { this.listeners = this.listeners.filter(value => value !== listener); };
  }
  private changed(): void { this.listeners.slice().forEach(listener => listener()); }

  initialize(): Promise<void> {
    if (!this.loading) this.loading = this.restore();
    return this.loading;
  }

  private async restore(): Promise<void> {
    try {
      const raw = await this.storage.read();
      if (raw !== '') {
        try {
          if (raw.length > 2048) throw new Error('invalid');
          const d = JSON.parse(raw) as ProbeDocument;
          if (!validDocument(d)) throw new Error('invalid');
          this.state.manualClicks = d.manualClicks;
          this.state.samples = d.samples;
          // v1 explicitly paused on backgrounding, so it could not collect background samples.
          this.state.backgroundSamples = d.version === 2 ? (d.backgroundSamples || 0) : 0;
          this.state.lastSampleGapMs = d.lastSampleGapMs;
          this.state.maxSampleGapMs = d.maxSampleGapMs;
          this.state.foregroundEvents = d.foregroundEvents;
          this.state.backgroundEvents = d.backgroundEvents;
          this.state.lastAwayMs = d.lastAwayMs;
          this.state.maxAwayMs = d.maxAwayMs;
          this.state.clockUncertain = d.clockUncertain;
          this.state.restored = true;
          this.state.previousInterrupted = d.running;
          this.state.stop = d.running ? 'interrupted' : d.stop;
          // A previous process's callback is not evidence of what happened while away.
          // Only a measured interval between actual callbacks in this process is reported.
        } catch (_) { this.state.storage = 'invalid'; }
      }
      if (this.state.storage !== 'invalid') this.state.storage = 'ready';
    } catch (_) { this.state.storage = 'unavailable'; }
    this.state.ready = true;
    this.changed();
  }

  setForeground(foreground: boolean): void {
    const next: ProbeForeground = foreground ? 'foreground' : 'background';
    if (next === this.state.foreground) return;
    this.state.foreground = next;
    if (foreground) {
      if (this.state.ready) this.state.foregroundEvents = boundedCount(this.state.foregroundEvents);
      if (this.backgroundAt > 0) {
        const gap = this.duration(this.backgroundAt, this.now());
        if (gap !== undefined) {
          this.state.lastAwayMs = gap;
          this.state.maxAwayMs = Math.max(this.state.maxAwayMs, gap);
        }
        this.backgroundAt = 0;
      }
    } else {
      if (this.state.ready) this.state.backgroundEvents = boundedCount(this.state.backgroundEvents);
      this.backgroundAt = this.now();
      // User opted into observing the normal process timer. Do not pause or restart it here.
    }
    this.checkElapsedLimit(this.now());
    this.changed();
    this.persist();
  }

  setPageVisible(visible: boolean): void {
    if (this.state.pageVisible === visible) return;
    this.state.pageVisible = visible;
    const paused = !visible && this.state.running;
    if (paused) this.stopRunning('page-left');
    this.changed();
    if (paused) this.persist();
  }

  manualClick(): boolean {
    if (!this.canInteract()) return false;
    this.state.manualClicks = boundedCount(this.state.manualClicks);
    this.changed();
    this.persist();
    return true;
  }

  start(): boolean {
    if (!this.canInteract() || this.state.running) return false;
    this.state.running = true;
    this.state.stop = 'none';
    this.lastObservedAt = this.now();
    this.runStartedAt = this.lastObservedAt;
    this.runSamples = 0;
    try {
      const generation = ++this.generation;
      this.sampler.start(() => { if (generation === this.generation) this.observe(); });
    } catch (_) {
      this.stopRunning('sampler-unavailable');
      this.changed();
      this.persist();
      return false;
    }
    this.changed();
    this.persist();
    return true;
  }

  pause(): void {
    if (!this.state.running) return;
    this.stopRunning('manual');
    this.changed();
    this.persist();
  }

  private canInteract(): boolean {
    return this.state.ready && this.state.pageVisible && this.state.foreground === 'foreground';
  }

  private stopRunning(reason: ProbeStop): void {
    if (!this.state.running) return;
    // Close the gate first; even a late timer callback cannot record a fake sample.
    this.state.running = false;
    this.generation++;
    this.state.stop = reason;
    try { this.sampler.stop(); } catch (_) { this.state.stop = 'sampler-unavailable'; }
  }

  private duration(before: number, after: number): number | undefined {
    const gap = after - before;
    if (!integerIn(gap, MAX_GAP_MS)) {
      this.state.clockUncertain = true;
      return undefined;
    }
    return gap;
  }

  private checkElapsedLimit(current: number): void {
    if (!this.state.running) return;
    // Evaluated only when a real callback arrives; suspended processes cannot run
    // a timer or claim an exact stop time. The separate sample cap bounds writes.
    const rawElapsed = current - this.runStartedAt;
    if (!Number.isFinite(rawElapsed) || rawElapsed < 0 || rawElapsed > MAX_GAP_MS) this.state.clockUncertain = true;
    if (rawElapsed >= MAX_RUN_MS) this.stopRunning('time-limit');
  }

  private observe(): void {
    if (!this.state.running || !this.state.ready || !this.state.pageVisible) return;
    const current = this.now();
    const gap = this.duration(this.lastObservedAt, current);
    if (gap !== undefined) {
      this.state.lastSampleGapMs = gap;
      this.state.maxSampleGapMs = Math.max(this.state.maxSampleGapMs, gap);
    }
    this.lastObservedAt = current;
    this.state.samples = boundedCount(this.state.samples);
    if (this.state.foreground === 'background') this.state.backgroundSamples = boundedCount(this.state.backgroundSamples);
    this.runSamples++;
    if (this.runSamples >= MAX_RUN_SAMPLES) this.stopRunning('sample-limit');
    else this.checkElapsedLimit(current);
    this.changed();
    // Bound preference traffic. Explicit pause, leave, background and start also persist.
    if (!this.state.running || this.runSamples % 5 === 0) this.persist();
  }

  notification(result: ProbeNotification): void {
    if (this.state.environment === 'preview') this.state.notification = 'unavailable';
    else if (['not-run', 'disabled', 'request-accepted', 'failed', 'unavailable'].includes(result)) this.state.notification = result;
    else this.state.notification = 'failed';
    this.changed();
  }

  private persist(): void {
    if (!this.state.ready) return;
    const document: ProbeDocument = {
      version: 2, manualClicks: this.state.manualClicks, samples: this.state.samples, backgroundSamples: this.state.backgroundSamples,
      lastSampleGapMs: this.state.lastSampleGapMs, maxSampleGapMs: this.state.maxSampleGapMs,
      foregroundEvents: this.state.foregroundEvents, backgroundEvents: this.state.backgroundEvents,
      lastAwayMs: this.state.lastAwayMs, maxAwayMs: this.state.maxAwayMs,
      clockUncertain: this.state.clockUncertain, running: this.state.running, stop: this.state.stop,
    };
    this.pendingWrite = JSON.stringify(document);
    if (!this.writing) this.writing = Promise.resolve().then(() => this.drain());
  }

  private async drain(): Promise<void> {
    while (this.pendingWrite !== undefined) {
      const raw = this.pendingWrite;
      this.pendingWrite = undefined;
      try {
        await this.storage.write(raw);
        if (this.state.storage !== 'ready') {
          this.state.storage = 'ready';
          this.changed();
        }
      } catch (_) {
        this.state.storage = 'write-failed';
        this.changed();
      }
    }
    this.writing = undefined;
  }

  async flush(): Promise<void> {
    // A copy-only/read-only visit must not overwrite an invalid former probe record.
    // Running samples and explicitly failed writes may still need a final save.
    if (this.state.running || this.state.storage === 'write-failed') this.persist();
    if (this.writing) await this.writing;
  }

  report(): string {
    const s = this.snapshot();
    return [
      'PANG local probe v2', 'environment=' + s.environment,
      'storage=' + s.storage, 'foreground=' + s.foreground,
      'manual_clicks=' + s.manualClicks, 'observed_samples=' + s.samples,
      'observed_background_samples=' + s.backgroundSamples,
      'last_sample_gap_ms=' + s.lastSampleGapMs, 'max_sample_gap_ms=' + s.maxSampleGapMs,
      'foreground_callbacks=' + s.foregroundEvents, 'background_callbacks=' + s.backgroundEvents,
      'last_away_ms=' + s.lastAwayMs, 'max_away_ms=' + s.maxAwayMs,
      'clock_uncertain=' + s.clockUncertain, 'restored=' + s.restored,
      'previous_run_interrupted=' + s.previousInterrupted, 'running=' + s.running,
      'stop=' + s.stop, 'notification=' + s.notification,
      'continuous_background=not-tested (passive callbacks only)',
      'real_transfer=not-tested',
      'system_stop_reason=unavailable', 'float_ball=unavailable (no qualified permission)',
      'cross_app_control=unavailable (not included)',
    ].join('\n');
  }
}
