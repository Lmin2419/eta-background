// PANG 原创代码（40 号工单第 1 步）：试一试页接到手机上的部分。
// 后台任务用 dataTransfer：计时期间一直在和手机的调试服务来回通信，通知里的进度就是真实的已用时间。
// 不碰定位、不放音乐；系统收回就记下来，不重新申请。
import { AbilityConstant, bundleManager, common, wantAgent } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { backgroundTaskManager } from '@kit.BackgroundTasksKit';
import { BusinessError, commonEventManager } from '@kit.BasicServicesKit';
import { notificationManager } from '@kit.NotificationKit';
import { BackgroundTrial, KeepAlive, KeepMode, RecordStore, Ticker } from '../core/trial/backgroundTrial';
import { FakeTrialPhone } from '../core/trial/fakeTrialPhone';
import { PhoneTrial, ShellAnswer, TrialChannel } from '../core/trial/phoneTrial';
import { hdcCommand, nativeHdcAvailable, quote, startHdc } from './HdcConnectionTransport';

function said(error: Object): string {
  const e = error as BusinessError;
  return (e.code ? '错误码 ' + String(e.code) + '，' : '') + String(e.message || '没有说明').slice(0, 200);
}

class HdcTrialChannel implements TrialChannel {
  readonly available: boolean = nativeHdcAvailable();
  private context: common.UIAbilityContext;
  private sequence: number = 0;
  constructor(context: common.UIAbilityContext) { this.context = context; }
  async link(target: string): Promise<string> {
    await startHdc(this.context);
    return hdcCommand('tconn ' + target, '', 20000);
  }
  async unlink(target: string): Promise<void> { await hdcCommand('tconn ' + target + ' -remove', '', 5000); }
  identity(target: string): Promise<string> { return hdcCommand('shell id', target, 15000); }
  async shell(target: string, command: string, timeoutMs: number): Promise<ShellAnswer> {
    const marker = '__PANG_TRIAL_' + String(++this.sequence) + '__';
    const wrapped = '(\n' + command + '\n)\npang_rc=$?\nprintf "\\n' + marker + '%s\\n" "$pang_rc"';
    const output = await hdcCommand('shell sh -c ' + quote(wrapped), target, timeoutMs);
    const at = output.lastIndexOf('\n' + marker);
    // 没有收尾标记，说明命令没跑完或根本没送到，不能当成成功。
    if (at < 0) throw new Error('连接中断：' + output.slice(0, 80));
    const answer: ShellAnswer = { code: Number(output.slice(at + marker.length + 1).trim()), text: output.slice(0, at) };
    return answer;
  }
}

class PreferenceStore implements RecordStore {
  private context: common.UIAbilityContext;
  constructor(context: common.UIAbilityContext) { this.context = context; }
  async read(): Promise<string> {
    const raw = await (await preferences.getPreferences(this.context, { name: 'pang_trial' })).get('background', '');
    return typeof raw === 'string' ? raw : '';
  }
  async write(raw: string): Promise<void> {
    const file = await preferences.getPreferences(this.context, { name: 'pang_trial' });
    await file.put('background', raw);
    await file.flush();
  }
}

class SecondTicker implements Ticker {
  private timer: number = -1;
  start(tick: () => void): void { this.stop(); this.timer = setInterval(tick, 1000); }
  stop(): void { if (this.timer >= 0) { clearInterval(this.timer); this.timer = -1; } }
}

class TransferKeepAlive implements KeepAlive {
  private context: common.UIAbilityContext;
  private revoked: (what: string) => void;
  private notificationId: number = -1;
  private shortId: number = -1;
  private listening: boolean = false;
  private closing: boolean = false;
  private progressFailed: boolean = false;
  constructor(context: common.UIAbilityContext, revoked: (what: string) => void) { this.context = context; this.revoked = revoked; }

