import type { TaskRecord } from './scheduledTasks';

// Keep persisted summaries and platform exceptions out of the localized UI.
// Only these scheduler diagnostics may select a message. Model replies are
// never used as diagnostic keys, even if they happen to match verbatim.
export type ScheduleNotice =
  | 'ssid' | 'cooldown' | 'wifi' | 'wifi_denied' | 'wifi_unsupported' | 'wifi_failed' | 'archive' | 'charging'
  | 'charge_unknown' | 'notification_service' | 'notification_check'
  | 'availability'
  | 'removed'
  | 'name_prompt'
  | 'model'
  | 'date'
  | 'future'
  | 'rejected'
  | 'permission'
  | 'load'
  | 'interrupted'
  | 'cancel_alarm'
  | 'create_alarm'
  | 'no_alarm'
  | 'stop_first'
  | 'timeout'
  | 'next'
  | 'save'
  | 'time'
  | 'cron'
  | 'cron_range'
  | 'cron_fields'
  | 'quiet'
  | 'interval'
  | 'day'
  | 'missing_link'
  | 'cycle'
  | 'length'
  | 'run_interrupted'
  | 'skip_quiet' | 'skip_policy' | 'skip_window' | 'skip_overlap'
  | 'run_skipped'
  | 'run_timeout'
  | 'run_stopped'
  | 'run_error';
export function scheduleNotice(message:string):ScheduleNotice{
  switch(message){
    case 'NOTIFICATION_SERVICE':return 'notification_service';
    case 'NOTIFICATION_CHECK':return 'notification_check';
    case 'WIFI_DENIED':return 'wifi_denied';
    case 'WIFI_UNSUPPORTED':return 'wifi_unsupported';
    case 'WIFI_FAILED':return 'wifi_failed';
    case '请填写 Wi-Fi 名称':return 'ssid';
    case '请选择事件间隔':return 'cooldown';
    case '请打开 Wi-Fi 并连接网络，或手动填写 Wi-Fi 名称':return 'wifi';
    case '对话归档失败，请从任务详情查看结果':return 'archive';
    case '任务未加载':return 'availability';
    case '任务已删除':return 'removed';
    case '请填写任务名称与指令':return 'name_prompt';
    case '请先在模型提供商设置中添加并启用模型':return 'model';
    case '请填写有效日期和时间，例如 2028-12-01 09:00':return 'date';
    case '提醒时间已过，请重新选择':return 'future';
    case '系统未接受提醒，请检查权限和提醒数量':return 'rejected';
    case '请先在系统设置中允许 PANG 发送通知':return 'permission';
    case '任务记录加载失败，请重新启动':return 'load';
    case '任务保存失败，未继续执行':return 'interrupted';
    case '未能撤销旧系统提醒，请检查系统通知':return 'cancel_alarm';
    case '下次系统提醒设置失败，请检查通知权限':return 'create_alarm';
    case '此环境不支持系统提醒':return 'no_alarm';
    case '请先停止任务':return 'stop_first';
    case '最长运行时间为 30 至 1800 秒':return 'timeout';
    case '没有未来的执行时间，请检查日期与免打扰时段':return 'next';
    case '任务保存失败':return 'save';
    case '时间请填 00:00 到 23:59':return 'time';
    case 'Cron 字段无效':return 'cron';
    case 'Cron 字段超出范围':return 'cron_range';
    case 'Cron 需要 5 段，按分、时、日、月、周填写':return 'cron_fields';
    case '请检查免打扰时间和补跑窗口（5 至 1440 分钟）':return 'quiet';
    case '间隔须为 5 至 10080 分钟':return 'interval';
    case '请至少选择一天':return 'day';
    case '后续任务已删除':return 'missing_link';
    case '不能让任务循环执行':return 'cycle';
    case '一条任务链最多 5 步':return 'length';
    case '任务已被删除':return 'removed';
    case '请先停止运行':return 'stop_first';
    case '请选择有效的时间':return 'time';
    case '任务链超过限制':return 'length';
    default:return 'save';
  }
}
export function historyNotice(record:TaskRecord):ScheduleNotice|null{
  if((record.status==='failed'||record.status==='stopped')&&record.summary==='上次运行被中断，未重复执行')return 'run_interrupted';
  switch(record.status){
    case 'failed':return record.summary==='运行超时'?'run_timeout':'run_error';
    case 'skipped':
      switch(record.summary){
        case 'CHARGE_UNKNOWN':return 'charge_unknown';
        case '未在充电，已跳过本次运行':return 'charging';
        case 'SKIP_QUIET':return 'skip_quiet';
        case 'SKIP_POLICY':return 'skip_policy';
        case 'SKIP_WINDOW':return 'skip_window';
        case 'SKIP_OVERLAP':return 'skip_overlap';
        default:return 'run_skipped';
      }
    case 'stopped':return 'run_stopped';
    default:return null;
  }
}
