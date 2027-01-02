#!/usr/bin/env python3
"""原生验收：在一次性模拟器里点真的 PANG，场景写法和 tests/ui 完全一样（见旁边的 README.md）。

只看、只点 PANG 自己：界面树由 PANG 自己写出来；PANG 不在最前面就停手，不碰系统设置和别的应用。
用法：drive.py 一次性目录 尺寸 场景…"""
import json, os, re, shlex, subprocess, sys, tempfile, time, zlib
from pathlib import Path

HDC, KEY, APP = os.environ.get('HDC', 'hdc'), '127.0.0.1:55555', 'com.example.harmonyagent'
FILES = f'/data/app/el2/100/base/{APP}/haps/entry/files'
CRASH = re.compile(r'FIX THIS APPLICATION ERROR|JsEngine Crash|Uncaught exception|Error message:')
INTERACTIVE = {'Button', 'TextInput', 'TextArea', 'Search', 'Toggle', 'Checkbox', 'Radio', 'Slider', 'Select'}
FIELDS = ('TextInput', 'TextArea', 'Search')
HIDDEN = ('Visibility.Hidden', 'Visibility.None')

class Stop(Exception): pass
class Dead(Exception): pass  # 模拟器本身没了，后面的场景不用再等

def rect(value):
    """预览写 x,y,w,h；原生写 [x1, y1],[x2,y2]。统一成 x,y,w,h。"""
    found = [float(v) for v in re.findall(r'-?\d+(?:\.\d+)?', value or '')]
    if len(found) != 4: return [0, 0, 0, 0]
    return [found[0], found[1], found[2] - found[0], found[3] - found[1]] if '[' in value else found

def clear(opacity):
    try: return float(opacity) < 0.01
    except (TypeError, ValueError): return False

SCROLLERS = ('Scroll', 'List', 'Grid', 'WaterFlow')

def flatten(tree, screen):
    found = []
    def walk(node, sensitive=False, clip=(0, 0, *screen)):
        if not isinstance(node, dict): return
        attrs = node.get('$attrs') or {}
        if not isinstance(attrs, dict): attrs = {}
        if clear(attrs.get('opacity')): return  # 全透明的东西人看不见，不能算有
        text = attrs.get('content') or attrs.get('label') or attrs.get('text') or attrs.get('value') or ''
        found.append({'type': node.get('$type'), 'id': attrs.get('id', '') or '', 'text': text if isinstance(text, str) else '',
                      'placeholder': attrs.get('placeholder', '') or '', 'a11y': attrs.get('accessibilityText', '') or '',
                      'rect': rect(node.get('$rect')), 'enabled': attrs.get('enabled', True) not in (False, 'false'), 'attrs': attrs})
        sensitive = sensitive or found[-1]['id'] == 'provider-api-key'
        if sensitive: found[-1]['sensitive'] = True
        if attrs.get('visibility') in HIDDEN: return
        # 能滚的框里，滑出框的部分看不见也点不到：点它的位置，点中的是框外的别的东西。
        found[-1]['box'] = clip; found[-1]['seen'] = overlap(found[-1]['rect'], clip)
        if node.get('$type') in SCROLLERS and visible(found[-1]): clip = tuple(found[-1]['seen'])
        children = node.get('$children') or []
        if node.get('$type') == 'Navigation':
            # 推入的新页盖住下面的页，下面的仍报告可见。
            pages = [c for c in children if isinstance(c, dict) and c.get('$type') == 'NavDestination' and (c.get('$attrs') or {}).get('visibility') not in HIDDEN]
            if pages: children = pages[-1:]
        for child in children: walk(child, sensitive, clip)
    walk(tree)
    for node in found:
        node['drawn'] = overlap(node['rect'], [0, 0, *screen]); node.setdefault('seen', node['drawn']); node.setdefault('box', (0, 0, *screen))
    return found

def inspected_nodes(tree, screen):
    if not isinstance(tree, dict) or 'attachedSearch' not in tree: return flatten(tree, screen)
    nodes = flatten(tree['windowTree'], screen)
    field = 'chat-regenerate-search'
    ids = (field, field + '-cancel')
    if any(n['id'] in ids for n in nodes) or len(tree['attachedSearch']) != 2: return nodes
    extra = []
    for raw, target, kind in zip(tree['attachedSearch'], ids, ('TextInput', 'Button')):
        found = [n for n in flatten(raw, screen) if n['id'] == target]
        if len(found) != 1: return nodes
        n = found[0]
        if n['type'] != kind or not n['enabled'] or not visible(n) or n['attrs'].get('visibility') in HIDDEN: return nodes
        if target == field and n['attrs'].get('focused') not in (True, 'true'): return nodes
        extra.append(n)
    return nodes + extra

def own_popups(layout, screen):
    windows = []
    def roots(node):
        attrs = node.get('attributes') or {}
        if attrs.get('bundleName') and attrs.get('hostWindowId'): windows.append(node); return
        for child in node.get('children') or []: roots(child)
    roots(layout)
    front = [w for w in windows if w['attributes'].get('focused') == 'true']
    if not front or any(w['attributes']['bundleName'] != APP for w in front): raise Stop('最前面不是 PANG，停手')
    own = [w for w in windows if w['attributes']['bundleName'] == APP]; main = min(int(w['attributes']['hostWindowId']) for w in own); found = []
    def walk(node, sensitive=False):
        a = node.get('attributes') or {}
        found.append({'type': a.get('type'), 'id': a.get('id') or '', 'text': a.get('text') or '', 'placeholder': a.get('hint') or '', 'a11y': a.get('description') or '',
                      'rect': rect(a.get('bounds')), 'enabled': a.get('enabled') != 'false', 'attrs': {}})
        sensitive = sensitive or found[-1]['id'] == 'provider-api-key'
        if sensitive: found[-1]['sensitive'] = True
        for child in node.get('children') or []: walk(child, sensitive)
    for w in own:
        if int(w['attributes']['hostWindowId']) != main: walk(w)
    for node in found: node['seen'] = node['drawn'] = overlap(node['rect'], [0, 0, *screen]); node['box'] = (0, 0, *screen)
    return found

def same_id(real, wanted):
    if real == wanted: return True
    # 预览里会话和回合的编号固定叫 c1、r2，真的安装包是随机编号：只放过方括号里的这两处，其余照样要一致。
    if '["c1","r2",' not in wanted: return False
    return re.fullmatch(re.escape(wanted).replace('"c1"', '"[0-9a-f-]{36}"').replace('"r2"', '"[0-9a-f-]{36}"'), real) is not None

def matches(node, want):
    if node['rect'][2] <= 0 or node['rect'][3] <= 0: return False
    checks = {'id': same_id(node['id'], want.get('id') or ''), 'text': node['text'] == want.get('text'), 'contains': str(want.get('contains')) in node['text'],
              'placeholder': str(want.get('placeholder')) in node['placeholder'], 'a11y': node['a11y'] == want.get('a11y'),
              'a11yContains': str(want.get('a11yContains')) in node['a11y'], 'type': node['type'] == want.get('type'), 'enabled': node['enabled'] == want.get('enabled'),
              'attrs': all(str(node['attrs'].get(k)) == str(v) for k, v in (want.get('attrs') or {}).items())}
    return all(checks[k] for k in want if k in checks)

