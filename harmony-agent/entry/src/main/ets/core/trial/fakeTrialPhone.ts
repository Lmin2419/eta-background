// PANG 原创代码（40 号工单第 1 步）：假手机，只给预览入口和单测用。
import { ShellAnswer, TrialChannel } from './phoneTrial';

const SETTINGS = 'com.huawei.hmos.settings';
const SELF = 'com.example.harmonyagent';
const ROW = 100;
const VISIBLE = 5;

export class FakeTrialPhone implements TrialChannel {
  readonly available: boolean = true;
  refuse: string[] = [];
  trustAfterMs = 0;
  deny = false;
  deafTap = false;
  dropAt = '';
  rows: string[] = ['无线网络', '显示和亮度', '电池'];
  front = SELF;
  taps = 0;
  linked: string[] = [];
  files: string[] = [];
  private inside = '';
  private offset = 0;
  private elapsed = 0;

  wait(ms: number): void { this.elapsed += ms; }
  async link(target: string): Promise<string> {
    if (this.refuse.some(host => target.startsWith(host))) return '[Fail]Connect failed';
    this.linked.push(target);
    return 'Connect OK';
  }
  async unlink(target: string): Promise<void> { this.linked = this.linked.filter(t => t !== target); }
  async identity(_target: string): Promise<string> {
    if (this.deny) return '[Fail][E000003]:The device unauthorized.';
    return this.elapsed >= this.trustAfterMs ? 'uid=2000(shell)' : '[Fail][E000002]:The device unauthorized.';
  }
  async shell(target: string, command: string, _timeoutMs: number): Promise<ShellAnswer> {
    if (!this.linked.includes(target)) throw new Error('not connected');
    if (this.dropAt !== '' && command.includes(this.dropAt)) { this.linked = []; throw new Error('HDC_DISCONNECTED ' + target); }
    if (command === 'true') return { code: 0, text: '' };
    if (command.includes('dumpLayout')) return { code: 0, text: this.page() };
    if (command.includes('snapshot_display')) return { code: 0, text: '204800\n' };
    if (command === 'bm dump -n ' + SETTINGS) return { code: 0, text: SETTINGS + ':\n{"hapModuleInfos":[{"mainAbility":"' + SETTINGS + '.MainAbility"}]}' };
    if (command.startsWith('aa start -b ')) { this.front = command.split(' ')[3]; return { code: 0, text: 'start ability successfully.' }; }
    if (command.includes('uiInput click')) return this.tap(Number(command.split(' ')[4]));
    if (command.includes('uiInput swipe')) { this.offset = Math.max(0, Math.min(this.rows.length - VISIBLE, this.offset + 3)); return { code: 0, text: 'No Error' }; }
    if (command.includes('keyEvent Back')) { this.inside = ''; return { code: 0, text: 'No Error' }; }
    return { code: 1, text: 'inaccessible or not found' };
  }
  private tap(y: number): ShellAnswer {
    this.taps++;
    if (!this.deafTap && this.front === SETTINGS) this.inside = this.rows[this.offset + Math.floor((y - ROW) / ROW)] || '';
    return { code: 0, text: 'No Error' };
  }
  private page(): string {
    const shown = this.front !== SETTINGS ? ['PANG'] : this.inside !== '' ? [this.inside, '详情'] : this.rows.slice(this.offset, this.offset + VISIBLE);
    return JSON.stringify({ attributes: { bounds: '[0,0][400,700]' }, children: [
      { attributes: { bundleName: 'com.ohos.sceneboard', bounds: '[0,0][400,40]', text: '10:00' } },
      { attributes: { bundleName: this.front, bounds: '[0,0][400,700]' },
        children: shown.map((text, i) => ({ attributes: { text, type: 'Text', bounds: '[0,' + (ROW + i * ROW) + '][400,' + (ROW * 2 + i * ROW - 10) + ']' } })) }] });
  }
}
