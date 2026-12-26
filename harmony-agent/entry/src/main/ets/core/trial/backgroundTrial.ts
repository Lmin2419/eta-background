// PANG 原创代码（40 号工单第 1 步）：切后台、锁屏以后还走不走。
// 每秒记一笔，只看两笔之间隔了多久；被停掉的那段时间不补、不猜。
export type KeepMode = 'none' | 'continuous' | 'short';
export type Where = 'front' | 'back' | 'locked';

export interface TrialEvent { at: number; what: string }
export interface BackgroundRecord {
  version: 1;
  running: boolean;
  startedAt: number;
  lastAt: number;
  ticks: number;
  mode: KeepMode;
  seconds: Record<Where, number>;
  gaps: Record<Where, number>;
  linkOk: number;
  linkBad: number;
  end: string;
  events: TrialEvent[];
}
export interface BackgroundSnapshot extends BackgroundRecord { ready: boolean; starting: boolean; where: Where; saved: boolean }

export interface RecordStore { read(): Promise<string>; write(raw: string): Promise<void> }
export interface KeepAlive {
  /** 申请后台运行；系统说了什么都写进 say。拿不到长时任务时退回短时的。 */
  start(say: (what: string) => void): Promise<KeepMode>;
  progress(done: number, total: number): void;
  stop(): Promise<void>;
}
export interface Ticker { start(tick: () => void): void; stop(): void }

export const TRIAL_SECONDS = 25 * 60;
const LATE_MS = 3000;
const LINK_EVERY = 10;
const SAVE_EVERY = 5;
const MAX_EVENTS = 60;
const WHERE: Where[] = ['front', 'back', 'locked'];
const WHERE_NAME: Record<Where, string> = { front: '在前台', back: '切到后台', locked: '锁屏' };
const MODE_NAME: Record<KeepMode, string> = { none: '没有申请到', continuous: '长时任务', short: '短时任务' };

export function emptyRecord(): BackgroundRecord {
  return { version: 1, running: false, startedAt: 0, lastAt: 0, ticks: 0, mode: 'none',
    seconds: { front: 0, back: 0, locked: 0 }, gaps: { front: 0, back: 0, locked: 0 }, linkOk: 0, linkBad: 0, end: '', events: [] };
}
function number(value: unknown): boolean { return typeof value === 'number' && Number.isFinite(value) && value >= 0; }
export function parseRecord(raw: string): BackgroundRecord | null {
  try {
    const r = JSON.parse(raw) as BackgroundRecord;
    const right = r.version === 1 && typeof r.running === 'boolean' && ['none', 'continuous', 'short'].includes(r.mode) && typeof r.end === 'string' &&
      [r.startedAt, r.lastAt, r.ticks, r.linkOk, r.linkBad].every(number) && WHERE.every(w => number(r.seconds[w]) && number(r.gaps[w])) &&
      Array.isArray(r.events) && r.events.length <= MAX_EVENTS && r.events.every(e => number(e.at) && typeof e.what === 'string');
    return right ? r : null;
  } catch (_) { return null; }
}
export function spell(ms: number): string {
  const s = Math.round(ms / 1000);
  return s < 60 ? s + ' 秒' : Math.floor(s / 60) + ' 分 ' + s % 60 + ' 秒';
}

export class BackgroundTrial {
  private record: BackgroundRecord = emptyRecord();
  private ready = false;
  private starting = false;
  private saved = true;
  private foreground = true;
  private locked = false;
  private exit = '';
  private checking = false;
  private writing: Promise<void> = Promise.resolve();
  private loading: Promise<void> | undefined;

  constructor(private store: RecordStore, private keep: KeepAlive, private ticker: Ticker,
    private link: () => Promise<boolean | null>, private changed: () => void, private now: () => number = Date.now) {}

  snapshot(): BackgroundSnapshot {
    return { ...this.record, seconds: { ...this.record.seconds }, gaps: { ...this.record.gaps }, events: this.record.events.slice(),
      ready: this.ready, starting: this.starting, where: this.where(), saved: this.saved };
  }
  private where(): Where { return this.locked ? 'locked' : this.foreground ? 'front' : 'back'; }

  /** 系统告诉的「上次是怎么退出的」，在 load 之前给。 */
  lastExit(what: string): void { this.exit = what; }

  load(): Promise<void> {
    if (!this.loading) this.loading = this.restore();
    return this.loading;
  }
  private async restore(): Promise<void> {
    try {
      const raw = await this.store.read(), found = raw === '' ? null : parseRecord(raw);
      if (found !== null) {
        this.record = found;
        if (found.running) {
          // 上次没有正常结束：PANG 被系统停掉了。最后一笔就是还活着的最后时刻。
          this.record.running = false;
          this.record.end = 'PANG 被停掉，最后一笔在第 ' + spell(found.lastAt - found.startedAt) + (this.exit ? '；系统说：' + this.exit : '');
          await this.save();
        }
      }
    } catch (_) { this.saved = false; }
    this.ready = true; this.changed();
  }

