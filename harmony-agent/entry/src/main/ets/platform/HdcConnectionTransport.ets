// 随身助手原创代码（D0b3）：把原生 HDC 客户端包装成 D0b1 的 HdcTransport。
// 原生库加载失败时绝不抛出：所有调用前检查模块与方法是否存在。
import { fileIo as fs } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import nativeHdc from 'libagent_hdc.so';
import { HdcConnectionSnapshot, HdcConnectOutcome, HdcTransport, HdcTransportEvent, validateHdcTarget } from '../core/eta/device/hdcConnection';
import { PhoneOpsTransport } from '../core/eta/device/phoneOpsController';
import { TrustAnswer, connectAccepted, trustAnswer } from '../core/trial/hdcAnswers';

interface NativeHdcModule {
  start(path: string): Promise<void>;
  command(command: string, target: string, timeoutMs: number): Promise<string>;
  cancel(): void;
}

const nativeModule = nativeHdc as NativeHdcModule | undefined;
let startPromise: Promise<void> | undefined = undefined;

export function nativeHdcAvailable(): boolean {
  return (
    nativeModule !== undefined &&
    nativeModule !== null &&
    typeof nativeModule.start === 'function' &&
    typeof nativeModule.command === 'function' &&
    typeof nativeModule.cancel === 'function'
  );
}

/** The loaded native module; callers check nativeHdcAvailable() first, and errors are caught by the caller. */
function native(): NativeHdcModule {
  if (!nativeHdcAvailable() || nativeModule === undefined) throw new Error('native module unavailable');
  return nativeModule;
}

const CONNECT_TIMEOUT_MS = 20000;
const SHELL_TIMEOUT_MS = 15000;
const TRUST_WAIT_MS = 60000;

/** 整个应用只有一个连接服务，谁先用谁启动。 */
/** 原生库不会自己建文件夹；文件夹不在时它永远起不来，而且一个进程里只能起一次。 */
async function startIn(path: string): Promise<void> {
  if (!fs.accessSync(path)) fs.mkdirSync(path, true);
  await native().start(path);
}
export function startHdc(context: common.UIAbilityContext): Promise<void> {
  if (startPromise === undefined) {
    startPromise = startIn(context.filesDir + '/hdc').catch((error: Object) => {
      startPromise = undefined;
      console.error('[phoneOps] start error: ' + String(error));
      throw error as Error;
    });
  }
  return startPromise;
}
export function hdcCommand(command: string, target: string, timeoutMs: number): Promise<string> {
  return native().command(command, target, timeoutMs);
}

/** 连接结果分类：HDC 的错误是以文本返回的，不抛异常。 */
export function classifyHdcFailure(output: string): HdcConnectOutcome {
  const line = (output.split('\n')[0] ?? '').trim().slice(0, 120);
  const lower = line.toLowerCase();
  console.error('[phoneOps] hdc status: ' + line);
  if (lower.includes('unauthorized')) return 'authorizing';
  if (lower.includes('refused') || lower.includes('connect failed') || lower.includes('not found')) return 'refused';
  if (lower.includes('timeout')) return 'timeout';
  return 'unknown';
}

export class HdcConnectionTransport implements PhoneOpsTransport {
  readonly nativeAvailable: boolean = nativeHdcAvailable();
  identity = '';
  uitestReady = false;
  target = '';
  private listener: ((event: HdcTransportEvent) => void) | null = null;
  private shellSequence = 0;

  private readonly context: common.UIAbilityContext;

  constructor(context: common.UIAbilityContext) {
    this.context = context;
  }

  async connect(target: string, attempt: number): Promise<HdcConnectOutcome> {
    if (!nativeHdcAvailable()) {
      console.error('[phoneOps] native module unavailable');
      return 'protocol';
    }
    try {
      await this.ensureStarted();
      const valid = validateHdcTarget(target);
      if (valid === null) return 'refused';
      const connected = await native().command('tconn ' + valid, '', CONNECT_TIMEOUT_MS);
      if (!connectAccepted(connected)) return classifyHdcFailure(connected);
      this.target = valid;
      const trust = await this.waitForTrust(attempt);
      if (trust === 'denied' || trust === 'waiting') { this.target = ''; return 'unauthorized'; }
      if (trust === 'lost') { const said = this.identity; this.target = ''; return classifyHdcFailure(said); }
      const help = await this.shell('uitest help');
      this.uitestReady = help.includes('dumpLayout') && help.includes('uiInput');
      if (!this.uitestReady) return 'protocol';
      this.emit({ attempt: attempt, kind: 'connected' });
      return 'connected';
    } catch (error) {
      console.error('[phoneOps] hdc error: ' + String(error));
      return 'unknown';
    }
  }

  /** 手机弹出授权时等用户点，最多 60 秒；断开或重新连接会把 target 换掉，等待随即结束。 */
  private async waitForTrust(attempt: number): Promise<TrustAnswer> {
    const target = this.target;
    const deadline = Date.now() + TRUST_WAIT_MS;
    while (this.target === target) {
      this.identity = await native().command('shell id', target, SHELL_TIMEOUT_MS);
      const answer = trustAnswer(this.identity);
      if (answer !== 'waiting') return answer;
      if (Date.now() >= deadline) return 'waiting';
      this.emit({ attempt: attempt, kind: 'authorizing' });
      await new Promise<void>((resolve) => { setTimeout(resolve, 1500); });
    }
    return 'lost';
  }

  async close(): Promise<void> {
    this.target = '';
    if (!nativeHdcAvailable()) return;
    try {
      native().cancel();
    } catch (error) {
      console.error('[phoneOps] close error: ' + String(error));
    }
  }

  onEvent(listener: (event: HdcTransportEvent) => void): () => void {
    this.listener = listener;
    return () => { this.listener = null; };
  }

  snapshotProbe(): HdcConnectionSnapshot {
    return { state: 'connected', reason: null, attempt: 0, target: this.target };
  }

  /** 与 HarmonyDevice.shell 相同的写法：sh -c 包一层并带退出码标记。 */
  private async shell(command: string, timeoutMs: number = SHELL_TIMEOUT_MS): Promise<string> {
    if (this.target === '') throw new Error('not connected');
    const marker = '__HARMONY_AGENT_EXIT_' + String(++this.shellSequence) + '__';
    const wrapped = '(\n' + command + '\n)\nagent_rc=$?\nprintf "\\n' + marker + '%s\\n" "$agent_rc"';
    const output = await native().command('shell sh -c ' + quote(wrapped), this.target, timeoutMs);
    const at = output.lastIndexOf(marker);
    if (at < 0) return output;
    const code = Number(output.slice(at + marker.length).trim());
    if (code !== 0) throw new Error('shell exit ' + String(code));
    return output.slice(0, at);
  }

  /** 只读取控件数量：dumpLayout 写到设备文件，再 cat 回来，原文不落到界面。 */
  async dumpLayout(): Promise<string> {
    const path = '/data/local/tmp/agent_phone_ops_layout.json';
    return this.shell('uitest dumpLayout -p ' + path + ' >/dev/null && cat ' + path + '; rm -f ' + path, 20000);
  }

  private ensureStarted(): Promise<void> { return startHdc(this.context); }

  private emit(event: HdcTransportEvent): void { this.listener?.(event); }
}

export function quote(value: string): string {
  return "'" + value.replace(/'/g, "'\\''") + "'";
}
