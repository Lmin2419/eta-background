// 随身助手原创代码：当前本应用聊天的普通通知，不使用旧任务动作或后台机制。
import { common } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';
import { LocalNoticePhase, LocalNoticePort } from '../core/notices/localChatNotice';

/** Exclusively reserved above legacy task ledger 200M and separate from probe 240000040. */
const LOCAL_NOTICE_ID: number = 240000041;
export class PangLocalChatNotification implements LocalNoticePort {
  private context: common.UIAbilityContext;

  constructor(context: common.UIAbilityContext) { this.context = context; }

  enabled(): Promise<boolean> { return notificationManager.isNotificationEnabled(); }

  async active(): Promise<boolean> {
    const requests = await notificationManager.getActiveNotifications();
    return requests.some((request: notificationManager.NotificationRequest): boolean => request.id === LOCAL_NOTICE_ID);
  }

  private phaseText(phase: LocalNoticePhase): Resource {
    switch (phase) {
      case 'preparing': return $r('app.string.pang_local_notice_preparing');
      case 'organizing': return $r('app.string.pang_local_notice_organizing');
      case 'stopping': return $r('app.string.pang_local_notice_stopping');
      default: return $r('app.string.pang_local_notice_replying');
    }
  }

  async publish(phase: LocalNoticePhase, updateOnly: boolean): Promise<void> {
    // Only the fixed title and phase label; no message, model, user or activity identity.
    await notificationManager.publish({
      id: LOCAL_NOTICE_ID,
      notificationSlotType: notificationManager.SlotType.CONTENT_INFORMATION,
      content: {
        notificationContentType: notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
        normal: {
          title: this.context.resourceManager.getStringSync($r('app.string.pang_local_notice_title').id),
          text: this.context.resourceManager.getStringSync(this.phaseText(phase).id),
        },
      },
      updateOnly: updateOnly,
      isOngoing: false,
      isAlertOnce: true,
      tapDismissed: true,
    });
  }

  async cancel(): Promise<void> {
    // Already dismissed is absent. Never cancelAll, never touch other notification IDs.
    if (await this.active()) await notificationManager.cancel(LOCAL_NOTICE_ID);
  }
}