  async start(): Promise<void> {
    if (!this.ready || this.record.running || this.starting) return;
    this.starting = true;
    const at = this.now();
    this.record = emptyRecord();
    this.record.startedAt = at; this.record.lastAt = at;
    this.changed();
    let mode: KeepMode = 'none';
    try { mode = await this.keep.start(what => { this.note(what); }); }
    catch (error) { this.note('申请后台运行出错：' + String((error as Error).message || '').slice(0, 80)); }
    this.starting = false;
    this.record.mode = mode;
    // 申请可能弹窗等人点，计时从这里才开始算。
    this.record.startedAt = this.now(); this.record.lastAt = this.record.startedAt;
    this.record.events = this.record.events.map(e => ({ at: 0, what: e.what }));
    this.record.running = true;
    this.ticker.start(() => { this.tick(); });
    await this.save(); this.changed();
  }

  private tick(): void {
    if (!this.record.running) return;
    this.measure(); this.record.ticks++;
    if (this.record.ticks % LINK_EVERY === 0) void this.checkLink();
    if (this.record.ticks % SAVE_EVERY === 0) {
      this.keep.progress(Math.min(TRIAL_SECONDS, Math.round((this.record.lastAt - this.record.startedAt) / 1000)), TRIAL_SECONDS);
      void this.save();
    }
    if (this.record.lastAt - this.record.startedAt >= TRIAL_SECONDS * 1000) { void this.stop('记满 25 分钟，自己结束'); return; }
    this.changed();
  }
  /** 从上一笔到现在这一段，算在这段时间所处的状态上。 */
  private measure(): void {
    const at = this.now(), gap = at - this.record.lastAt, where = this.where();
    this.record.lastAt = at;
    if (gap < 0) { this.note('手机时间被往回调过'); return; }
    this.record.seconds[where] += gap / 1000;
    this.record.gaps[where] = Math.max(this.record.gaps[where], gap);
    if (gap >= LATE_MS) this.note(WHERE_NAME[where] + '时停了 ' + spell(gap));
  }
  private async checkLink(): Promise<void> {
    if (this.checking) return;
    this.checking = true;
    try {
      const alive = await this.link();
      if (!this.record.running || alive === null) return;
      if (alive) this.record.linkOk++;
      else if (this.record.linkBad++ === 0) this.note('和手机的连接断了');
    } finally { this.checking = false; }
  }

  setForeground(value: boolean): void {
    if (value === this.foreground) return;
    if (this.record.running) this.measure();
    this.foreground = value;
    if (this.record.running) { this.note(value ? '回到前台' : '离开前台'); void this.save(); }
    this.changed();
  }
  setLocked(value: boolean): void {
    if (value === this.locked) return;
    if (this.record.running) this.measure();
    this.locked = value;
    if (this.record.running) { this.note(value ? '屏幕熄灭' : '屏幕亮起'); void this.save(); }
    this.changed();
  }
  /** 系统收回了后台运行：记下原话，计时照走，好看清之后还能活多久。 */
  revoked(what: string): void {
    if (!this.record.running && !this.starting) return;
    this.note(what); void this.save(); this.changed();
  }
  private note(what: string): void {
    const at = Math.max(0, Math.round((this.now() - this.record.startedAt) / 1000));
    if (this.record.events.length < MAX_EVENTS) this.record.events.push({ at, what });
  }

  async stop(why: string = '你点了结束'): Promise<void> {
    if (!this.record.running) return;
    this.measure();
    this.record.running = false; this.record.end = why;
    this.ticker.stop(); this.changed();
    try { await this.keep.stop(); } catch (_) { this.note('后台任务没有正常收尾'); }
    await this.save(); this.changed();
  }
  private save(): Promise<void> {
    const raw = JSON.stringify(this.record);
    this.writing = this.writing.then(() => this.store.write(raw)).then(() => { this.saved = true; }, () => { this.saved = false; });
    return this.writing;
  }

  report(): string[] {
    const r = this.record;
    if (r.startedAt === 0) return ['后台：没试'];
    const lines = ['后台：' + MODE_NAME[r.mode] + '，共 ' + spell(r.lastAt - r.startedAt) + '，记了 ' + r.ticks + ' 笔'];
    for (const w of WHERE) if (r.seconds[w] > 0) lines.push(WHERE_NAME[w] + '：' + spell(r.seconds[w] * 1000) + '，最长断了 ' + spell(r.gaps[w]));
    lines.push('连接检查：通 ' + r.linkOk + ' 次，不通 ' + r.linkBad + ' 次');
    lines.push('结束：' + (r.running ? '还在记' : r.end || '没有记录'));
    if (!this.saved) lines.push('记录没存上');
    for (const e of r.events) lines.push('  ' + spell(e.at * 1000) + ' ' + e.what);
    return lines;
  }
}
