#!/usr/bin/env python3
"""从电脑这边用 hdc 点模拟器里的「试一试」，把每一步看到的字和截图留下来。
只连隔离命名空间里的 127.0.0.1:55555，不碰真手机。"""
import json, os, re, subprocess, sys, time
from pathlib import Path

ROOT = Path(sys.argv[1]); REPORT = ROOT / 'report'; HDC = os.environ['HDC']; KEY = '127.0.0.1:55555'
MAIN, BALL = 'com.example.harmonyagent', 'com.example.harmonyagent.ball'
AWAY = int(os.environ.get('TRIAL_AWAY_SECONDS', '90'))
results = []

def hdc(*args, timeout=40):
    try:
        out = subprocess.run([HDC, *args], capture_output=True, text=True, timeout=timeout, errors='replace')
        return (out.stdout + out.stderr).strip()
    except subprocess.TimeoutExpired:
        return 'TIMEOUT'
def sh(command, timeout=40): return hdc('-t', KEY, 'shell', command, timeout=timeout)
def note(name, ok, detail=''):
    results.append({'name': name, 'ok': ok, 'detail': detail})
    print(('PASS ' if ok else 'FAIL ') + name + ('  ' + detail.replace('\n', ' / ') if detail else ''), flush=True)
def shot(name):
    sh('rm -f /data/local/tmp/ci.jpeg; snapshot_display -f /data/local/tmp/ci.jpeg')
    hdc('-t', KEY, 'file', 'recv', '/data/local/tmp/ci.jpeg', str(REPORT / (name + '.jpeg')))
    # 截图会叫出「问这张图」的胶囊，五秒后自己收起。等它走了再点，不然会点到它。
    time.sleep(6)
def nodes():
    sh('rm -f /data/local/tmp/ci.json; uitest dumpLayout -p /data/local/tmp/ci.json')
    raw = sh('cat /data/local/tmp/ci.json')
    try: root = json.loads(raw[raw.index('{'):])
    except ValueError: return []
    found, stack = [], [root]
    while stack:
        n = stack.pop(); a = n.get('attributes', {}); stack.extend(reversed(n.get('children', [])))
        box = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds', ''))
        if box and a.get('visible') != 'false':
            l, t, r, b = map(int, box.groups())
            if r - l > 2 and b - t > 2: found.append({**a, 'box': (l, t, r, b)})
    return found
def words(tree=None): return [n['text'] for n in (nodes() if tree is None else tree) if n.get('text')]
# 模拟器是英文界面；页面标题和按钮跟着系统语言走。
ENGLISH = {'会话历史': 'Conversation history', '设置': 'Settings', '试一试': 'Try it out', '报告已复制': 'Report copied', '允许': 'Allow'}
def match(n, want):
    seen = (n.get('text'), n.get('description'), n.get('id'), n.get('key'), n.get('accessibilityText'))
    return want in seen or ENGLISH.get(want, want) in seen
def find(want, seconds=20):
    end = time.time() + seconds
    while True:
        hit = next((n for n in nodes() if match(n, want)), None)
        if hit or time.time() > end: return hit
        time.sleep(1)
def tap(want, seconds=20):
    n = find(want, seconds)
    if not n: raise RuntimeError('找不到：' + want + '；屏幕上有：' + ' | '.join(words())[:600])
    l, t, r, b = n['box']; sh(f'uitest uiInput click {(l + r) // 2} {(t + b) // 2}'); time.sleep(1)
def wait_text(pattern, seconds):
    end = time.time() + seconds; last = []
    while time.time() < end:
        last = words()
        hit = [w for w in last if re.search(pattern, w)]
        if hit: return hit
        time.sleep(2)
    raise RuntimeError('没等到 ' + pattern + '；屏幕上有：' + ' | '.join(last)[:900])
def scroll(up=True): sh('uitest uiInput swipe 180 560 180 220 600' if up else 'uitest uiInput swipe 180 260 180 620 600'); time.sleep(1.5)
def scroll_to(want, tries=6, up=True):
    for _ in range(tries):
        n = find(want, 1)
        if n and n['box'][3] < 690 and n['box'][1] > 60: return n
        scroll(up)
    raise RuntimeError('滑不到：' + want + '；屏幕上有：' + ' | '.join(words())[:600])
