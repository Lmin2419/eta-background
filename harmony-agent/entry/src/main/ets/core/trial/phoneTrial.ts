// PANG 原创代码（40 号工单第 1 步）：连手机自己、看屏幕、点按，每一步都有前后对比。
// 命令和界面树的读法照 app/…/agent/device/harmony/HarmonyScreen.kt @ bc97071。
// 报告只有数字、步骤名和系统设置里的固定栏目名，不含屏幕文字、应用名单和地址。
import { connectAccepted, trustAnswer, withoutAddresses } from './hdcAnswers';

export interface ShellAnswer { code: number; text: string }

/** 平台层：真机是内置的 HDC 客户端，预览和单测是假手机。 */
export interface TrialChannel {
  readonly available: boolean;
  /** 发 `tconn 地址`，返回原文。 */
  link(target: string): Promise<string>;
  unlink(target: string): Promise<void>;
  /** 不经过退出码包装，直接执行 `id`，返回原文（没授权时是一段说明）。 */
  identity(target: string): Promise<string>;
  /** 命令没送到或连接断了要抛错；命令自己失败用 code 表示。 */
  shell(target: string, command: string, timeoutMs: number): Promise<ShellAnswer>;
}

export type TrialPhase = 'idle' | 'linking' | 'trust' | 'linked' | 'operating';
export type StepState = 'ok' | 'bad' | 'info';
export interface TrialStep { id: string; title: string; state: StepState; detail: string }

export interface PhoneTrialSnapshot {
  available: boolean;
  phase: TrialPhase;
  connected: boolean;
  links: TrialStep[];
  actions: TrialStep[];
}

interface TreeNode { text: string; bundle: string; left: number; top: number; right: number; bottom: number }
export interface ScreenTree { nodes: number; front: string; width: number; height: number; labels: TreeNode[]; mark: string }

const SELF_BUNDLE = 'com.example.harmonyagent';
const SYSTEM_UI = 'com.ohos.sceneboard';
export const SETTINGS_BUNDLES = ['com.huawei.hmos.settings', 'com.ohos.settings'];
/** 只点这些栏目：点进去只是看，不会改动任何设置。 */
const SAFE_ROWS = ['关于本机', '关于手机', '关于平板', '关于', '显示和亮度', '声音和振动', '声音', '存储', '电池',
  'About phone', 'About device', 'About', 'Display & brightness', 'Display', 'Storage', 'Battery'];
const LOCAL = '127.0.0.1';
const TRUST_WAIT_MS = 60000;
const LAYOUT_FILE = '/data/local/tmp/pang_trial_layout.json';
const SHOT_FILE = '/data/local/tmp/pang_trial_screen.jpeg';

function privateHost(host: string): boolean {
  const part = host.split('.').map(Number);
  if (part.length !== 4 || part.some(n => !Number.isInteger(n) || n < 0 || n > 255)) return false;
  return part[0] === 127 || part[0] === 10 || part[0] === 192 && part[1] === 168 || part[0] === 172 && part[1] >= 16 && part[1] <= 31;
}

/** 「43210」或「192.168.1.5:43210」。这条通道权限很高，只收本机和局域网地址。 */
export function parseTrialAddress(text: string): { host: string; port: number } | null {
  const clean = text.trim().replace(/：/g, ':').replace(/\s/g, '');
  const match = /^(?:(\d{1,3}(?:\.\d{1,3}){3}):)?(\d{1,5})$/.exec(clean);
  if (!match) return null;
  const port = Number(match[2]), host = match[1] || '';
  if (port < 1 || port > 65535 || host !== '' && !privateHost(host)) return null;
  return { host, port };
}

/** 要试的地址，以及界面和报告里怎么称呼它们（不写出地址本身）。 */
export function trialTargets(given: { host: string; port: number }): { target: string; name: string }[] {
  const found: { target: string; name: string }[] = [];
  const add = (host: string, name: string): void => {
    const target = host + ':' + given.port;
    if (host !== '' && privateHost(host) && !found.some(f => f.target === target)) found.push({ target, name });
  };
  add(LOCAL, '本机地址');
  add(given.host, 'Wi-Fi 地址');
  return found;
}

