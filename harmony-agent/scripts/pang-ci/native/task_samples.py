"""独立安装包的定时任务与检查更新样例。"""
import shutil

SCENES = {
    'task49-completion': 'taskNoSources',
    'task49-health': 'taskSettings',
    'task49-preset-editor': 'taskDenied',
    'task49-update': 'taskUpdates',
    'task49-storage': 'taskStorage',
    'task49-storage-dark': 'taskStorage',
}


def seed(scene, fresh):
    name = scene.get('name')
    if (set(scene) != {'name', 'page', 'trialTask', 'screen', 'steps'} or
            scene['page'] != 'pages/FoundationPreview' or name not in SCENES or scene['trialTask'] != SCENES[name]):
        raise ValueError('定时任务和更新样本只能用于指定的首页场景')
    if not fresh and SCENES[name] == 'taskStorage':
        return ' --ps pangSeed no --ps pangTaskRead storage'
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

    # Only swap the log/crash sources in the storage trial. TaskEvidence,
    # gallery, temporary-file listing, format, confirmation, clear and
    # rescanning continue through the real production implementations.
    shutil.copy(overlay / 'TrialTaskStorage.ets', platform / 'TrialTaskStorage.ets')
    storage = platform / 'TaskStorageDevice.ets'
    source = once(storage.read_text(), 'const events=this.log.events();',
                  "const events=TrialTaskStorage.read('logs')??this.log.events();")
    source = once(source, 'const incidents=RuntimeHealth.history(this.context).read().incidents;',
                  "const incidents=TrialTaskStorage.read('crashes')??RuntimeHealth.history(this.context).read().incidents;")
    source = once(source, 'await this.log.clearStored();return;',
                  "await this.log.clearStored();TrialTaskStorage.clear('logs');return;")
    source = once(source, 'RuntimeHealth.history(this.context).clear(now);return;',
                  "RuntimeHealth.history(this.context).clear(now);TrialTaskStorage.clear('crashes');return;")
    storage.write_text("import { TrialTaskStorage } from './TrialTaskStorage';\n" + source)


def files(scene, stage):
    seed(scene, True)
    if scene['trialTask'] != 'taskStorage' or stage not in ('initial', 'cleared'):
        raise ValueError('清理前后的文件只用于独立空间清理场景')
    if scene['name'].endswith('-dark') and stage != 'initial':
        raise ValueError('取消后应保留原文件')
    sizes = {'evidence/52000000-0000-4000-8000-000000000001.bin': 256, 'pang-trial-logs.json': 921856,
             'pang-trial-crashes.json': 1229056 if stage == 'initial' else None}
    for index, size in enumerate((205056, 204800, 204800)):
        sizes[f'generated-images/sample52-{index}.png'] = size if stage == 'initial' else None
    return sizes