def wake(): sh('power-shell wakeup; power-shell setmode 602'); time.sleep(2); sh('uitest uiInput swipe 180 650 180 100 2000'); time.sleep(2)
def step(name, action):
    try:
        detail = action(); note(name, True, detail or '')
    except Exception as error:  # noqa: BLE001 每一步都要留下结果，再接着看后面的
        note(name, False, str(error))
    shot('%02d' % len(results))
    if not results[-1]['ok']: (REPORT / ('%02d-tree.json' % len(results))).write_text(json.dumps(nodes(), ensure_ascii=False, indent=1))
    return results[-1]['ok']

def boot():
    end = time.time() + 600
    while time.time() < end:
        hdc('tconn', KEY)
        if 'true' in sh('param get bootevent.boot.completed', 10): break
        time.sleep(5)
    else: raise RuntimeError('没开完机')
    time.sleep(8); wake()
    info = {k: sh(c) for k, c in {
        'port': 'param get persist.hdc.port; netstat -ltn', 'net': 'ifconfig', 'id': 'id', 'os': 'param get const.product.software.version; param get const.ohos.apiversion',
        'settings': 'bm dump -a | grep -i settings'}.items()}
    (REPORT / 'guest.json').write_text(json.dumps(info, ensure_ascii=False, indent=2))
    return info['os'].replace('\n', ' ')
def install(hap, bundle):
    out = hdc('-t', KEY, 'install', '-r', str(ROOT / hap), timeout=120)
    if 'successfully' not in out: raise RuntimeError(out[-500:])
    return 'install bundle successfully'
def launch(bundle):
    out = sh(f'aa start -b {bundle} -a EntryAbility'); time.sleep(6)
    if 'successfully' not in out: raise RuntimeError(out)
    pid = sh('pidof ' + bundle)
    if not pid.strip().isdigit() and not re.search(r'\d', pid): raise RuntimeError('打开后就没了；' + sh('ls -t /data/log/faultlog/faultlogger | head -3'))
    return 'pid ' + pid
def press(box): l, t, r, b = box; sh(f'uitest uiInput click {(l + r) // 2} {(t + b) // 2}'); time.sleep(2)
def buttons(top, bottom):
    return sorted((n['box'] for n in nodes() if n.get('type') == 'Button' and top <= n['box'][1] and n['box'][3] <= bottom), key=lambda b: b[0])
def to_trial():
    # 控件树里没有读屏文字，左上角只有图标的菜单按位置点。
    # 新装的先停在「开始使用」引导页，它的返回键和菜单在同一个位置，先走完引导。
    if find('onboarding-finish', 4): tap('onboarding-finish')
    menu = buttons(39, 100)
    if not menu: raise RuntimeError('没有左上角菜单')
    press(menu[0]); shot('drawer')
    # 手机宽度下「设置」只有图标，没有字，按编号找；宽屏才有字。
    entry = next((w for w in ('eta-settings-open', '设置') if find(w, 4)), None)
    if not entry: raise RuntimeError('侧栏没打开；屏幕上有：' + ' | '.join(words())[:300])
    tap(entry); shot('settings'); scroll_to('pang-settings-category-PhoneTasks'); tap('pang-settings-category-PhoneTasks'); scroll_to('试一试'); tap('试一试')
    return ' | '.join(words())[:200]
def address():
    guest = json.loads((REPORT / 'guest.json').read_text())
    port = '55555' if ':55555' in guest['port'] else (re.findall(r':(\d{4,5})\s', guest['port']) or ['5555'])[0]
    ips = [i for i in re.findall(r'inet addr:([\d.]+)', guest['net']) if not i.startswith('127.')]
    return (ips[0] if ips else '127.0.0.1') + ':' + port
def bad_address():
    tap('pang-trial-link'); return wait_text('请照无线调试页填写|Enter it as shown', 8)[0]
def link():
    n = find('pang-trial-address'); l, t, r, b = n['box']
    sh(f"uitest uiInput inputText {(l + r) // 2} {(t + b) // 2} {address()}"); time.sleep(2)
    sh('uitest uiInput keyEvent 2054'); time.sleep(1)
    tap('pang-trial-link')
    end = time.time() + 150; lines = []
    while time.time() < end:
        tree = nodes(); lines = [w for w in words(tree) if '地址：' in w]
        dialog = next((n for n in tree if n.get('text') in ('允许', '始终允许', '确定', 'Allow', 'OK')), None)
        if dialog: l, t, r, b = dialog['box']; shot('trust-dialog'); sh(f'uitest uiInput click {(l + r) // 2} {(t + b) // 2}')
        elif lines and not any(re.search('正在连|请在手机', w) for w in lines): break
        time.sleep(2)
    if not any('✓' in w for w in lines): raise RuntimeError(' / '.join(lines))
    return ' / '.join(lines)