/** 用同一个办法认「页面变没变」：控件的文字、位置和归属。只算出一个数，原文不留。 */
function markOf(parts: string[]): string {
  let hash = 2166136261;
  for (const part of parts) for (let i = 0; i < part.length; i++) hash = Math.imul(hash ^ part.charCodeAt(i), 16777619);
  return (hash >>> 0).toString(16);
}

export function readTree(raw: string): ScreenTree | null {
  const start = raw.indexOf('{');
  if (start < 0) return null;
  let root: Record<string, unknown>;
  try { root = JSON.parse(raw.slice(start)) as Record<string, unknown>; } catch (_) { return null; }
  const attributesOf = (node: Record<string, unknown>): Record<string, unknown> => (node.attributes || {}) as Record<string, unknown>;
  const childrenOf = (node: Record<string, unknown>): Record<string, unknown>[] =>
    Array.isArray(node.children) ? node.children as Record<string, unknown>[] : [];
  const bundleOf = (node: Record<string, unknown>): string => String(attributesOf(node).bundleName || '');
  const boundsOf = (node: Record<string, unknown>): number[] | null => {
    const n = /\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]/.exec(String(attributesOf(node).bounds || ''));
    return n ? n.slice(1).map(Number) : null;
  };
  const screen = boundsOf(root) || [0, 0, 0, 0];
  const stack: { node: Record<string, unknown>; bundle: string }[] = [];
  const windows = childrenOf(root);
  for (let i = windows.length - 1; i >= 0; i--) stack.push({ node: windows[i], bundle: bundleOf(root) });
  const labels: TreeNode[] = [], parts: string[] = [];
  let nodes = 0, focused = '';
  while (stack.length > 0 && nodes < 20000) {
    const top = stack.pop()!;
    const bundle = bundleOf(top.node) || top.bundle;
    const children = childrenOf(top.node);
    for (let i = children.length - 1; i >= 0; i--) stack.push({ node: children[i], bundle });
    const attributes = attributesOf(top.node), box = boundsOf(top.node);
    if (!box || String(attributes.visible) === 'false' || box[2] - box[0] <= 2 || box[3] - box[1] <= 2) continue;
    nodes++;
    if (focused === '' && String(attributes.focused) === 'true') focused = bundle;
    // 状态栏上的时间和电量一直在变，不能算「页面变了」。
    if (bundle === SYSTEM_UI) continue;
    const text = String(attributes.text || '').trim();
    parts.push(text + '|' + String(attributes.type || '') + '|' + box.join(','));
    if (text !== '') labels.push({ text, bundle, left: box[0], top: box[1], right: box[2], bottom: box[3] });
  }
  const front = windows.map(bundleOf).find(b => b !== '' && b !== SYSTEM_UI) || '';
  return { nodes, front: focused !== '' && focused !== SYSTEM_UI ? focused : front,
    width: screen[2] - screen[0], height: screen[3] - screen[1], labels, mark: markOf(parts) };
}

/** 设置首页上可以放心点的一栏。 */
export function safeRow(tree: ScreenTree, bundle: string): { text: string; x: number; y: number } | null {
  for (const name of SAFE_ROWS) {
    const row = tree.labels.find(l => l.bundle === bundle && l.text === name && l.top >= 0 && (tree.height <= 0 || l.bottom <= tree.height));
    if (row) return { text: name, x: Math.floor((row.left + row.right) / 2), y: Math.floor((row.top + row.bottom) / 2) };
  }
  return null;
}