def overlap(a, b):
    left, top, right, bottom = max(a[0], b[0]), max(a[1], b[1]), min(a[0] + a[2], b[0] + b[2]), min(a[1] + a[3], b[1] + b[3])
    return [left, top, max(0, right - left), max(0, bottom - top)]
def visible(node): return node['seen'][2] > 1 and node['seen'][3] > 1

def find(nodes, want, on_screen=False):
    """先找屏幕上看得见的；on_screen=False 时也认已经画好、但要滑过去才看得见的（和预览脚本一致）。"""
    pool = [n for n in nodes if matches(n, want)]
    if 'within' in want:
        box = find(nodes, want['within'], on_screen)
        if not box: return None
        # 横向能滚的长内容比框还宽，按落在框里的那部分算。
        def inside(n):
            part = overlap(n['rect'], box['rect']); return part[2] > 0 and part[3] > 0 and part[2] * part[3] * 2 >= min(n['rect'][2] * n['rect'][3], box['rect'][2] * n['rect'][3])
        pool = [n for n in pool if inside(n)]
    return next((n for n in pool if visible(n)), None) or (None if on_screen else next(iter(pool), None))

def beyond(nodes, want, holder):
    """已经画好、但还没露出一半的那个，只用来决定往哪边滑。必须在同一个列表里：别处同名的字不算，不然会去滑旁边那一栏。"""
    bare = {k: v for k, v in want.items() if k != 'within'}
    if not holder: return None if 'within' in want else find(nodes, bare)
    x, y, w, h = holder['seen']
    def held(n):
        bx, by, bw, bh = n['box']; return bx >= x - 1 and by >= y - 1 and bx + bw <= x + w + 1 and by + bh <= y + h + 1
    return next((n for n in nodes if matches(n, bare) and held(n)), None)

def listing(nodes):
    lines = []
    for n in nodes:
        if n['rect'][2] <= 0 or n['rect'][3] <= 0 or not (n['id'] or n['text'] or n['a11y'] or n['placeholder'] or n['type'] in INTERACTIVE): continue
        if n.get('sensitive') or n['id'] == 'provider-api-key':
            n = dict(n, text='••••' if n['text'] else '', a11y='', placeholder='')
        row = ' | '.join([n['type'] or '?', 'id=' + n['id'] if n['id'] else '', repr(n['text'][:40]) if n['text'] else '', 'a11y=' + n['a11y'] if n['a11y'] else '',
                          'placeholder=' + n['placeholder'] if n['placeholder'] else '', '' if n['enabled'] else 'disabled', '%d,%d %dx%d' % tuple(n['rect'])])
        if row not in lines: lines.append(row)
    return lines

def center(node, offset=(0, 0)): x, y, w, h = node['seen']; return int(x + w / 2 + offset[0]), int(y + h / 2 + offset[1])

