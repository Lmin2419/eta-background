"""独立安装包的定时任务与检查更新样例。"""
import shutil

SCENES = {
    'task49-health': 'taskSettings',
    'task49-preset-editor': 'taskDenied',
    'task49-update': 'taskUpdates',
}


def seed(scene, fresh):
    name = scene.get('name')
    if (set(scene) != {'name', 'page', 'trialTask', 'screen', 'steps'} or
            scene['page'] != 'pages/FoundationPreview' or name not in SCENES or scene['trialTask'] != SCENES[name]):
        raise ValueError('定时任务和更新样本只能用于指定的首页场景')
    return ' --ps pangSeed ' + (SCENES[name] if fresh else 'no')


def permission_witness(scene, action):
    seed(scene, True)
    if action not in ('denied', 'settings') or {'denied': 'taskDenied', 'settings': 'taskSettings'}[action] != scene['trialTask']:
        raise ValueError('通知结果与场景不符')
    return action


def apply(main_dir, overlay, once):
    platform = main_dir / 'ets/platform'
    shutil.copy(overlay / 'TrialTaskServices.ets', platform / 'TrialTaskServices.ets')
    header = "import { TrialTaskServices } from './TrialTaskServices';\n"
    bridge = platform / 'NativeBridge.ets'
    start = "    NativeBridge.dark = want.parameters?.pangColor === 'dark';"
    bridge.write_text(header + once(bridge.read_text(), start,
        "    TrialTaskServices.start(context, want, NativeBridge.content());\n" + start))

    # Keep the production permission policy and save. Only supply what the OS
    # would return after someone turns notifications on or dismisses a request.
    env = platform / 'ScheduledEnvironment.ets'
    source = once(env.read_text(), 'return notificationManager.isNotificationEnabledSync();',
                  'return TrialTaskServices.notifications()?TrialTaskServices.enabled():notificationManager.isNotificationEnabledSync();')
    source = once(source, 'return openTaskNotificationSettings(this.context);',
                  'return TrialTaskServices.notifications()?TrialTaskServices.settings():openTaskNotificationSettings(this.context);')
    source = once(source, '()=>notificationManager.isNotificationEnabled(),',
                  '()=>TrialTaskServices.notifications()?Promise.resolve(TrialTaskServices.enabled()):notificationManager.isNotificationEnabled(),')
    source = once(source, '()=>notificationManager.requestEnableNotification(this.context)',
                  '()=>TrialTaskServices.notifications()?TrialTaskServices.request():notificationManager.requestEnableNotification(this.context)')
    env.write_text(header + source)

    updates = platform / 'AppUpdates.ets'
    updates.write_text(header + once(updates.read_text(), 'request.request(PANG_RELEASES_URL,',
        "request.request(TrialTaskServices.updates()?'http://10.0.2.2:18080/task52/releases':PANG_RELEASES_URL,"))
