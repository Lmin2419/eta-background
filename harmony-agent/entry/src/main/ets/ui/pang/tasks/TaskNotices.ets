import { ScheduleNotice, scheduleNotice, historyNotice } from '../../../core/pang/tasks/scheduleNotice';
import { TaskRecord } from '../../../core/pang/tasks/scheduledTasks';

function label(issue:ScheduleNotice):Resource{
  switch(issue){
    case 'ssid':return $r('app.string.scheduled_error_wifi_required');
    case 'cooldown':return $r('app.string.scheduled_error_cooldown_range');
    case 'wifi_denied':return $r('app.string.pang_schedule_wifi_denied');
    case 'wifi_unsupported':return $r('app.string.pang_schedule_wifi_unsupported');
    case 'wifi_failed':return $r('app.string.pang_schedule_wifi_failed');
    case 'wifi':return $r('app.string.pang_schedule_wifi_error');
    case 'archive':return $r('app.string.pang_schedule_archive_error');
    case 'charge_unknown':return $r('app.string.pang_schedule_charge_unknown');
    case 'notification_service':return $r('app.string.pang_schedule_notification_service');
    case 'notification_check':return $r('app.string.pang_schedule_notification_check');
    case 'skip_quiet':return $r('app.string.pang53_scheduled_skip_quiet_hours');
    case 'skip_policy':return $r('app.string.pang53_scheduled_skip_misfire_policy');
    case 'skip_window':return $r('app.string.pang53_scheduled_skip_misfire_window_expired');
    case 'skip_overlap':return $r('app.string.pang53_scheduled_skip_overlap_running');
    case 'charging':return $r('app.string.pang53_scheduled_skip_unplugged');
    case 'availability':return $r('app.string.port_task_missing');
    case 'removed':return $r('app.string.port_task_removed');
    case 'name_prompt':return $r('app.string.pang_scheduled_missing_fields');
    case 'model':return $r('app.string.port_task_add_model');
    case 'date':return $r('app.string.pang_reminder_invalid_time');
    case 'future':return $r('app.string.pang_reminder_past');
    case 'rejected':return $r('app.string.pang_reminder_rejected');
    case 'permission':return $r('app.string.pang_reminder_disabled');
    case 'load':return $r('app.string.pang_task_issue_load');
    case 'interrupted':return $r('app.string.pang_task_issue_interrupted');
    case 'cancel_alarm':return $r('app.string.pang_task_issue_cancel_alarm');
    case 'create_alarm':return $r('app.string.pang_task_issue_create_alarm');
    case 'no_alarm':return $r('app.string.pang_task_issue_no_alarm');
    case 'stop_first':return $r('app.string.pang_task_issue_stop_first');
    case 'timeout':return $r('app.string.pang_task_issue_timeout');
    case 'next':return $r('app.string.pang_task_issue_next');
    case 'save':return $r('app.string.scheduled_toast_save_failed');
    case 'time':return $r('app.string.pang_task_issue_time');
    case 'cron':return $r('app.string.pang_task_issue_cron');
    case 'cron_range':return $r('app.string.pang_task_issue_cron_range');
    case 'cron_fields':return $r('app.string.pang_task_issue_cron_fields');
    case 'quiet':return $r('app.string.pang_task_issue_quiet');
    case 'interval':return $r('app.string.pang_task_issue_interval');
    case 'day':return $r('app.string.pang_task_issue_day');
    case 'missing_link':return $r('app.string.pang_task_issue_missing_link');
    case 'cycle':return $r('app.string.pang_task_issue_cycle');
    case 'length':return $r('app.string.pang_task_issue_length');
    case 'run_interrupted':return $r('app.string.pang_task_issue_run_interrupted');
    case 'run_skipped':return $r('app.string.pang_task_issue_run_skipped');
    case 'run_timeout':return $r('app.string.pang_task_issue_run_timeout');
    case 'run_stopped':return $r('app.string.pang_task_issue_run_stopped');
    case 'run_error':return $r('app.string.pang_task_issue_run_error');
    default:return $r('app.string.pang_task_issue_save');
  }
}
export function taskReadFailure(attempts:number):Resource{
  return $r('app.string.pang_task_issue_read_attempts',attempts);
}
export function schedulerWarning(message:string):Resource{return label(scheduleNotice(message));}
export function taskRecordText(record:TaskRecord):ResourceStr{
  const notice=historyNotice(record);
  return notice?label(notice):record.output||record.summary;
}