  private onCancel = (info: backgroundTaskManager.ContinuousTaskCancelInfo): void => {
    if (!this.closing) { this.notificationId = -1; this.revoked('系统收回了长时任务，原因 ' + String(info.reason)); }
  };
  private onSuspend = (info: backgroundTaskManager.ContinuousTaskSuspendInfo): void => {
    if (!this.closing) this.revoked('系统暂停了长时任务，原因 ' + String(info.suspendReason));
  };
  private onActive = (): void => { if (!this.closing) this.revoked('系统恢复了长时任务'); };

  async start(say: (what: string) => void): Promise<KeepMode> {
    this.closing = false; this.progressFailed = false;
    try {
      if (!await notificationManager.isNotificationEnabled()) await notificationManager.requestEnableNotification(this.context);
    } catch (error) { say('通知没有允许：' + said(error as Object)); }
    try {
      const own = bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT);
      const agent = await wantAgent.getWantAgent({
        wants: [{ bundleName: own.name, abilityName: 'EntryAbility' }], actionType: wantAgent.OperationType.START_ABILITY,
        requestCode: 40, actionFlags: [wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG],
      });
      this.listen();
      const task = await backgroundTaskManager.startBackgroundRunning(this.context, ['dataTransfer'], agent);
      this.notificationId = task.notificationId;
      say('系统答应了长时任务');
      return 'continuous';
    } catch (error) {
      say('没申请到长时任务：' + said(error as Object));
      this.unlisten();
    }
    return this.short(say);
  }
  private short(say: (what: string) => void): KeepMode {
    try {
      const delay = backgroundTaskManager.requestSuspendDelay('试一试：连接和点按', (): void => {
        this.shortId = -1;
        if (!this.closing) this.revoked('短时任务时间快到了');
      });
      this.shortId = delay.requestId;
      say('退回短时任务，系统给了 ' + String(Math.round(delay.actualDelayTime / 1000)) + ' 秒');
      return 'short';
    } catch (error) { say('短时任务也没申请到：' + said(error as Object)); return 'none'; }
  }
  private listen(): void {
    if (this.listening) return;
    backgroundTaskManager.on('continuousTaskCancel', this.onCancel); this.listening = true;
    try {
      backgroundTaskManager.on('continuousTaskSuspend', this.onSuspend);
      backgroundTaskManager.on('continuousTaskActive', this.onActive);
    } catch (error) { console.error('[trial] suspend listener: ' + said(error as Object)); }
  }
  private unlisten(): void {
    if (!this.listening) return;
    this.listening = false;
    try { backgroundTaskManager.off('continuousTaskCancel', this.onCancel); } catch (_) {}
    try { backgroundTaskManager.off('continuousTaskSuspend', this.onSuspend); } catch (_) {}
    try { backgroundTaskManager.off('continuousTaskActive', this.onActive); } catch (_) {}
  }
  progress(done: number, total: number): void {
    if (this.notificationId < 0) return;
    const data: Record<string, Object> = { 'title': 'PANG 试一试', 'fileName': '后台计时', 'progressValue': Math.floor(done * 100 / total) };
    notificationManager.publish({
      id: this.notificationId,
      notificationSlotType: notificationManager.SlotType.LIVE_VIEW,
      template: { name: 'downloadTemplate', data: data },
      content: {
        notificationContentType: notificationManager.ContentType.NOTIFICATION_CONTENT_SYSTEM_LIVE_VIEW,
        systemLiveView: { typeCode: 8, title: 'PANG 试一试', text: '后台计时 ' + String(Math.floor(done / 60)) + ' 分钟' },
      },
    }).catch((error: Object): void => {
      if (!this.progressFailed && !this.closing) { this.progressFailed = true; this.revoked('进度没更新上：' + said(error)); }
    });
  }
  async stop(): Promise<void> {
    this.closing = true; this.unlisten();
    const task = this.notificationId, short = this.shortId;
    this.notificationId = -1; this.shortId = -1;
    if (short >= 0) { try { backgroundTaskManager.cancelSuspendDelay(short); } catch (_) {} }
    if (task >= 0) await backgroundTaskManager.stopBackgroundRunning(this.context);
  }
}