def operate():
    scroll_to('pang-trial-act'); tap('pang-trial-act')
    # 先等它自己跑完回来（按钮恢复可点），中途不碰屏幕；结果在按钮下面，要往上滑才看得全。
    time.sleep(12); end = time.time() + 120
    while time.time() < end:
        button = next((n for n in nodes() if n.get('id') == 'pang-trial-act' or n.get('key') == 'pang-trial-act'), None)
        if button and button.get('enabled') == 'true': break
        time.sleep(3)
    scroll(); wait_text('回到 PANG：', 10)
    lines = [w for w in words() if re.match('[✓✕·] ', w)]
    if any(w.startswith('✕') for w in lines): raise RuntimeError(' / '.join(lines))
    return ' / '.join(lines)
def background():
    scroll_to('pang-trial-back'); tap('pang-trial-back'); time.sleep(4)
    agree = find('允许', 3)
    if agree: tap('允许'); time.sleep(3)
    shot('back-started')
    (REPORT / 'task.txt').write_text(sh('hilog -x | grep -iE "bgtask|continuous|bgmode" | tail -80; bm dump -a | grep -i background; hidumper -s 1903 -a -C', 60))
    sh('uitest uiInput keyEvent Home'); time.sleep(AWAY); shot('back-home')
    sh('uitest uiInput keyEvent 18'); time.sleep(5); (REPORT / 'screen.txt').write_text(sh('hidumper -s 3301 -a -a | head -30; hilog -x | grep -iE "SCREEN_OFF|SCREEN_LOCKED" | tail -30', 60)); time.sleep(AWAY)
    wake(); launch(MAIN)
    scroll_to('pang-trial-back'); tap('pang-trial-back'); time.sleep(3)
    text = next((w for w in words() if w.startswith('后台：')), '')
    (REPORT / 'background.txt').write_text(text)
    if '结束：你点了结束' not in text or '切到后台：' not in text or '锁屏：' not in text: raise RuntimeError(text or ' | '.join(words())[:600])
    return text
def copy():
    scroll_to('pang-trial-copy'); tap('pang-trial-copy'); return wait_text('报告已复制|Report copied', 8)[0]
def ball():
    launch(BALL); lines = []
    tap('1. 显示闪控球'); time.sleep(3); shot('ball-shown')
    if find('2. 换文字', 2): tap('2. 换文字')
    sh('uitest uiInput keyEvent Home'); time.sleep(4); shot('ball-home')
    # 球停在右上角（两行字的中间），点它应该回到试验页。
    sh('uitest uiInput click 324 116'); time.sleep(4); shot('ball-tapped'); back = bool(find('2. 换文字', 3))
    if not back: launch(BALL)
    text = next((w for w in words() if '秒）' in w), '')
    if not text or '✕' in text or '✓ 点球回到应用' not in text: raise RuntimeError(text or '没有结果')
    return text
def ball_close():
    scroll_to('4. 关掉闪控球'); tap('4. 关掉闪控球'); time.sleep(6)
    text = next((w for w in words() if '秒）' in w), '').splitlines()
    if not text or '✓ 关掉' not in text[-1]: raise RuntimeError(text[-1] if text else '没有结果')
    return text[-1]

def front(): return next((n['bundleName'] for n in nodes() if n.get('bundleName') and n['bundleName'] != 'com.ohos.sceneboard' and n.get('abilityName')), '')
def type_into(want, text):
    n = find(want)
    if not n: raise RuntimeError('没有输入框 ' + want + '；屏幕上有：' + ' | '.join(words())[:300])
    l, t, r, b = n['box']; sh(f"uitest uiInput inputText {(l + r) // 2} {(t + b) // 2} '{text}'"); time.sleep(2)
def home():
    # 关掉重开，直接落在对话页。底下的页面也在控件树里，光看有没有输入框分不清在哪一页。连接要靠应用自己接回来。
    sh('aa force-stop ' + MAIN); time.sleep(1); launch(MAIN)
    if not find('eta-composer', 10): raise RuntimeError('没有对话页；屏幕上有：' + ' | '.join(words())[:300])
