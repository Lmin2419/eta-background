// 随身助手原创代码：PANG 40 号本应用试验页的平台适配；不启动旧运行时或后台服务。
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { notificationManager } from '@kit.NotificationKit';
import { PangProbeController, ProbeNotification, ProbeSampler, ProbeStorage } from '../../core/probe/pangProbe';

class PreferenceProbeStorage implements ProbeStorage {
  private context: common.UIAbilityContext;
  constructor(context: common.UIAbilityContext) { this.context = context; }
  async read(): Promise<string> {
    const prefs = await preferences.getPreferences(this.context, { name: 'pang_local_probe' });
    const raw = await prefs.get('local_probe_v1', '');
    return typeof raw === 'string' ? raw : 'invalid';
  }
  async write(raw: string): Promise<void> {
    const prefs = await preferences.getPreferences(this.context, { name: 'pang_local_probe' });
    await prefs.put('local_probe_v1', raw);
    await prefs.flush();
  }
}

class PreviewProbeStorage implements ProbeStorage {
  private raw: string = '';
  async read(): Promise<string> { return this.raw; }
  async write(raw: string): Promise<void> { this.raw = raw; }
}

class ProcessProbeSampler implements ProbeSampler {
  private timer: number = -1;
  start(observe: () => void): void {
    this.stop();
    this.timer = setInterval(observe, 1000);
  }
  stop(): void {
    if (this.timer >= 0) clearInterval(this.timer);
    this.timer = -1;
  }
}

/** Own-app lifecycle only. Construct the probe solely when the user opens its page. */
export class PangProbeRuntime {
  private static app: PangProbeController | undefined = undefined;
  private static preview: PangProbeController | undefined = undefined;
  private static appForeground: boolean | undefined = undefined;

  static get(context: common.UIAbilityContext, preview: boolean): PangProbeController {
    if (preview) {
      if (!PangProbeRuntime.preview) {
        PangProbeRuntime.preview = new PangProbeController(new PreviewProbeStorage(), new ProcessProbeSampler(), Date.now, 'preview');
        // Explicitly labelled preview fixture. Not an actual system foreground callback.
        PangProbeRuntime.preview.setForeground(true);
      }
      return PangProbeRuntime.preview;
    }
    if (!PangProbeRuntime.app) {
      PangProbeRuntime.app = new PangProbeController(new PreferenceProbeStorage(context), new ProcessProbeSampler());
      const visible = PangProbeRuntime.appForeground;
      if (visible !== undefined) PangProbeRuntime.app.setForeground(visible);
    }
    return PangProbeRuntime.app;
  }

  /** EntryAbility calls this from actual own-app callbacks; no probe is constructed here. */
  static foreground(visible: boolean): void {
    PangProbeRuntime.appForeground = visible;
    const probe = PangProbeRuntime.app;
    if (!probe) return;
    probe.setForeground(visible);
    if (!visible) void probe.flush();
  }

  /** No permission request, no ongoing notification, no navigation agent, no background job. */
  static async testNotification(context: common.UIAbilityContext, preview: boolean, stillVisible: () => boolean): Promise<ProbeNotification> {
    if (preview || !stillVisible()) return 'unavailable';
    try {
      if (!await notificationManager.isNotificationEnabled()) return 'disabled';
      if (!stillVisible()) return 'unavailable';
      // The existing task ledger caps IDs at 200,000,000. This ID is reserved exclusively
      // for this one user-triggered, dismissible probe test notification.
      await notificationManager.publish({
        id: 240000040,
        notificationSlotType: notificationManager.SlotType.CONTENT_INFORMATION,
        content: {
          notificationContentType: notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
          normal: {
            title: context.resourceManager.getStringSync($r('app.string.pang_probe_notice_title').id),
            text: context.resourceManager.getStringSync($r('app.string.pang_probe_notice_text').id),
          },
        },
        isOngoing: false,
        tapDismissed: true,
      });
      // API acceptance is not proof the notification was visible on the user's device.
      return 'request-accepted';
    } catch (_) { return 'failed'; }
  }
}