/** 预览里没有后台任务，如实说没有。 */
class NoKeepAlive implements KeepAlive {
  async start(say: (what: string) => void): Promise<KeepMode> { say('预览里没有后台任务'); return 'none'; }
  progress(_done: number, _total: number): void {}
  async stop(): Promise<void> {}
}
class MemoryStore implements RecordStore {
  private raw: string = '';
  async read(): Promise<string> { return this.raw; }
  async write(raw: string): Promise<void> { this.raw = raw; }
}

/** 离开页面也要接着记，所以不跟着页面走；打开过「试一试」才会有。 */
export class TrialPlatform {
  private static current: TrialPlatform | undefined = undefined;
  private static exit: string = '';
  private static visible: boolean = true;
  readonly phone: PhoneTrial;
  readonly background: BackgroundTrial;
  private listeners: Array<() => void> = [];
  private operateDelay: number = -1;
  /** 要一直留着，不然会被回收，就收不到锁屏了。 */
  private screenEvents: commonEventManager.CommonEventSubscriber | undefined = undefined;
  private preview: boolean;

  private constructor(context: common.UIAbilityContext, preview: boolean) {
    this.preview = preview;
    const changed = (): void => { this.listeners.slice().forEach((listener: () => void): void => listener()); };
    const channel: TrialChannel = preview ? new FakeTrialPhone() : new HdcTrialChannel(context);
    this.phone = new PhoneTrial(channel, changed);
    this.background = new BackgroundTrial(preview ? new MemoryStore() : new PreferenceStore(context),
      preview ? new NoKeepAlive() : new TransferKeepAlive(context, (what: string): void => { this.background.revoked(what); }),
      new SecondTicker(), (): Promise<boolean | null> => this.phone.heartbeat(), changed);
    this.background.lastExit(TrialPlatform.exit);
    this.background.setForeground(TrialPlatform.visible);
    if (!preview) this.watchScreen();
    void this.background.load();
  }
  static get(context: common.UIAbilityContext, preview: boolean): TrialPlatform {
    if (TrialPlatform.current === undefined) TrialPlatform.current = new TrialPlatform(context, preview);
    return TrialPlatform.current;
  }
  static launched(launch: AbilityConstant.LaunchParam): void {
    if (launch.lastExitReason === undefined || launch.lastExitReason === AbilityConstant.LastExitReason.UNKNOWN) return;
    TrialPlatform.exit = '退出原因 ' + String(launch.lastExitReason) + (launch.lastExitMessage ? '，' + launch.lastExitMessage.slice(0, 100) : '');
  }
  static foreground(visible: boolean): void {
    TrialPlatform.visible = visible;
    TrialPlatform.current?.background.setForeground(visible);
  }
  subscribe(listener: () => void): () => void {
    this.listeners.push(listener);
    return (): void => { this.listeners = this.listeners.filter((item: () => void): boolean => item !== listener); };
  }
  /** 操作时 PANG 自己会退到后台，先向系统要一段短时任务，做完就还。 */
  async operate(): Promise<void> {
    if (!this.preview && this.operateDelay < 0) {
      try {
        this.operateDelay = backgroundTaskManager.requestSuspendDelay('试一试：打开设置再返回', (): void => { this.operateDelay = -1; }).requestId;
      } catch (error) { console.error('[trial] short task: ' + said(error as Object)); }
    }
    try { await this.phone.operate(); } finally {
      const id = this.operateDelay; this.operateDelay = -1;
      if (id >= 0) { try { backgroundTaskManager.cancelSuspendDelay(id); } catch (_) {} }
    }
  }
  private watchScreen(): void {
    try {
      const events: string[] = [commonEventManager.Support.COMMON_EVENT_SCREEN_OFF, commonEventManager.Support.COMMON_EVENT_SCREEN_ON];
      const subscriber = commonEventManager.createSubscriberSync({ events: events });
      this.screenEvents = subscriber;
      commonEventManager.subscribe(subscriber, (error: BusinessError, data: commonEventManager.CommonEventData): void => {
        if (!error) this.background.setLocked(data.event === commonEventManager.Support.COMMON_EVENT_SCREEN_OFF);
      });
    } catch (error) { console.error('[trial] screen events: ' + said(error as Object)); }
  }
}