def phone_link():
    # 设置 › 权限与安全 › 权限页最上面的卡片。
    home(); tap('eta-history-open')
    tap('eta-settings-open'); scroll_to('pang-settings-category-Permissions'); tap('pang-settings-category-Permissions'); shot('phone-permissions')
    tap('pang-settings-row-ui_permission_health_3048bb')
    if not find('phone-link-connect', 6): raise RuntimeError('没有连接卡片；屏幕上有：' + ' | '.join(words())[:500])
    shot('phone-card'); scroll_to('phone-link-address'); type_into('phone-link-address', address()); sh('uitest uiInput keyEvent 2054'); time.sleep(1)
    scroll_to('phone-link-connect'); tap('phone-link-connect'); end = time.time() + 90
    while time.time() < end and not find('phone-link-forget', 2): pass
    lines = words()
    if not find('phone-link-forget', 2): raise RuntimeError('没连上：' + ' | '.join(lines)[:500])
    shot('phone-ready'); return ' | '.join(lines)[:400]
def model_log(): path = REPORT / 'phone-model.log'; return path.read_text() if path.exists() else ''
def screens(log): return re.findall(r'现在的屏幕（([^）]*)）', log)
def on_settings(log): return any('settings' in name.lower() or '设置' in name for name in screens(log))
def ask_phone(text, until, wait=150, again=False):
    """发一句话，然后只看假模型的记录，不读界面：PANG 正在用同一个系统工具看屏幕，两边一起读会互相打断。"""
    if again: launch(MAIN)  # 同一个对话接着说，手机停在上次那一屏
    else: fresh_settings(); home()
    before = len(model_log()); type_into('eta-composer', text); time.sleep(1)
    tap('eta-send'); end = time.time() + wait; quiet = time.time(); size = 0; pid = sh('pidof ' + MAIN).split(' ')[0]
    while time.time() < end and not until(model_log()[before:]):
        time.sleep(1); now = len(model_log())
        if now != size: size = now; quiet = time.time()
        elif time.time() - quiet > 8:  # 假模型八秒没动静：记下这时的连接、进程和系统说的话，不读界面
            quiet = time.time()
            with open(REPORT / 'phone-quiet.txt', 'a') as file:
                file.write(f'== {text} {time.strftime("%H:%M:%S")}\n' + sh(f"date; cat /proc/net/tcp | head -40; cat /proc/{pid}/cgroup; grep -E 'State|Threads' /proc/{pid}/status; cat /proc/{pid}/wchan; ps -ef | grep -c .", 20) + '\n')
                file.write(sh(f"hilog -x -P {pid} | tail -150; hilog -x | grep -iE 'netmanager|netsys|bgtask|suspend|freez|standby|netstack|ethernet|dhcp|netdetect' | grep -v 'ExecuteCommand' | tail -80", 30)[-40000:] + '\n')
    return before
def story(log): return ' → '.join(dict.fromkeys(screens(log))) + '；' + ' '.join(re.findall(r'  回 (.*)', log))
def phone_done(text, wait=150):
    before = ask_phone(text, lambda log: '工具结果' in log, wait); log = model_log()[before:]; time.sleep(4)
    ended = front(); shot(text + '-phone'); launch(MAIN); time.sleep(3); shot(text + '-back')
    said = next((w for w in words() if 'phone-result' in w), '')
    if not on_settings(log) or 'phone-result ok' not in said: raise RuntimeError(f'{story(log)}；最后：{(said or " | ".join(words()))[:500]}')
    return f'{story(log)}；做完时前台是 {ended}；{said[:200]}'
def phone_takeover():
    # 第一屏看到设置、模型正慢慢想的时候回到 PANG，应该停在原地。
    before = ask_phone('phone-takeover', on_settings); launch(MAIN); shot('phone-paused')
    bar = find('phone-bar-text', 5)
    if not bar: raise RuntimeError(f'{story(model_log()[before:])}；回到 PANG 没有操作条：' + ' | '.join(words())[:400])
    told = bar.get('text', ''); time.sleep(12); held = front(); steps = model_log()[before:].count('一步')
    if held != MAIN: raise RuntimeError(f'{told}；暂停以后还是切到了 {held}')
    tap('phone-bar-toggle'); end = time.time() + 120
    while time.time() < end and '工具结果' not in model_log()[before:]: time.sleep(1)
    log = model_log()[before:]; time.sleep(4); shot('phone-takeover-phone'); launch(MAIN); time.sleep(3); shot('phone-takeover-back')
    said = next((w for w in words() if 'phone-result' in w), '')
    if 'phone-result ok' not in said: raise RuntimeError(f'{told}；{story(log)}；最后：{(said or " | ".join(words()))[:400]}')
    return f'{told}；暂停时停在 PANG，走到第 {steps} 屏；继续后 {story(log)}；{said[:160]}'