/** `bm dump -n` 里的入口。 */
export function entryAbility(raw: string): string {
  const start = raw.indexOf('{');
  if (start < 0) return '';
  try {
    const info = JSON.parse(raw.slice(start)) as Record<string, unknown>;
    const modules = (Array.isArray(info.hapModuleInfos) ? info.hapModuleInfos : []) as Record<string, unknown>[];
    const main = String(info.entryModuleName || '');
    const sorted = [...modules].sort((a, b) => Number(b.moduleName === main || b.name === main) - Number(a.moduleName === main || a.name === main));
    for (const module of sorted) {
      const abilities = (Array.isArray(module.abilityInfos) ? module.abilityInfos : []) as Record<string, unknown>[];
      for (const name of [module.mainAbility, module.mainElementName, abilities[0]?.name]) {
        if (typeof name === 'string' && /^[A-Za-z_][\w.]*$/.test(name)) return name;
      }
    }
  } catch (_) { return ''; }
  return '';
}

/** 这些命令失败时也常常以 0 退出，只在文字里说；成功时说的是「No Error」。 */
export function commandWorked(answer: ShellAnswer): boolean {
  return answer.code === 0 && !/error|fail|usage|invalid/i.test(answer.text.replace(/no error/gi, ''));
}

function appName(bundle: string): string {
  if (bundle === '') return '没认出来';
  if (bundle === SELF_BUNDLE) return 'PANG';
  return SETTINGS_BUNDLES.includes(bundle) ? '系统设置' : '其他应用';
}

export class PhoneTrial {
  private phase: TrialPhase = 'idle';
  private target = '';
  private links: TrialStep[] = [];
  private actions: TrialStep[] = [];
  private round = 0;

  constructor(private channel: TrialChannel, private changed: () => void,
    private sleep: (ms: number) => Promise<void> = ms => new Promise<void>(resolve => setTimeout(resolve, ms)),
    private now: () => number = Date.now) {}

  snapshot(): PhoneTrialSnapshot {
    return { available: this.channel.available, phase: this.phase, connected: this.target !== '',
      links: this.links.map(s => ({ ...s })), actions: this.actions.map(s => ({ ...s })) };
  }
  get busy(): boolean { return this.phase === 'linking' || this.phase === 'trust' || this.phase === 'operating'; }

  /** 每个地址都试一遍并各说各的结果；最后留下第一个连上的。返回 false 表示地址写得不对。 */
  async connect(address: string): Promise<boolean> {
    const given = parseTrialAddress(address);
    if (given === null) return false;
    if (this.busy) return true;
    const round = ++this.round;
    this.links = []; this.target = ''; this.phase = 'linking'; this.changed();
    try {
      for (const item of trialTargets(given)) {
        if (round !== this.round) return true;
        const step: TrialStep = { id: 'link', title: item.name, state: 'info', detail: '正在连…' };
        this.links.push(step); this.phase = 'linking'; this.changed();
        const worked = await this.tryTarget(item.target, step, round);
        if (round !== this.round) return true;
        if (worked && this.target === '') this.target = item.target;
        else if (worked) await this.channel.unlink(item.target).catch(() => {});
        this.changed();
      }
    } finally {
      if (round === this.round) { this.phase = this.target === '' ? 'idle' : 'linked'; this.changed(); }
    }
    return true;
  }

  private async tryTarget(target: string, step: TrialStep, round: number): Promise<boolean> {
    try {
      const said = await this.channel.link(target);
      if (!connectAccepted(said)) { step.state = 'bad'; step.detail = '没连上：' + (withoutAddresses(said) || '没有回答'); return false; }
      const deadline = this.now() + TRUST_WAIT_MS;
      let asked = false;
      while (round === this.round) {
        const who = await this.channel.identity(target);
        const answer = trustAnswer(who);
        if (answer === 'trusted') { step.state = 'ok'; step.detail = asked ? '已连接（你点了允许）' : '已连接'; return true; }
        if (answer === 'denied') { step.state = 'bad'; step.detail = '手机上点了拒绝'; return false; }
        if (answer === 'lost') { step.state = 'bad'; step.detail = '连上后又断了：' + (withoutAddresses(who) || '没有回答'); return false; }
        asked = true;
        if (this.now() >= deadline) { step.state = 'bad'; step.detail = '等了 60 秒，没有等到允许'; return false; }
        step.detail = '请在手机弹窗上点「允许」'; this.phase = 'trust'; this.changed();
        await this.sleep(1500);
      }
      return false;
    } catch (error) {
      step.state = 'bad'; step.detail = '出错：' + withoutAddresses((error as Error).message || '没有说明'); return false;
    }
  }

