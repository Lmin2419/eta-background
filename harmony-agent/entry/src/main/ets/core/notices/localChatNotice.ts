// 随身助手原创代码：仅本应用当前可见聊天的状态提示。
// 不接旧任务通知、快捷操作、后台调度，不向系统传入会话标识或内容。

export type LocalNoticePhase = 'preparing' | 'organizing' | 'replying' | 'stopping';
export type LocalNoticeStatus = 'off' | 'checking' | 'request-accepted' | 'disabled' |
  'dismissed' | 'failed' | 'cleanup-failed';

export interface NoticeActivity {
  id: string;
  conversationId: string;
  phase: string;
  active: boolean;
}

/** The platform binds one exclusively owned ID; no content, IDs or actions cross this port.
 * A true active result is OS registration, not evidence of on-screen visibility.
 * Update must never create a new card after a user dismissal.
 */
export interface LocalNoticePort {
  enabled(): Promise<boolean>;
  active(): Promise<boolean>;
  publish(phase: LocalNoticePhase, updateOnly: boolean): Promise<void>;
  cancel(): Promise<void>;
}

export function localNoticePhase(phase: string): LocalNoticePhase {
  switch (phase) {
    case '正在准备': return 'preparing';
    case '正在整理上下文': return 'organizing';
    case '正在停止…': return 'stopping';
    default: return 'replying';
  }
}

/** A new explicit enable is required for each visible run; never resume automatically. */
export class LocalChatNotice {
  status: LocalNoticeStatus = 'off';
  private runId = '';
  private conversationId = '';
  private desired: LocalNoticePhase | undefined;
  private sent: LocalNoticePhase | undefined;
  private attempted = false;
  private busy = false;
  private generation = 0;

  constructor(private port: LocalNoticePort, private changed: () => void = () => {}) {}

  enable(activity: NoticeActivity | undefined, visible: boolean): boolean {
    // No opt-in while hidden, after settlement, or while prior cleanup is unconfirmed.
    if (!visible || !activity?.active || !activity.id || !activity.conversationId ||
      this.runId || this.busy || this.attempted) return false;
    this.runId = activity.id;
    this.conversationId = activity.conversationId;
    this.desired = localNoticePhase(activity.phase);
    this.sent = undefined;
    this.generation++;
    this.setStatus('checking');
    void this.pump();
    return true;
  }

  observe(activity: NoticeActivity | undefined, visible: boolean): void {
    if (!this.runId) return;
    if (!visible || !activity?.active || activity.id !== this.runId ||
      activity.conversationId !== this.conversationId) {
      this.disable();
      return;
    }
    // Fixed enum only. A stream update or changed secret text cannot publish.
    this.desired = localNoticePhase(activity.phase);
    void this.pump();
  }

  disable(): void {
    if (!this.runId) return;
    this.runId = '';
    this.conversationId = '';
    this.desired = undefined;
    this.generation++;
    this.setStatus('off');
    void this.pump();
  }

  private setStatus(status: LocalNoticeStatus): void {
    if (status === this.status) return;
    this.status = status;
    this.changed();
  }

  private current(generation: number): boolean {
    return !!this.runId && this.generation === generation;
  }

  private closeWith(status: LocalNoticeStatus): void {
    this.runId = '';
    this.conversationId = '';
    this.desired = undefined;
    this.generation++;
    this.setStatus(status);
  }

  private async pump(): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    try {
      while (this.runId && this.desired && this.desired !== this.sent) {
        const generation = this.generation;
        if (!await this.port.enabled()) {
          if (this.current(generation)) this.closeWith('disabled');
          break;
        }
        if (!this.current(generation)) break;
        if (this.attempted && !await this.port.active()) {
          if (this.current(generation)) this.closeWith('dismissed');
          break;
        }
        if (!this.current(generation)) break;
        const phase = this.desired;
        const updateOnly = this.attempted;
        this.attempted = true; // Even a rejected API request may have partially succeeded.
        await this.port.publish(phase, updateOnly);
        if (!this.current(generation)) break;
        this.sent = phase;
        this.setStatus('request-accepted');
      }
    } catch (_) {
      if (this.runId) this.closeWith('failed');
      // Do not retry the publication. A partially registered card is cleaned below.
    } finally {
      if (!this.runId && this.attempted) {
        try { await this.port.cancel(); this.attempted = false; }
        catch (_) { this.setStatus('cleanup-failed'); }
      }
      this.busy = false;
      // No timers, retry loops or restoration hooks. A later explicit enable is
      // allowed only after successful cleanup, and always needs a live run.
    }
  }
}