def phone_paused():
    before = ask_phone('phone-takeover', on_settings); launch(MAIN)
    if not find('phone-bar-text', 5): raise RuntimeError('回到 PANG 没有操作条：' + ' | '.join(words())[:400])
    return before
def phone_stop():
    before = phone_paused(); tap('phone-bar-stop'); time.sleep(3); asked = model_log()[before:].count('一步'); shot('phone-stopped'); time.sleep(10)
    more = model_log()[before:].count('一步') - asked
    if find('phone-bar-text', 1) or front() != MAIN or more: raise RuntimeError(f'停止以后又问了 {more} 次，前台 {front()}；' + ' | '.join(words())[:400])
    if not find('eta-composer', 3): raise RuntimeError('停止以后没有输入框：' + ' | '.join(words())[:400])
    return '停止后操作条收起，13 秒里没有再问模型，也没有再切走'
def phone_more():
    before = phone_paused(); type_into('eta-composer', 'phone-more'); tap('eta-send'); shot('phone-more-queued'); tap('pang-chat-queue-steer-0'); end = time.time() + 60
    while time.time() < end and '补一句' not in model_log()[before:]: time.sleep(1)
    log = model_log()[before:]; time.sleep(4); launch(MAIN); time.sleep(3); shot('phone-more-back')
    if '补一句' not in log or 'phone-result ok' not in ' '.join(words()): raise RuntimeError(f'{story(log)}；' + ' | '.join(words())[:500])
    return re.search(r'补一句.*', log).group(0)
def phone_confirm():
    # 第一次应该拦下来先问，手机停在原处；用户再说一句，同一个动作才放行。
    before = ask_phone('phone-send', lambda log: 'USER_CONFIRMATION_REQUIRED' in log); log = model_log()[before:]; time.sleep(3); shot('phone-send-held'); launch(MAIN); time.sleep(3); shot('phone-send-ask')
    if 'USER_CONFIRMATION_REQUIRED' not in log: raise RuntimeError('没有先问：' + story(log) + '；' + log[-900:])
    before = ask_phone('phone-send yes', lambda log: len(re.findall('  工具结果', log)) >= 2, again=True); log = model_log()[before:]; time.sleep(3); shot('phone-send-done'); launch(MAIN); time.sleep(3); shot('phone-send-back')
    if not re.search(r'工具结果 \{"ok":true(?!.*工具结果)', log, re.S) or 'phone-result ok' not in ' '.join(words()): raise RuntimeError('确认以后没有做：' + story(log) + '；' + log[-900:])
    return '第一次拦下并问用户，确认后照着截图点了发送键；' + story(log)
def phone_records():
    home(); tap('eta-history-open'); tap('eta-settings-open'); scroll_to('pang-settings-category-Permissions'); tap('pang-settings-category-Permissions')
    tap('pang-settings-row-safety_title'); shot('phone-safety'); scroll_to('safety-timeline', 12); tap('safety-timeline'); time.sleep(2); shot('phone-timeline')
    lines = words(); run = next((n for n in nodes() if str(n.get('id', '')).startswith('review-') and n.get('id') != 'review-keep'), None)
    if not run: raise RuntimeError('没有复盘记录：' + ' | '.join(lines)[:400])
    press(run['box']); time.sleep(2); shot('phone-review')
    if not find('review-final', 5): raise RuntimeError('复盘打不开：' + ' | '.join(words())[:300])
    return ' | '.join(lines)[:300]