def seed_options(scene, fresh=True):
    if 'longHistory53' in scene:
        if (scene.get('longHistory53') is not True or scene.get('name') != 'device-chat-history53' or
                scene.get('page') != 'pages/Index' or set(scene) - {'name', 'page', 'longHistory53', 'steps', 'screen'}):
            raise Stop('长对话仅用于从正式首页进入的独立升级场景')
        return ' --ps pangSeed longHistory53' if fresh else ' --ps pangSeed no'
    if 'mediaSample' in scene:
        mode = scene['mediaSample']
        names = {'voices': 'media49-account-voices-in-app', 'receipts': 'media49-browser-receipts-in-app'}
        allowed = {'name', 'page', 'devicePage', 'mediaSample', 'steps', 'screen'}
        names['refresh'] = 'device-media53-browser-narrow'
        page = 'pages/Index' if mode == 'refresh' else 'pages/FoundationPreview'
        if (mode not in ('voices', 'receipts', 'refresh') or scene.get('name') != names[mode] or
                scene.get('page') != page or scene.get('devicePage') != 'pages/Index' or
                set(scene) - allowed):
            raise Stop('媒体样本只能用于对应的正式首页验收场景')
        if fresh: return ' --ps pangMedia ' + mode
        # Reload the persisted speech account. Only the catalogue server
        # remains local. Browser history must not need another sample page.
        return ' --ps pangSeed no' + (' --ps pangMedia voices' if mode == 'voices' else '')

    if 'trialTask' in scene:
        import task_samples
        try: return task_samples.seed(scene, fresh)
        except ValueError as error: raise Stop(str(error)) from None
    if 'trialOutput' in scene:
        mode = scene.get('trialOutput')
        if (mode not in ('speech', 'generated') or set(scene) != {'name', 'page', 'devicePage', 'trialOutput', 'steps'} or
                scene['name'] != 'media51-device-output-' + mode or scene['page'] != 'pages/Index' or
                device_page(scene) != 'pages/Index'):
            raise Stop('复制、相册和分享替身只用于正式首页的独立验收包')
        return ' --ps pangSeed trialOutput' + mode.capitalize() if fresh else ' --ps pangSeed no'

    if 'trialRole' in scene:
        kind = scene['trialRole']
        if (kind not in ('default', 'hero', 'import', 'share') or
                set(scene) != {'name', 'trialRole', 'page', 'devicePage', 'steps'} or
                scene['name'] != 'library49-character-' + kind + '-in-app' or
                scene['page'] != 'pages/PangCharacterOriginalLayoutPreview' or device_page(scene) != 'pages/Index'):
            raise Stop('角色选择器仅用于独立安装包的正式首页和指定角色场景')
        return ' --ps pangSeed role' + kind.capitalize() if fresh else ' --ps pangSeed no'

    if 'trialPicker' in scene:
        choices = {'chat49-paths':'folder', 'chat49-photos':'photo', 'data49-image-omission':'photo',
                   'tools49-skill-share':'skill'}
        mode = scene.get('trialPicker')
        if (not mode or mode != choices.get(scene.get('name')) or
                set(scene) - {'name', 'page', 'steps', 'screen', 'trialPicker'} or
                scene.get('page') != 'pages/FoundationPreview' or device_page(scene) != 'pages/Index'):
            raise Stop('文件样本仅供正式首页的四条选择场景使用')
        if fresh: return ' --ps pangSeed pick' + mode.capitalize()
        return ' --ps pangSeed no' + (' --ps pangPickerRead skill' if mode == 'skill' else '')

    if 'trialBackup' in scene:
        mode = scene.get('trialBackup')
        if (mode not in ('protected', 'plain') or set(scene) != {'name', 'page', 'devicePage', 'trialBackup', 'steps'} or
                scene['name'] != 'device-data51-backup-' + mode or scene['page'] != 'pages/Index' or
                device_page(scene) != 'pages/Index'):
            raise Stop('备份文件只用于独立安装包的正式首页专用验收')
        if fresh: return ' --ps pangSeed trialBackup' + mode.capitalize()
        return ' --ps pangSeed no --ps pangBackupRead ' + mode

    if scene.get('rejectChatSpeechWrite') is True:
        others = ('syntheticProfileKeys', 'old', 'reasoningModel', 'sampleDocument', 'rejectFirstDelete',
                  'settingsModels', 'trialImages', 'trialSpeech', 'trialArtifact', 'catalogUpgrade',
                  'rejectPresetRead', 'regenerateModels', 'rejectCommandRole')
        if (scene.get('name') != 'device-model51-chat-read-retry' or scene.get('page') != 'pages/FoundationPreview' or
                device_page(scene) != 'pages/Index' or not scene.get('seed', True) or any(scene.get(k) for k in others)):
            raise Stop('首次拒写聊天朗读设置只用于从正式首页打开模型选择器的独立验收')
        return ' --ps pangSeed rejectChatSpeechWrite' if fresh else ' --ps pangSeed no'
    if scene.get('rejectCommandRole') is True:
        others = ('syntheticProfileKeys', 'old', 'reasoningModel', 'sampleDocument', 'rejectFirstDelete',
                  'settingsModels', 'trialImages', 'trialSpeech', 'trialArtifact', 'catalogUpgrade', 'rejectPresetRead', 'regenerateModels')
        if (scene.get('name') != 'chat51-command-recovery' or scene.get('page') != 'pages/PangConversationGallery49' or
                device_page(scene) != 'pages/Index' or not scene.get('seed', True) or any(scene.get(k) for k in others)):
            raise Stop('首次拒读角色只用于从正式首页输入指令的独立场景')
        return ' --ps pangSeed rejectCommandRole' if fresh else ' --ps pangSeed no'
    if scene.get('trialArtifact') is True:
        others = ('syntheticProfileKeys', 'reasoningModel', 'old', 'sampleDocument', 'rejectFirstDelete',
                  'trialSpeech', 'trialImages', 'settingsModels', 'catalogUpgrade', 'rejectPresetRead', 'regenerateModels')
        if (scene.get('name') != 'device-data51-chart-save' or scene.get('page') != 'pages/Index' or
                device_page(scene) != 'pages/Index' or not scene.get('seed', True) or any(scene.get(k) for k in others)):
            raise Stop('图表保存只在独立安装包从正式首页进入的专用场景中使用')
        return ' --ps pangSeed trialArtifact' if fresh else ' --ps pangSeed no'
    if scene.get('regenerateModels') is True:
        others = ('syntheticProfileKeys', 'old', 'reasoningModel', 'sampleDocument', 'rejectFirstDelete',
                  'settingsModels', 'trialImages', 'trialSpeech', 'catalogUpgrade', 'rejectPresetRead', 'trialArtifact', 'rejectCommandRole')
        if (scene.get('name') != 'chat51-regenerate-search' or scene.get('page') != 'pages/PangConversationGallery49' or
                device_page(scene) != 'pages/Index' or not scene.get('seed', True) or any(scene.get(k) for k in others)):
            raise Stop('多模型重答样本只用于从正式首页进入的独立场景')
        return ' --ps pangSeed regenerateModels' if fresh else ' --ps pangSeed no'
    if scene.get('settingsModels') is True:
        if (scene.get('name') != 'model51-search-default-in-app' or not scene.get('seed', True)
                or scene.get('page') != 'pages/PangModelPickerProductPreview' or device_page(scene) != 'pages/Index'
                or any(scene.get(k) for k in ('syntheticProfileKeys', 'reasoningModel', 'old', 'trialImages',
                                               'trialSpeech', 'rejectPresetRead', 'sampleDocument', 'rejectFirstDelete', 'catalogUpgrade'))):
            raise Stop('长模型列表仅供独立验收包从正式首页首次启动')
        return ' --ps pangSeed settingsModels' if fresh else ' --ps pangSeed no'
    if scene.get('trialSpeech') is True:
        if (scene.get('page') != 'pages/Index' or device_page(scene) != 'pages/Index' or not scene.get('seed', True)
                or any(scene.get(k) for k in ('syntheticProfileKeys', 'reasoningModel', 'old', 'sampleDocument',
                                               'rejectFirstDelete', 'trialImages', 'settingsModels', 'catalogUpgrade', 'rejectPresetRead'))):
            raise Stop('语音样本只供独立验收包从正式首页首次启动')
        return ' --ps pangSeed trialSpeech' if fresh else ' --ps pangSeed no'
    if scene.get('trialImages') is True:
        if (scene.get('page') != 'pages/Index' or device_page(scene) != 'pages/Index' or not scene.get('seed', True)
                or any(scene.get(k) for k in ('syntheticProfileKeys', 'reasoningModel', 'old', 'trialSpeech', 'rejectPresetRead', 'sampleDocument', 'rejectFirstDelete', 'catalogUpgrade'))):
            raise Stop('试画服务仅供独立验收包从正式首页首次启动')
        return ' --ps pangSeed trialImages' if fresh else ' --ps pangSeed no'
    if scene.get('rejectPresetRead') is True:
        if (scene.get('name') != 'model51-preset-read-in-app' or not scene.get('seed', True)
                or scene.get('page') != 'pages/PangModelPickerProductPreview' or device_page(scene) != 'pages/Index'
                or any(scene.get(k) for k in ('syntheticProfileKeys', 'reasoningModel', 'old', 'catalogUpgrade',
                                               'sampleDocument', 'rejectFirstDelete', 'settingsModels', 'trialImages', 'trialSpeech'))):
            raise Stop('拒绝读取预设只用于从正式首页打开模型选择器的独立验收')
        return ' --ps pangSeed rejectPresetRead' if fresh else ' --ps pangSeed no'
    if scene.get('catalogUpgrade') is True:
        if (scene.get('name') != 'model49-catalog-empty' or scene.get('page') != 'pages/FoundationPreview'
                or not scene.get('seed', True) or device_page(scene) != 'pages/Index'
                or any(scene.get(key) for key in ('syntheticProfileKeys', 'old', 'reasoningModel',
                                                  'rejectFirstDelete', 'sampleDocument'))):
            raise Stop('旧模型目录只用于独立的首页升级场景')
        return ' --ps pangSeed catalogUpgrade' if fresh else ' --ps pangSeed no'
    if scene.get('sampleDocument') is True:
        if (scene.get('name') not in ('chat49-file-preview', 'chat49-file-full', 'device-chat-workspace-draft') or
                scene.get('page') != 'pages/FoundationPreview' or device_page(scene) != 'pages/Index' or
                not scene.get('seed', True) or scene.get('syntheticProfileKeys') or
                scene.get('reasoningModel') or scene.get('rejectFirstDelete')):
            raise Stop('样本文档只用于从正式首页读取测试工作区的独立验收')
        return ' --ps pangSeed sampleDocument' if fresh else ' --ps pangSeed no'
    if scene.get('rejectFirstDelete') is True:
        if (scene.get('page') != 'pages/FoundationPreview' or device_page(scene) != 'pages/Index' or
                not scene.get('seed', True) or scene.get('syntheticProfileKeys') or scene.get('reasoningModel')):
            raise Stop('拒绝首次删除只用于正式首页的独立验收')
        return ' --ps pangSeed rejectFirstDelete' if fresh else ' --ps pangSeed no'
    if scene.get('syntheticProfileKeys') is True:
        if not scene.get('seed', True) or scene.get('reasoningModel') or device_page(scene) != 'pages/Index' or scene['page'] != 'pages/PangSecureProfilePreview':
            raise Stop('安全存储样本只能从独立验收应用的正式首页启动')
        # No value is ever passed to the driver. Only the first, clean installation
        # generates temporary inputs inside the app, never a process restart.
        return ' --ps pangSeed syntheticProfiles' if fresh else ' --ps pangSeed no'
    if scene.get('reasoningModel') is True:
        if not scene.get('seed', True) or device_page(scene) != 'pages/Index':
            raise Stop('推理示例只用于从正式首页启动且预置示例模型的场景')
        return ' --ps pangSeed reasoning'
    return '' if scene.get('seed', True) else ' --ps pangSeed no'

