import { SystemNoticeMessageUi } from '../../eta/model/conversation';

// ConversationRun appends a partial-response warning to the default stop
// reason, which already says the received text was retained. Match that
// exact stored pair only. A custom reason or diagnostic must survive intact.
export const manualStopReason = '已停止生成，收到的内容已保留';
const defaultPartialStop = manualStopReason + ' 已保留收到的部分内容，不代表任务已完成。';

export function hasRepeatedStopNotice(message: SystemNoticeMessageUi): boolean {
  return message.code === 'Stopped' && message.detail === defaultPartialStop;
}

// AgentAppState.applyResult only passes error detail for a real failure.
// Older Harmony rows keep the original reason on disk. Never strip arbitrary
// text from a user's reply or from a distinct interruption/diagnostic.
export function displayStopNotice(message: SystemNoticeMessageUi): SystemNoticeMessageUi {
  if (message.code === 'Stopped' && (message.detail === manualStopReason || hasRepeatedStopNotice(message))) {
    return { ...message, detail: null };
  }
  return message;
}