def fresh_settings(): sh('uitest uiInput keyEvent Home; aa force-stop com.ohos.settings'); time.sleep(2)  # 下一步从设置首页开始，不接着上一步停的地方
def facts():
    """手机操作要用的几条系统命令到底回什么，原样留一份（模拟器里没有个人内容）。"""
    asks = ['uitest --version', 'uitest help', 'uitest uiInput help', 'uitest dumpLayout -h', 'snapshot_display -h', 'aa help', 'bm help', 'bm dump -h',
        'bm dump -a | head -60', 'bm dump -a -l | head -60', 'bm dump -n com.ohos.settings -l | head -20', 'bm dump -n com.ohos.settings | grep -iE "label|mainAbility|mainElement|entryModule" | head -30',
        'aa dump -a | head -60', 'param get const.product.software.version', 'param get const.ohos.apiversion', 'aa start -U https://example.com', 'base64 --help | head -5']
    text = ''.join(f'$ {ask}\n{sh(ask)}\n\n' for ask in asks)
    sh('uitest uiInput keyEvent Home'); time.sleep(2)
    sh('aa start -b com.ohos.settings -a com.ohos.settings.MainAbility'); time.sleep(5)
    def tree(name):
        sh('rm -f /data/local/tmp/ci.json; time uitest dumpLayout -p /data/local/tmp/ci.json')
        (REPORT / (name + '.json')).write_text(sh('cat /data/local/tmp/ci.json'))
    tree('layout-settings')
    box = next((n for n in nodes() if re.search('search|TextInput', n.get('type', ''), re.I)), None)
    if box:
        l, t, r, b = box['box']; sh(f'uitest uiInput click {(l + r) // 2} {(t + b) // 2}'); time.sleep(4); tree('layout-keyboard')
        # 点了以后设置会换到搜索页，输入框挪了位置，重新找一遍再写。
        for name, words_in in (('typed', 'wifi'), ('typed-hanzi', '你好 a'), ('typed-quote', "it's 100% ok")):
            box = next((n for n in nodes() if n.get('type') == 'SearchField'), None)
            if not box: text += name + '：没有搜索框\n'; continue
            l, t, r, b = box['box']; quoted = words_in.replace("'", "'\\''")
            text += words_in + ': ' + sh(f"uitest uiInput inputText {(l + r) // 2} {(t + b) // 2} '{quoted}'") + '\n'; time.sleep(3); tree('layout-' + name)
            text += '  -> ' + ' | '.join(n.get('type', '') + '=' + n.get('text', '') for n in nodes() if n.get('type') in ('SearchField', 'Search')) + '\n'
    (REPORT / 'facts.txt').write_text(text)
    shot('facts'); fresh_settings()
    return f'{len(text)} 字'

if step('开机', boot):
    step('系统命令的样子', facts)
    if step('安装 0.9.40', lambda: install('trial-main.hap', MAIN)) and step('打开', lambda: launch(MAIN)) and step('进试一试', to_trial):
        step('地址没填时提示', bad_address)
        if step('连手机自己', link): step('看和点', operate)
        step('切后台和锁屏', background)
        step('复制报告', copy)
        if step('连上手机（权限页）', phone_link):
            step('操作手机：进蓝牙页', lambda: phone_done('phone-look')); step('操作手机：搜索框打字', lambda: phone_done('phone-type'))
            step('操作手机：回来接管再继续', phone_takeover); step('操作手机：在后台一直做', lambda: phone_done('phone-long', 240)); step('操作手机：桌面长按、返回、往下滑', lambda: phone_done('phone-press'))
            step('操作手机：停止', phone_stop); step('操作手机：补一句', phone_more); step('操作手机：发送先问你', phone_confirm); step('操作记录和复盘', phone_records)
    step('闪控球：普通签名安装', lambda: install('trial-ball-normal.hap', BALL))
    if step('闪控球：带许可的签名安装', lambda: install('trial-ball-allowed.hap', BALL)): step('闪控球：显示、换字、点球回来', ball); step('闪控球：关掉', ball_close)
    (REPORT / 'faults.txt').write_text(sh('ls -t /data/log/faultlog/faultlogger | head; for f in $(ls -t /data/log/faultlog/faultlogger | grep harmonyagent | head -2); do head -80 /data/log/faultlog/faultlogger/$f; done'))
    (REPORT / 'hilog.txt').write_text(sh('hilog -x | grep -iE "harmonyagent|trial|BgTask|FloatingBall|floating_ball" | tail -400', 60))
summary = '| 步骤 | 结果 | 看到的 |\n| --- | --- | --- |\n' + ''.join(
    f"| {r['name']} | {'走通' if r['ok'] else '**没走通**'} | {r['detail'].replace(chr(10), '<br>').replace('|', '／')} |\n" for r in results)
(REPORT / 'summary.md').write_text(summary)
# 这两条是公开系统自己的规矩，结果照实写在表里，不算脚本失败：普通签名装不上；关球时系统认错了调用的进程。
KNOWN = ('闪控球：普通签名安装', '闪控球：关掉')
sys.exit(0 if all(r['ok'] or r['name'] in KNOWN for r in results) and len(results) > 3 else 1)