def locale_options(scene):
    # Only the declared English comparison and stop fixtures. Never interpolate
    # a locale or launch option supplied by an arbitrary scenario.
    if 'trialLocale' not in scene:
        return ''
    pages = {'desktop51-link-sections':'pages/PangDesktopLinkSettingsReferencePreview',
             'device-chat52-stop-en':'pages/Index', 'device-chat52-stop-tool-en':'pages/Index'}
    if (scene['trialLocale'] != 'en' or pages.get(scene.get('name')) != device_page(scene)
            or scene.get('screen', {}).get('locale') != 'en_US'):
        raise Stop('英语样例的场景、入口或语言不匹配')
    return ' --ps pangTrialLocale en'


def device_page(scene):
    # A preview-only setup wrapper can seed an in-memory port. Its journey
    # must open the real home page on a device, including after force-stop.
    # Explicit overrides may never redirect a device check to a fixture.
    override = scene.get('devicePage')
    if override is not None and override != 'pages/Index':
        raise Stop('设备入口只能指定正式首页 pages/Index')
    page = scene['page']
    return 'pages/Index' if override or page == 'pages/FoundationPreview' else page


class Phone:
    """一次性模拟器里的 PANG。"""
    def __init__(self, width, height): self.width, self.height, self.asked, self.pid, self.tree, self.nodes, self.spot, self.field, self.keyboard, self.silent = width, height, 0, '', None, [], None, None, 0, 0
    def hdc(self, *args, timeout=60):
        try:
            out = subprocess.run([HDC, *args], capture_output=True, timeout=timeout); self.silent = 0; return (out.stdout + out.stderr).decode('utf-8', 'replace').strip()
        except subprocess.TimeoutExpired:
            self.silent += 1
            if self.silent >= 3 and self.pid: raise Dead('模拟器连续三次没有回应') from None
            return 'TIMEOUT'
    def sh(self, command, timeout=60): return self.hdc('-t', KEY, 'shell', command, timeout=timeout)

    def boot(self):
        end = time.time() + 130  # 正常一分钟内开完
        while time.time() < end:
            self.hdc('tconn', KEY, timeout=10)
            if 'true' in self.sh('param get bootevent.boot.completed', 10): break
            time.sleep(3)
        else: print('模拟器两分多钟没开完机', flush=True); sys.exit(3)
        time.sleep(6); self.sh('power-shell wakeup; power-shell setmode 602; hilog -G 8M'); time.sleep(1)
        self.sh(f'uitest uiInput swipe {self.width // 2} {self.height - 60} {self.width // 2} {self.height // 6} 2000')
    def install(self, hap):
        out = self.hdc('-t', KEY, 'install', '-r', str(hap), timeout=180)
        if 'successfully' not in out: raise Stop('装不上：' + out[-400:])
    def launch(self, scene, fresh=True):
        color, page = scene.get('screen', {}).get('color', 'light'), device_page(scene)
        clean = f'bm clean -d -n {APP}; ' if fresh else ''
        out = self.sh(f'aa force-stop {APP}; {clean}hilog -r; rm -f {FILES}/pang-native-*; aa start -b {APP} -a EntryAbility --ps pangPage {page} --ps pangColor {color}' + locale_options(scene) + seed_options(scene, fresh) + (' --ps pangOld yes' if fresh and scene.get('old') else '') + (' --ps pangShots yes' if scene.get('shotPrompt') is True else ''))
        if 'start ability successfully' not in out: raise Stop('打不开 PANG：' + out[-300:])
        end = time.time() + 40
        while time.time() < end:
            self.pid = self.sh(f'pidof {APP}').strip()
            if self.pid:
                try: self.look(first=True); return
                except Stop: pass
            time.sleep(0.4)
        raise Stop('PANG 打开后没有画出界面')

    def look(self, before='', first=False):
        """可选先做一个动作，再让 PANG 写出当前界面树。"""
        self.asked += 1; ask, tree = f'{FILES}/pang-native-ask', f'{FILES}/pang-native-tree-{self.asked}'
        out = self.sh(f'{before}rm -f {FILES}/pang-native-tree-*; echo {self.asked} > {ask}; chmod 666 {ask}; i=0; while [ ! -f {tree} ] && [ $i -lt 100 ]; do sleep 0.03; i=$((i+1)); done; echo "pid $(pidof {APP})"; cat {tree} 2>/dev/null')
        split = re.search(r'\n(front|away) (\d+)\n', out)
        head, body = (out[:split.start()], out[split.end():]) if split else (out, '')
        self.keyboard = int(split[2]) if split else 0
        pid = (re.search(r'pid (\d*)\s*$', head) or ['', ''])[1]
        if not first and pid != self.pid: raise Stop('PANG 闪退了')
        if not first and not split:  # 进程还在，只是 3 秒没回应：再等等，量出卡了多久。照样算没走通。
            since = time.time() - 3
            while time.time() - since < 30:
                if self.sh(f'ls {tree} 2>/dev/null').strip(): raise Stop(f'界面卡住约 {time.time() - since:.0f} 秒才有回应')
                if self.sh(f'pidof {APP}').strip() != self.pid: raise Stop(f'界面卡住约 {time.time() - since:.0f} 秒后，PANG 被系统关掉了')
                time.sleep(0.5)
            raise Stop('界面卡住 30 秒还没有回应')
        try: self.tree = json.loads(body)
        except ValueError: raise Stop('PANG 没有回应（界面卡住或还没画出来）：' + out[-300:]) from None
        # 键盘盖住的那一截算看不见。
        self.nodes = inspected_nodes(self.tree, (self.width, self.height - self.keyboard))
        if split[1] == 'away' and not first:
            popup = self.popup(); self.tree = [self.tree, popup]; self.nodes = popup + self.nodes
        if first and not any((n['id'] or n['text']) and visible(n) for n in self.nodes): raise Stop('还没画出界面')
    def popup(self):
        """长按菜单开在 PANG 自己的小窗里，主窗口就不算在最前。系统说最前的窗口仍是 PANG 才继续，只取 PANG 自己小窗里的东西。"""
        out = self.sh('rm -f /data/local/tmp/pang.json; uitest dumpLayout -p /data/local/tmp/pang.json >/dev/null; cat /data/local/tmp/pang.json')
        try: return own_popups(json.loads(out[out.index('{'):]), (self.width, self.height - self.keyboard))
        except ValueError: raise Stop('读不到最前面的窗口，停手') from None
    def hide_keyboard(self):
        # 菜单刚关掉时键盘会晚一点自己回来，所以收完要再看一眼。
        for _ in range(3):
            if self.keyboard: self.look('uitest uiInput keyEvent Back >/dev/null; sleep 0.6; ')
            self.look('sleep 0.8; ')
            if not self.keyboard: return
        raise Stop('键盘收不起来')
    def shot(self, target):
        self.sh('rm -f /data/local/tmp/pang.jpeg; snapshot_display -f /data/local/tmp/pang.jpeg'); self.hdc('-t', KEY, 'file', 'recv', '/data/local/tmp/pang.jpeg', str(target))
    def errors(self): return [line[:400] for line in self.sh(f'hilog -x -P {self.pid} > /data/local/tmp/pang.log; grep -aE "FIX THIS APPLICATION ERROR|JsEngine Crash|Uncaught exception|Error message:" /data/local/tmp/pang.log | head -5').splitlines() if CRASH.search(line)]
    def faults(self): return self.sh(f'cd /data/log/faultlog/faultlogger 2>/dev/null && for f in $(ls -t *{APP}* 2>/dev/null | head -2); do echo $f; head -n 45 $f; done')

