#!/usr/bin/env python3
"""手机操作检查用的假模型：只听本机，照着屏幕上的字按写好的规则回。每次看到的屏幕和回的动作都记进报告（模拟器里没有个人内容）。"""
import base64, json, re, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

GOALS = {'phone-look': '打开系统设置，进蓝牙页，看开关是开还是关', 'phone-type': '在系统设置里搜 wifi', 'phone-takeover': '慢慢打开系统设置再进蓝牙页', 'phone-long': '在系统设置里挨个看五个页面',
    'phone-press': '在桌面长按设置图标，再打开设置往下滑', 'phone-send': '在设置搜索框写 pang 再点发送'}
MORE = 'phone-more'  # 做到一半补的一句

def text_of(message):
    content = message.get('content')
    if isinstance(content, str): return content
    return ' '.join(part.get('text', '') for part in content or [] if isinstance(part, dict))

PAGES = ['Bluetooth', 'WLAN', 'Home screen', 'Display', 'Sounds']
def picture_of(message):
    """这一步带的截图：真解得开的 JPEG 才算收到，回宽、高和字节数。"""
    for part in message.get('content') if isinstance(message.get('content'), list) else []:
        url = (part.get('image_url') or {}).get('url', '') if isinstance(part, dict) else ''
        raw = base64.b64decode(url.split(',', 1)[1]) if url.startswith('data:image/jpeg;base64,') else b''
        at = 2
        while raw[:2] == b'\xff\xd8' and at + 9 < len(raw) and raw[at] == 0xff:
            if raw[at + 1] in (0xc0, 0xc1, 0xc2): return int.from_bytes(raw[at + 7:at + 9], 'big'), int.from_bytes(raw[at + 5:at + 7], 'big'), len(raw)
            at += 2 + int.from_bytes(raw[at + 2:at + 4], 'big')