  /** 后台计时时用它确认连接还在；没连着时返回 null。 */
  async heartbeat(): Promise<boolean | null> {
    if (this.target === '' || this.busy) return null;
    try { return (await this.channel.shell(this.target, 'true', 5000)).code === 0; } catch (_) { return false; }
  }

  /** 看一眼、截一张、打开设置、点一栏、返回、回到 PANG。哪一步不成就停在哪一步，最后总会试着回到 PANG。 */
  async operate(): Promise<void> {
    if (this.busy || this.target === '') return;
    const round = this.round;
    this.phase = 'operating'; this.actions = []; this.changed();
    let away = false;
    try {
      const first = await this.look();
      if (first === null || first.nodes === 0) { this.add('look', '读控件', 'bad', '没读到控件'); return; }
      this.add('look', '读控件', 'ok', first.nodes + ' 个，屏幕 ' + first.width + '×' + first.height + '，前台是 ' + appName(first.front));
      await this.shoot();

      const opened = await this.openSettings();
      if (opened === null) return;
      away = true;
      this.add('open', '打开系统设置', opened.front !== first.front ? 'ok' : 'bad', '前台：' + appName(first.front) + ' → ' + appName(opened.front));
      if (!SETTINGS_BUNDLES.includes(opened.front)) return;

      const found = await this.findRow(opened);
      if (found === null) { this.add('tap', '点一项', 'bad', '这一页没有可以放心点的栏目，没有点'); return; }
      const { x, y, text } = found.row;
      const tapped = await this.run('uitest uiInput click ' + x + ' ' + y);
      const inside = await this.settle(found.tree.mark);
      this.add('tap', '点「' + text + '」', tapped && inside !== null && inside.mark !== found.tree.mark ? 'ok' : 'bad', this.compare(tapped, found.tree, inside));
      if (inside === null || inside.mark === found.tree.mark) return;

      const backed = await this.run('uitest uiInput keyEvent Back');
      const outside = await this.settle(inside.mark);
      this.add('back', '返回', backed && outside !== null && outside.mark !== inside.mark ? 'ok' : 'bad', this.compare(backed, inside, outside));
    } catch (error) {
      this.add('stop', '中途断了', 'bad', withoutAddresses((error as Error).message || '没有说明'));
      if (round === this.round) this.target = '';
    } finally {
      if (away && this.target !== '') await this.comeHome().catch(() => { this.add('home', '回到 PANG', 'bad', '连接断了'); });
      this.phase = this.target === '' ? 'idle' : 'linked'; this.changed();
    }
  }