def act(phone, step, scale):
    """把一步变成一条真的输入命令。"""
    if 'back' in step: return 'uitest uiInput keyEvent Back'
    if 'home' in step: return 'uitest uiInput keyEvent Home'
    if 'tapAt' in step:
        fx, fy = step['tapAt']
        if not (0 < fx < 1 and 0 < fy < 1): raise Stop('tapAt 要写 0 到 1 之间的比例')
        return 'uitest uiInput click %d %d' % (fx * phone.width, fy * phone.height)
    if 'swipe' in step:
        sw = step['swipe']
        if 'on' in sw:
            node = find(phone.nodes, sw['on'], True)
            if not node: raise Stop('找不到要滑的地方：' + json.dumps(sw['on'], ensure_ascii=False))
            (x, y), (w, h) = center(node), node['seen'][2:]
        else: w, h = phone.width, phone.height - phone.keyboard; x, y = w / 2, h / 2  # 键盘开着就只在键盘上面滑
        dx, dy = {'up': (0, -1), 'down': (0, 1), 'left': (-1, 0), 'right': (1, 0)}[sw['direction']]; dist = sw.get('distance', 0.6) / 2
        a, b, c, d = x - dx * w * dist, y - dy * h * dist, x + dx * w * dist, y + dy * h * dist
        if sw.get('fromCenter') is True:
            if 'on' not in sw: raise Stop('从中间开始拖动必须指定目标控件')
            a, b, c, d = x, y, x + dx * w * sw.get('distance', 0.6), y + dy * h * sw.get('distance', 0.6)
        speed = max(200, min(40000, (abs(c - a) + abs(d - b)) / max(0.05, sw.get('duration', 0.3))))
        edge = lambda v, top: max(2, min(top - 3, v))
        return 'uitest uiInput swipe %d %d %d %d %d' % (edge(a, phone.width), edge(b, phone.height), edge(c, phone.width), edge(d, phone.height), speed)
    kind = 'tap' if 'tap' in step else 'longPress'; node = find(phone.nodes, step[kind], True)
    if not node and find(phone.nodes, step[kind]): raise Stop('要点的东西在屏幕外，先滑过去：' + json.dumps(step[kind], ensure_ascii=False))
    if not node: raise Stop(('要点的' if kind == 'tap' else '要长按的') + '东西找不到：' + json.dumps(step[kind], ensure_ascii=False))
    phone.spot = center(node, tuple(v * scale for v in step.get('offset', (0, 0))))
    return 'uitest uiInput %s %d %d' % ('click' if kind == 'tap' else 'longClick', *phone.spot)

ACTIONS = ('tap', 'longPress', 'swipe', 'back', 'tapAt')
def home_want(name):
    # Synthetic OpenHarmony events only. A scene cannot select a target,
    # enter arbitrary parameters or pass file grants to the installed app.
    options = {
        'tasks': '--ps pangLaunch tasks',
        'new_chat': '--ps pangLaunch new_chat',
        'share': '--action ohos.want.action.sendData --ps ohos.want.params.text incoming48',
        'empty': '--action ohos.want.action.sendData',
    }
    if not isinstance(name, str) or name not in options:
        raise Stop('没有此首页启动事件')
    return f'aa start -b {APP} -a EntryAbility ' + options[name]