def act(prompt, picture=None):
    """连续操作里的一步：看目标、做过的、屏幕上的行，回一个 JSON 动作。"""
    done = max(map(int, re.findall(r'^(\d+)\. ', prompt.split('现在的屏幕')[0], re.M)), default=0); screen = prompt.split('现在的屏幕', 1)[-1]
    if '慢慢' in prompt and done >= 1: time.sleep(9)
    if '桌面长按' in prompt:
        icon = re.search(r'^(\d+) Settings$', screen, re.M)
        if done == 0: return {'long': int(icon.group(1))} if icon else {'stop': '桌面上没有设置图标'}
        if done == 1: return {'back': True}
        if done == 2: return {'open': 'Settings'}
        if done == 3: return {'scroll': 'down'}
        return {'done': '滑到下面了'} if re.search(r'Storage|Battery|Privacy|System|About|Apps', screen) or 'Bluetooth · ' not in screen else {'stop': '没有滑动'}
    if 'settings' not in screen.split('\n')[0].lower() and '设置' not in screen.split('\n')[0]:
        return {'open': 'Settings'} if done < 4 else {'stop': '打不开设置'}
    if '挨个看' in prompt:  # 离开 PANG 一直做下去：进一页、退回来、再进下一页，看后台久了连网和连接还在不在、翻页有没有看混
        at = done - 1
        if at >= 2 * len(PAGES): return {'done': f'{len(PAGES)} 个页面都看过了'}
        if at % 2: return {'back': True}
        row = re.search(rf'^(\d+) {PAGES[at // 2]}', screen, re.M); mixed = '__BackButton__' in screen
        return {'tap': int(row.group(1))} if row and not mixed else {'stop': ('两页混在一起了：' if mixed else '没找到：') + PAGES[at // 2]}
    if '再点发送' in prompt:
        if '点「发送」' in prompt: return {'done': '点过发送了'}
        if '写「pang」' in prompt:  # 照着截图点键盘右下角那个键：图右边补了黑边，横坐标按整张图算
            return {'xy': [round(914 * 360 / 720), 928], 'name': '发送'} if picture else {'stop': '没有收到截图'}
        box = re.search(r'^(\d+) 输入框', screen, re.M)
        return {'type': 'pang', 'into': int(box.group(1))} if box else {'stop': '没找到搜索框'}
    if '搜 wifi' in prompt:
        if '就是后面这张截图' in screen and '写「wifi」 → 写好了' in prompt:  # 这一屏太空，应用改发截图：假模型不会看图，只核对图真的到了
            return {'done': f'字写好了，截图也收到了，{picture[0]}×{picture[1]}'} if picture else {'stop': '说有截图，其实没有'}
        if re.search(r'输入框.*wifi', screen): return {'done': '搜索框里已经是 wifi'}
        if done >= 5: return {'stop': '字没有打进去'}
        box = re.search(r'^(\d+) 输入框', screen, re.M)
        return {'type': 'wifi', 'into': int(box.group(1))} if box else {'look': True}
    row = re.search(r'^(\d+) .*Bluetooth · (On|Off)', screen, re.M)
    if row: return {'tap': int(row.group(1))}
    if 'Bluetooth' in screen: return {'done': '已经在蓝牙页，看到了开关'}
    return {'scroll': 'down', 'until': 'Bluetooth'} if done < 6 else {'stop': '没找到蓝牙'}

class Handler(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'; spot = None
    def log_message(self, *args): pass
    def setup(self): super().setup(); self.note('新连接', str(self.client_address[1]))
    def parse_request(self):
        # 请求头一到就记：连上了没发、发了没收完、收完了没回，要分得开。
        ok = super().parse_request()
        if ok and self.command == 'POST': self.note('  收到请求头', f'{self.client_address[1]} 长度 {self.headers.get("Content-Length")}')
        return ok
    def note(self, title, value): print(time.strftime('%H:%M:%S'), title, value if isinstance(value, str) else json.dumps(value, ensure_ascii=False), '\n', flush=True)
    def answer(self, value):
        raw = json.dumps(value, ensure_ascii=False).encode()
        self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)
    def do_GET(self): self.answer({'data': [{'id': 'phone-fixture'}]})
    def reply(self, body, text='', call=None):
        message = {'role': 'assistant', 'content': text or None}
        if call: message['tool_calls'] = [call]
        reason = 'tool_calls' if call else 'stop'
        if not body.get('stream'):
            return self.answer({'id': 'fixture', 'choices': [{'index': 0, 'message': message, 'finish_reason': reason}]})
        delta = {'role': 'assistant', **({'content': text} if text else {}), **({'tool_calls': [{'index': 0, **call}]} if call else {})}
        raw = ''.join('data: ' + json.dumps({'id': 'fixture', 'choices': [{'index': 0, 'delta': d, 'finish_reason': r}]}, ensure_ascii=False) + '\n\n' for d, r in ((delta, None), ({}, reason))) + 'data: [DONE]\n\n'
        raw = raw.encode()
        self.send_response(200); self.send_header('Content-Type', 'text/event-stream'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers.get('Content-Length', 0))) or b'{}')
        rows = body.get('messages') or [{}]; names = [t.get('function', {}).get('name') for t in body.get('tools') or []]
        last = text_of(rows[-1])
        if not names and '现在的屏幕' in last:
            self.note('一步', last); seen = picture_of(rows[-1]); value = act(last, seen)
            if seen: self.note('  截图', f'{seen[0]}×{seen[1]}，{seen[2]} 字节')
            self.note('  回', value)
            return self.reply(body, json.dumps(value, ensure_ascii=False))
        said = next((text_of(row) for row in reversed(rows) if row.get('role') == 'user'), '')
        goal = next((key for key in GOALS if key in said), None)
        if names: self.note('主对话', f'{len(names)} 个工具，operate_screen {"在" if "operate_screen" in names else "不在"}，最后一条是 {rows[-1].get("role")}')
        if names and MORE in said:
            self.note('  补一句', f'最后一条是 {rows[-1].get("role")}，工具结果 {sum(row.get("role") == "tool" for row in rows)} 条'); return self.reply(body, 'phone-result ok 收到补的那一句')
        asked = max((i for i, row in enumerate(rows) if row.get('role') == 'user' and any(key in text_of(row) for key in GOALS)), default=-1)
        told = [text_of(row) for row in rows[asked + 1:] if row.get('role') == 'tool'] if asked >= 0 else []
        # 应用收到工具结果后还会让模型自查一遍，那时最后一条是用户角色，仍按同一个结果回。
        if told:
            last = told[-1]
            fresh = any(row.get('role') == 'tool' for row in rows[-2:])
            if fresh: self.note('  工具结果', last[:2500])
            # 连续操作停在「发送」前面，把位置交回主对话；主对话去按，这时才轮到「先问你」。用户答应以后，先回到那个应用再按同一个位置。
            spot = re.search(r'"stopped"\s*:\s*"SENSITIVE".*?"next"\s*:\s*(\{[^}]*\})', last, re.S)
            if spot: Handler.spot = json.loads(spot.group(1))
            if fresh and Handler.spot and 'tap' in names and (spot or '"launch_app"' in json.dumps(rows[asked + 1:]) and len(told) == 1):
                self.note('  主对话去按', Handler.spot); return self.reply(body, call={'id': f'call-tap-{len(rows)}', 'type': 'function', 'function': {'name': 'tap', 'arguments': json.dumps(Handler.spot, ensure_ascii=False)}})
            if re.match(r'\s*\{"ok"\s*:\s*true', last) and '"completed"' not in last: return self.reply(body, 'phone-result ok 按过了')
            return self.reply(body, 'phone-result ' + ('ok' if re.search(r'"completed"\s*:\s*true', last) else 'not-ok') + ' ' + re.sub(r'\s+', ' ', last)[:160])
        if 'phone-send yes' in said and 'launch_app' in names:
            return self.reply(body, call={'id': 'call-back', 'type': 'function', 'function': {'name': 'launch_app', 'arguments': json.dumps({'app_name': 'Settings'})}})
        if goal and 'operate_screen' in names:
            return self.reply(body, call={'id': 'call-' + goal, 'type': 'function', 'function': {'name': 'operate_screen', 'arguments': json.dumps({'goal': GOALS[goal], **({'app': 'Settings'} if goal not in ('phone-type', 'phone-press') else {})}, ensure_ascii=False)}})
        self.reply(body, '没有手机工具' if goal and names else (goal or '示例回复'))

if __name__ == '__main__': ThreadingHTTPServer(('127.0.0.1', int(sys.argv[1]) if len(sys.argv) > 1 else 18081), Handler).serve_forever()