  private compare(sent: boolean, before: ScreenTree, after: ScreenTree | null): string {
    if (after === null) return '点完没读到画面';
    return (sent ? '' : '命令报错；') + '控件 ' + before.nodes + ' → ' + after.nodes + (before.mark === after.mark ? '，画面没变' : '，画面变了');
  }
  private add(id: string, title: string, state: StepState, detail: string): void {
    this.actions.push({ id, title, state, detail }); this.changed();
  }
  private async run(command: string): Promise<boolean> { return commandWorked(await this.channel.shell(this.target, command, 10000)); }
  private async look(): Promise<ScreenTree | null> {
    const answer = await this.channel.shell(this.target,
      'uitest dumpLayout -p ' + LAYOUT_FILE + ' >/dev/null 2>&1; cat ' + LAYOUT_FILE + ' 2>/dev/null; rm -f ' + LAYOUT_FILE, 15000);
    return readTree(answer.text);
  }
  /** 等画面变过来：最多看四次，免得把动画中间那一帧当成没反应。 */
  private async settle(before: string): Promise<ScreenTree | null> {
    let seen: ScreenTree | null = null;
    for (let i = 0; i < 4; i++) {
      await this.sleep(700);
      seen = await this.look();
      if (seen !== null && seen.mark !== before) return seen;
    }
    return seen;
  }
  /** 只要大小，图片不传出来、马上删掉。 */
  private async shoot(): Promise<void> {
    for (const command of ['snapshot_display -f ' + SHOT_FILE, 'uitest screenCap -p ' + SHOT_FILE]) {
      const answer = await this.channel.shell(this.target, command + ' >/dev/null 2>&1; wc -c < ' + SHOT_FILE + ' 2>/dev/null; rm -f ' + SHOT_FILE, 15000);
      const size = Number((/\d+/.exec(answer.text) || ['0'])[0]);
      if (size > 1000) { this.add('shot', '截图', 'ok', Math.round(size / 1024) + ' KB（只看大小，图片已删）'); return; }
    }
    this.add('shot', '截图', 'bad', '没截到');
  }
  private async openSettings(): Promise<ScreenTree | null> {
    for (const bundle of SETTINGS_BUNDLES) {
      const ability = entryAbility((await this.channel.shell(this.target, 'bm dump -n ' + bundle, 10000)).text);
      if (ability === '') continue;
      if (!await this.run('aa start -b ' + bundle + ' -a ' + ability)) { this.add('open', '打开系统设置', 'bad', '系统没有打开它'); return null; }
      let seen: ScreenTree | null = null;
      for (let i = 0; i < 5; i++) {
        await this.sleep(800);
        seen = await this.look();
        if (seen !== null && seen.front === bundle) return seen;
      }
      if (seen === null) this.add('open', '打开系统设置', 'bad', '打开后没读到画面');
      return seen;
    }
    this.add('open', '打开系统设置', 'bad', '没找到系统设置');
    return null;
  }
  private async findRow(first: ScreenTree): Promise<{ row: { text: string; x: number; y: number }; tree: ScreenTree } | null> {
    let tree = first;
    for (let i = 0; i < 4; i++) {
      const row = safeRow(tree, first.front);
      if (row !== null) return { row, tree };
      if (tree.width <= 0 || tree.height <= 0) return null;
      // 折叠屏展开时左边是目录，所以在左侧四分之一处往上滑。
      const x = Math.floor(tree.width / 4);
      if (!await this.run('uitest uiInput swipe ' + x + ' ' + Math.floor(tree.height * 0.75) + ' ' + x + ' ' + Math.floor(tree.height * 0.35) + ' 1200')) return null;
      const next = await this.settle(tree.mark);
      if (next === null || next.mark === tree.mark) return null;
      tree = next;
    }
    return null;
  }
  private async comeHome(): Promise<void> {
    const sent = await this.run('aa start -b ' + SELF_BUNDLE + ' -a EntryAbility');
    await this.sleep(900);
    const seen = await this.look();
    const home = seen !== null && seen.front === SELF_BUNDLE;
    this.add('home', '回到 PANG', home ? 'ok' : 'bad', home ? '前台是 PANG' : (sent ? '命令发了，' : '系统没有打开，') + '前台是 ' + appName(seen === null ? '' : seen.front));
  }

  report(): string[] {
    const mark = (s: StepState): string => s === 'ok' ? '成' : s === 'bad' ? '不成' : '没结果';
    const lines = ['连接库：' + (this.channel.available ? '已加载' : '没加载')];
    if (this.links.length === 0) lines.push('连手机自己：没试');
    for (const step of this.links) lines.push('连·' + step.title + '：' + mark(step.state) + '，' + step.detail);
    if (this.actions.length === 0) lines.push('看和点：没试');
    for (const step of this.actions) lines.push('点·' + step.title + '：' + mark(step.state) + '，' + step.detail);
    return lines;
  }
}