def verify_image_output(phone, scene, stage):
    import tempfile
    if ('trialOutput' not in scene or seed_options(scene) != ' --ps pangSeed trialOutputGenerated' or
            stage not in ('absent', 'cancelled', 'saved', 'refused', 'shared', 'reopened')):
        raise Stop('只能检查这次独立生图场景的输出')
    event = f'{FILES}/pang-trial-image-event'
    photo = f'{FILES}/pang-trial-saved.png'
    shared = f'{FILES}/pang-trial-shared.png'
    def missing(path):
        if phone.sh(f'test -d {FILES} && test ! -e {path} && echo absent').strip() != 'absent':
            raise Stop('点击前、取消或拒绝时不应有输出')
    def png(path):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder) / 'output.png'
            phone.hdc('-t', KEY, 'file', 'recv', path, str(target))
            if not target.is_file(): raise Stop('图片没有送达')
            data = target.read_bytes()
        if (not data.startswith(b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01') or
                b'IDAT' not in data or not data.endswith(b'\x00\x00\x00\x00IEND\xaeB`\x82')):
            raise Stop('没有收到本次的单像素 PNG')
        return data
    if stage == 'absent':
        phone.output_photo = None
        missing(event)
    else:
        expected = 'shared' if stage == 'reopened' else stage
        end = time.time() + 12
        while phone.sh(f'cat {event} 2>/dev/null').strip() != expected:
            if time.time() > end: raise Stop('没有收到对应的本地系统接口调用记录')
            time.sleep(0.2)
    if stage in ('absent', 'cancelled'): missing(photo)
    elif stage == 'saved': phone.output_photo = png(photo)
    elif png(photo) != getattr(phone, 'output_photo', None): raise Stop('保存的图片发生了变化')
    if stage in ('shared', 'reopened'):
        if png(shared) != phone.output_photo: raise Stop('保存和分享的不是同一张图')
    else: missing(shared)
    return '本地相册与分享接口记录已核对'

def chat_requests(report):
    # run.sh keeps one isolated HTTP server per job, across application restarts.
    # No request payloads are logged. Never infer requests from visible messages.
    try:
        log = report.parent.parent / 'model-server.log'
        return sum(line.rstrip().endswith(' PANG_CHAT_REQUEST') for line in log.read_text().splitlines())
    except OSError as error:
        raise Stop('读不到隔离模型服务的请求记录') from error

def verify_trial_backup(phone, scene, stage):
    import hashlib
    if 'trialBackup' not in scene or stage not in ('absent', 'saved', 'cancelled', 'restored'):
        raise Stop('只检查本次备份验收保存的文档')
    seed_options(scene)  # Require a dedicated scene. Neither URI nor path can come from scene input.
    mode = scene['trialBackup']
    suffix = 'enc' if mode == 'protected' else 'json'
    path = f'{FILES}/pang-trial-backup.eta-backup.{suffix}'
    if stage == 'absent':
        if phone.sh(f'test -d {FILES} && test ! -e {path} && echo absent').strip() != 'absent':
            raise Stop('确认导出前不应有备份文件')
        phone.exported_backup = None
        return '尚未导出'
    with tempfile.TemporaryDirectory() as folder:
        target = Path(folder) / 'backup'
        phone.hdc('-t', KEY, 'file', 'recv', path, str(target))
        if not target.is_file(): raise Stop('没有取到本次导出的备份')
        data = target.read_bytes()
    if stage == 'saved':
        if mode == 'protected':
            if len(data) <= 81 or not data.startswith(b'ETABACK!\x01'):
                raise Stop('未生成受保护的备份')
        else:
            try:
                doc = json.loads(data)
                valid = (doc['format'] == 'eta-backup' and doc['schemaVersion'] == 6 and
                         any(p['provider']['name'] == '示例模型服务' for p in doc['providers']) and
                         all(p['provider']['apiKey'] == '' for p in doc['providers']) and
                         len(doc['conversations']) == 1 and len(doc['messages']) == 2 and
                         all(row['conversationId'] == doc['conversations'][0]['id'] for row in doc['messages']) and
                         doc['messages'][0]['type'] == 'user' and doc['messages'][0]['content'] == 'trialplain51' and
                         doc['messages'][1]['type'] == 'assistant' and '列表第二项' in doc['messages'][1]['content'])
            except (ValueError, TypeError, KeyError, IndexError):
                valid = False
            if not valid: raise Stop('普通备份未包含首页刚发送的一问一答')
        # Keep only the fingerprint of this generated document, never its content in reports.
        phone.exported_backup = hashlib.sha256(data).digest()
    else:
        if getattr(phone, 'exported_backup', None) != hashlib.sha256(data).digest():
            raise Stop('重开后备份文件与导出时不同')
    return f'本次备份 {len(data)} 字节'

def verify_trial_chart(phone, scene, stage, report):
    if seed_options(scene) != ' --ps pangSeed trialArtifact' or stage not in ('absent', 'saved', 'reopened'):
        raise Stop('只检查本次图表验收保存的图片')
    path = f'{FILES}/pang-trial-chart.png'
    if stage == 'absent':
        if phone.sh(f'test -d {FILES} && test ! -e {path} && echo absent').strip() != 'absent':
            raise Stop('保存未成功时不应存在输出图片')
        return '尚未写入图表'
    with tempfile.TemporaryDirectory() as folder:
        target = Path(folder) / 'chart.png'
        phone.hdc('-t', KEY, 'file', 'recv', path, str(target))
        if not target.is_file(): raise Stop('没有取到已保存的图表')
        data = target.read_bytes()
    # Reject a short write even if it includes the header. Verify the end
    # marker and the CRC of each chunk, without reading any other files.
    if (not data.startswith(b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR') or
            not int.from_bytes(data[16:20], 'big') or not int.from_bytes(data[20:24], 'big')):
        raise Stop('图表不是有效的 PNG 图片')
    pos, pixels, ended = 8, False, False
    while pos + 12 <= len(data):
        length = int.from_bytes(data[pos:pos + 4], 'big')
        kind, end = data[pos + 4:pos + 8], pos + length + 12
        if end > len(data) or zlib.crc32(data[pos + 4:end - 4]) != int.from_bytes(data[end - 4:end], 'big'):
            raise Stop('图表 PNG 数据不完整')
        if kind == b'IDAT' and length: pixels = True
        pos = end
        if kind == b'IEND':
            ended = length == 0
            break
    if not (ended and pixels and pos == len(data)): raise Stop('图表 PNG 数据不完整')
    first = report / 'exported-chart.png'
    if stage == 'saved': first.write_bytes(data)
    elif not first.is_file() or first.read_bytes() != data: raise Stop('重开后的图表文件与保存时不同')
    return f'图表 PNG 共 {len(data)} 字节'

def focused_input_top(field, expected):
    if not field or field['id'] != expected or field['attrs'].get('focused') not in (True, 'true'):
        raise Stop('点过的输入框没有保持焦点：' + expected)
    x, y, w, h = field['rect']
    if min(overlap(field['seen'], [x + w / 2, y + h / 2, 1, 1])[2:]) <= 0:
        raise Stop('输入框中心已移出可见区域：' + expected)
    return y

def earlier_page53(phone, scene, index):
    """Only the public list and visible row text are used. Drag the finger down to read older replies."""
    if (scene.get('longHistory53') is not True or type(index) is not int or not 1 <= index < 132):
        raise Stop('翻旧消息仅用于 132 轮的独立升级验收')
    seed_options(scene, False)
    previous = 133
    phone.look()
    for attempt in range(15):
        holder = find(phone.nodes, {'id': 'eta-chat-message-list'}, True)
        if not holder: raise Stop('正式聊天列表不在屏幕上')
        x, y, width, height = holder['seen']
        numbers, complete = {}, set()
        for node in phone.nodes:
            hit = re.fullmatch('旧版提问([0-9]{3})', node['text'])
            if not hit or not visible(node): continue
            inside = overlap(node['seen'], holder['seen'])
            if min(inside[2:]) <= 1: continue
            number = int(hit.group(1))
            if number in numbers: raise Stop('翻页后同一问题出现两次：' + str(number))
            numbers[number] = inside[1]
            if inside[3] >= node['rect'][3] - 1: complete.add(number)
        ordered = sorted(numbers, key=numbers.get)
        if not ordered or ordered != list(range(ordered[0], ordered[-1] + 1)):
            raise Stop('旧消息缺失或次序错误：' + str(ordered))
        if ordered[0] > previous: raise Stop('向上翻页时跳回了后面的消息：' + str(ordered))
        previous = ordered[0]
        if index in complete:
            # Keep both sides of the SQL page boundary on screen together.
            if index == 4 and 5 not in complete: raise Stop('读到第 4 轮时第 5 轮已跳出屏幕')
            return '当前可见问题：' + str(ordered)
        if index > ordered[-1] or attempt == 14: break
        distance = min(112, height * .22) if previous - index <= 3 else height * .68
        speed = 320 if previous - index <= 3 else 1250
        cx, cy = x + width * .45, y + height / 2
        phone.look('uitest uiInput swipe %d %d %d %d %d >/dev/null; sleep 0.5; ' %
                   (cx, cy - distance / 2, cx, cy + distance / 2, speed))
    raise Stop('未在聊天列表中看到旧版提问%03d' % index)

def do(phone, scene, step, report):
    if 'scrollEarlier53' in step: return earlier_page53(phone, scene, step['scrollEarlier53'])
    if 'expectStorageFiles' in step:
        import task_samples
        try: samples = task_samples.files(scene, step['expectStorageFiles'])
        except ValueError as error: raise Stop(str(error)) from None
        for name, size in samples.items():
            path = FILES + '/' + name
            if size is None:
                actual = phone.sh(f'test -d {FILES} && test ! -e {path} && echo absent')
                if actual != 'absent': raise Stop('清理后仍有样本文件')
            elif phone.sh(f'wc -c < {path}').strip() != str(size):
                raise Stop('样本文件字节数不符')
        return '已核对独立安装包中的任务证据、生成图和诊断文件'
    if 'expectTaskPermission' in step:
        import task_samples
        try: expected = task_samples.permission_witness(scene, step['expectTaskPermission'])
        except ValueError as error: raise Stop(str(error)) from None
        if phone.sh(f'cat {FILES}/pang-trial-task-notification 2>/dev/null') != expected:
            raise Stop('通知设置或授权没有按预期调用')
        return '已核对通知系统替身的调用记录'
    if 'expectImageOutput' in step: return verify_image_output(phone, scene, step['expectImageOutput'])
    scale = 160 / scene.get('screen', {}).get('density', 320)  # 场景里的偏移按预览的 2 倍密度写，模拟器是 1 倍
    if 'expectTrialBackup' in step: return verify_trial_backup(phone, scene, step['expectTrialBackup'])
    if 'expectTrialChart' in step: return verify_trial_chart(phone, scene, step['expectTrialChart'], report)
    if 'expectChatRequests' in step:
        actual = chat_requests(report) - phone.initial_chat_requests
        if actual != step['expectChatRequests']:
            raise Stop(f"模型服务收到 {actual} 次对话请求，预期 {step['expectChatRequests']} 次")
        return f'模型服务收到 {actual} 次对话请求'
    elif 'wait' in step: time.sleep(step['wait'])
    elif 'waitFor' in step or 'expect' in step:
        target = step.get('waitFor') or step.get('expect'); end = time.time() + step.get('timeout', 8) + 4
        while True:
            phone.look()
            hit = find(phone.nodes, target)
            if hit: return '' if visible(hit) else '在屏幕外'
            if time.time() > end: raise Stop('没等到：' + json.dumps(target, ensure_ascii=False))
            time.sleep(0.2)
    elif 'expectMissing' in step:
        time.sleep(0.4); phone.look()
        # 「不该还在」从严：只是被框裁掉、其实还画着的，也算还在。
        if find([dict(n, seen=n['drawn']) for n in phone.nodes], step['expectMissing'], True): raise Stop('不该还在：' + json.dumps(step['expectMissing'], ensure_ascii=False))
    elif any(k in step for k in ACTIONS):
        phone.look(); target = step.get('tap') or step.get('longPress')
        for _ in range(8):  # 侧栏、面板还在滑进来时等一等，最多两秒
            if not target or find(phone.nodes, target, True) or not find(phone.nodes, target): break
            time.sleep(0.25); phone.look()
        for _ in range(8):  # 页面还在切换时，人会等它停稳再点：连续两次看到它在同一个位置才点
            if not target: break
            hit = find(phone.nodes, target, True); time.sleep(0.25); phone.look()
            again = find(phone.nodes, target, True)
            if not hit or not again or hit['rect'] == again['rect']: break
        note = ''
        if phone.keyboard and ('back' in step or target and find(phone.nodes, target) and not find(phone.nodes, target, True)):
            under = 'back' not in step; phone.hide_keyboard()  # 和人一样：键盘开着时第一下返回只收键盘
            if under: note = '被键盘挡住，先收了键盘'
        phone.field = target if 'tap' in step else None
        before = json.dumps(phone.tree, sort_keys=True); command = act(phone, step, scale)
        phone.look(f'{command} >/dev/null; sleep {step.get("settle", 0.8)}; ')
        if step.get('expectChange', True) and json.dumps(phone.tree, sort_keys=True) == before:
            phone.look('sleep 0.8; ')  # 机器忙时界面会晚一点才变，再看一眼；还是没变才算没反应
            if json.dumps(phone.tree, sort_keys=True) == before: raise Stop('做完这一步，界面没有任何变化')
        return note
    elif 'type' in step:
        phone.look()
        if not phone.spot: raise Stop('先点输入框再输入')
        def field():  # 键盘弹出后输入框会往上挪，先按点它时的写法找，找不到再按位置找
            aimed = find(phone.nodes, phone.field, True) if phone.field else None
            if aimed and aimed['type'] in FIELDS: return aimed
            return next((n for n in phone.nodes if n['type'] in FIELDS and visible(n) and overlap(n['seen'], [*phone.spot, 1, 1])[2] > 0), None)
        before = field(); old = before['text'] if before else ''; spot = center(before) if before else phone.spot
        # inputText 会再点一次坐标。场景明确要求在已聚焦的框内打字时，先核对
        # 原点击目标、可见区域和焦点，再直接发按键。失焦或被键盘遮住就报错。
        expected = scene.get('typeIntoFocusedField')
        focused = expected and phone.field and phone.field.get('id') == expected
        if focused: top = focused_input_top(before, expected)
        phone.look(('uitest uiInput text %s' % shlex.quote(step['type']) if old or focused else 'uitest uiInput inputText %d %d %s' % (*spot, shlex.quote(step['type']))) + ' >/dev/null; sleep 0.6; ')
        after = field(); new = after['text'] if after else ''
        if focused: end_top = focused_input_top(after, expected)
        # 系统的注入工具靠 Ctrl+V 贴字，偶尔把 V 也敲进去；这是工具的错，退格重输一次，再错就如实报。
        if after and len(new) == len(old) + len(step['type']) + 1 and new.replace('V', '', 1).replace('v', '', 1).lower() in (old + step['type']).lower().replace('v', '', 1):
            phone.look('i=0; while [ $i -lt %d ]; do uitest uiInput keyEvent 2055 >/dev/null; i=$((i+1)); done; ' % len(new) if len(new) <= 80 else '')
            phone.look('uitest uiInput text %s >/dev/null; sleep 0.8; ' % shlex.quote(old + step['type'])); return '注入工具多敲了一个 V，已重输'
        if focused: return f'焦点在 {expected}，输入框顶部 {top} → {end_top}，键盘高度 {phone.keyboard}，未重复点按'
    elif 'key' in step:
        if step['key'] != 'End': raise Stop('不认识的按键')
        phone.look('uitest uiInput keyEvent 2082 >/dev/null; sleep 0.3; ')
    elif 'homeWant' in step:
        if device_page(scene) != 'pages/Index':
            raise Stop('只可从正式首页接收启动事件')
        command = home_want(step['homeWant'])
        phone.look()
        if 'start ability successfully' not in phone.sh(command):
            raise Stop('无法向 PANG 发送首页启动事件')
        phone.spot = phone.field = None
        phone.look()
    elif 'hideKeyboard' in step:  # 键盘开着就收起来，没开就什么都不做
        phone.look(); phone.hide_keyboard()
    elif 'scrollTo' in step:  # 和人一样：东西在屏幕外，就往那边滑到看得见为止
        target = step['scrollTo']; phone.look()
        for _ in range(14):
            if find(phone.nodes, target, True): return ''
            holder = find(phone.nodes, target['within'], True) if 'within' in target else None
            node = find(phone.nodes, target) or beyond(phone.nodes, target, holder)
            box = node['box'] if node else holder['seen'] if holder else (0, 0, phone.width, phone.height)  # 在它自己的框里滑，不碰框外的按钮
            whole = tuple(box) == (0, 0, phone.width, phone.height)
            x, y = box[0] + box[2] / 2, box[1] + box[3] * (0.55 if whole else 0.5); dx, dy = 0, -1
            if node:
                left, top, w, h = node['rect']; cx, cy = left + w / 2, top + h / 2
                if (cx < box[0] or cx > box[0] + box[2]) and box[1] < cy < box[1] + box[3]: y, dx, dy = cy, (1 if cx < box[0] else -1), 0
                elif cy < box[1]: dy = 1
            span = (box[2] if dx else box[3]) * (0.18 if whole else 0.3)
            phone.look('uitest uiInput swipe %d %d %d %d 900 >/dev/null; sleep 0.9; ' % (x - dx * span, y - dy * span, x + dx * span, y + dy * span))
        raise Stop('滑了很多次还是看不到：' + json.dumps(target, ensure_ascii=False))
    elif 'restart' in step: phone.launch(scene, fresh=False)  # 数据留着，进程换新的：重启恢复就看这一步
    elif 'background' in step:  # 回桌面待一会儿再回来，中途不点任何东西
        phone.look(); phone.sh('uitest uiInput keyEvent Home'); time.sleep(float(step['background'])); phone.sh(f'aa start -b {APP} -a EntryAbility'); time.sleep(1.5); phone.look()
    elif 'screenshot' in step: time.sleep(0.5); phone.look(); phone.shot(report / (step['screenshot'] + '.jpeg'))
    elif 'dump' in step: phone.look(); phone.shot(report / (step['dump'] + '.jpeg')); (report / (step['dump'] + '-elements.txt')).write_text('\n'.join(listing(phone.nodes)) + '\n')
    else: raise Stop('不认识的一步：' + json.dumps(step, ensure_ascii=False))

def play(phone, path, out):
    scene = json.loads(Path(path).read_text()); report = out / scene['name']; report.mkdir(parents=True, exist_ok=True)
    began, steps, failure = time.time(), [], ''
    try:
        phone.spot = phone.field = None
        if any('expectChatRequests' in step for step in scene['steps']):
            phone.initial_chat_requests = chat_requests(report)
        phone.launch(scene)
    except Stop as error: failure = str(error); steps.append({'step': 0, 'action': '打开', 'ok': False, 'error': failure})
    if not failure:
        for index, step in enumerate(scene['steps'], 1):
            if time.time() - began > 300: failure = f'第 {index} 步前已经用了五分钟，不正常'; break
            if step.get('only') == 'preview': continue
            error = note = ''
            try: note = do(phone, scene, step, report) or ''
            except Stop as stop: error = str(stop)
            steps.append({'step': index, 'action': json.dumps(step, ensure_ascii=False), 'ok': not error, 'error': error, 'note': note})
            if error and not step.get('continueOnFailure'): failure = f'第 {index} 步 {steps[-1]["action"]}：{error}'; break
            if error: failure = failure or f'第 {index} 步：{error}'
    seen = phone.errors() if phone.pid else []
    if seen and not failure: failure = '应用报错：' + seen[0]
    phone.shot(report / ('结尾.jpeg' if not failure else '没走通.jpeg'))
    if failure:
        (report / '没走通-界面.txt').write_text('\n'.join(listing(phone.nodes)) + '\n')
        (report / '没走通-日志.txt').write_text('\n'.join(seen) + '\n' + phone.faults() + '\n' + phone.sh('tail -n 200 /data/local/tmp/pang.log'))
    whole = scene['page'] == 'pages/FoundationPreview' or scene.get('devicePage') == 'pages/Index'
    result = {'name': scene['name'], 'page': scene.get('devicePage', scene['page']), 'kind': '整机' if whole else '部件', 'ok': not failure, 'why': failure, 'done': sum(s['ok'] for s in steps), 'steps': sum(s.get('only') != 'preview' for s in scene['steps']), 'offscreen': sum(s.get('note') == '在屏幕外' for s in steps), 'covered': sum(s.get('note', '').startswith('被键盘') for s in steps), 'seconds': round(time.time() - began, 1)}
    (report / 'result.json').write_text(json.dumps({**result, 'detail': steps}, ensure_ascii=False, indent=1))
    print(('PASS ' if result['ok'] else 'FAIL ') + f"{result['kind']} {result['name']} {result['done']}/{result['steps']} {result['seconds']}s  {failure}", flush=True)
    return result

def main(root, size, scenes):
    root = Path(root); out = root / 'report' / 'scenes'; out.mkdir(parents=True, exist_ok=True)
    width, height = map(int, size.split('x')); phone = Phone(width, height); results = []
    phone.boot(); phone.install(root / 'pang-native.hap')
    (root / 'report' / f'guest-{size}.txt').write_text(phone.sh(f'param get const.product.software.version; uitest uiInput help; ls -ld {FILES}; getenforce; id'))
    try:
        for scene in scenes: results.append(play(phone, scene, out))
    except Dead as gone: print(f'停止：{gone}，还剩 {len(scenes) - len(results)} 个场景没跑', flush=True); scenes = [*scenes, None]
    (root / 'report' / f'probe-{size}.txt').write_text(phone.sh(f'cat {FILES}/pang-probe.txt'))
    (root / 'report' / f'results-{size}.json').write_text(json.dumps(results, ensure_ascii=False, indent=1))
    return len(results) == len(scenes) and all(r['ok'] for r in results)

if __name__ == '__main__': sys.exit(0 if main(sys.argv[1], sys.argv[2], sys.argv[3:]) else 1)
