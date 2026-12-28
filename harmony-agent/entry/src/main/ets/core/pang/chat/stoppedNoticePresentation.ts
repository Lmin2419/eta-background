import { SystemNoticeMessageUi } from '../../eta/model/conversation';

// ConversationRun appends a partial-response warning to the default stop
// reason, which already says the received text was retained. Match that
// exact stored pair only. A custom reason or diagnostic must survive intact.
const defaultPartialStop = '已停止生成，收到的内容已保留 已保留收到的部分内容，不代表任务已完成。';

export function hasRepeatedStopNotice(message: SystemNoticeMessageUi): boolean {
  return message.code === 'Stopped' && message.detail === defaultPartialStop;
}
