"""Drive the OpenHarmony Linux Previewer with scenario files: tap, long press, swipe, back, type, wait, assert, screenshot.
usage: python3 scripts/ui-preview/uitest.py <build out dir> <scenario.json> <report dir>  (normally via run.sh)
Each step also fails on new ArkTS application errors, JS exceptions or a previewer crash.
"""
import asyncio, errno, json, os, pathlib, re, signal, socket, subprocess, sys, threading, time
from websockets.asyncio.client import connect

ERROR_PATTERNS = [b'FIX THIS APPLICATION ERROR', b'TypeError:', b'ReferenceError:', b'RangeError:', b'SyntaxError:',
                  b'[JsEngine Crash]', b'Uncaught exception', b'Error message:']

def image_endpoint():
    # PID modulo 200 can connect to a different active renderer while the
    # inspector keeps reporting the correct tree. Reserve a free TCP port and
    # keep an abstract Unix socket lease across the handoff to Previewer.
    # The Linux abstract namespace is shared even by workers with private /tmp.
    for _ in range(32):
        lease = socket.socket(socket.AF_UNIX, socket.SOCK_DGRAM)
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as endpoint:
            endpoint.bind(('127.0.0.1', 0))
            port = endpoint.getsockname()[1]
            try:
                lease.bind('\0pang-preview-image-%d' % port)
            except OSError as error:
                lease.close()
                if error.errno != errno.EADDRINUSE:
                    raise
                continue
            return port, lease
    raise RuntimeError('cannot reserve a Previewer image port')


def evidence_node(node, hidden=False):
    # Keep the inspector used by assertions untouched. Raw input values must
    # never appear in the UI report accompanying a screenshot or a failure.
    if isinstance(node, list): return [evidence_node(child, hidden) for child in node]
    if not isinstance(node, dict): return node
    attrs = node.get('$attrs')
    hidden = hidden or isinstance(attrs, dict) and attrs.get('id') == 'provider-api-key'
    out = {key: evidence_node(value, hidden) for key, value in node.items()}
    if hidden:
        for key in ('content', 'label', 'text', 'value', 'accessibilityText', 'accessibilityDescription'):
            if isinstance(out.get(key), str) and out[key]: out[key] = '••••'
    return out


def command_frames(chunks):
    # An inspector response can span hundreds of socket reads. Scan each new
    # chunk once so the next pointer reply isn't queued behind repeated copies
    # of a multi-megabyte prefix. Decode only after the final NUL arrives.
    pending = bytearray()
    for data in chunks:
        start = 0
        while True:
            end = data.find(b'\0', start)
            if end < 0:
                pending.extend(data[start:])
                break
            pending.extend(data[start:end])
            yield pending
            pending = bytearray()
            start = end + 1


class Preview:
    locale = 'zh_CN'
    def __init__(self, build, page, report, width=1264, height=1848, density=320, color='light', locale=None):
        if locale is not None:
            if locale not in ('zh_CN', 'zh_TW', 'en_US'):
                raise ValueError('unsupported preview locale')
            self.locale = locale
        self.build, self.page, self.report = pathlib.Path(build), page, pathlib.Path(report)
        self.width, self.height, self.density, self.color = width, height, density, color
        self.name = 'eta-uitest-%d' % os.getpid()
        self.port, self.image_lease = image_endpoint()
        self.clients, self.tree, self.frame, self.frames = {}, None, None, 0
        self.errors, self.stopped, self.crashed = [], threading.Event(), False
        self.tree_event = threading.Event()
        self.inspector_payload = None
        self.key_condition = threading.Condition()
        self.keys_pending, self.key_rejected = 0, False
        self.pointer_event = threading.Event()
        self.pointer_pending, self.pointer_accepted = None, False

    # Unix sockets the previewer connects to for commands and responses.
    def listen(self, suffix):
        path = '/tmp/' + self.name + suffix
        try: os.unlink(path)
        except FileNotFoundError: pass
        s = socket.socket(socket.AF_UNIX); s.bind(path); s.listen(1)
        def read():
            c, _ = s.accept(); self.clients[suffix] = c
            def chunks():
                while not self.stopped.is_set():
                    try: data = c.recv(1 << 16)
                    except OSError: break
                    if not data: break
                    yield data
            for part in command_frames(chunks()):
                try:
                    item = json.loads(part)
                    if item.get('command') == 'inspector':
                        self.inspector_reply(item['result'])
                    elif item.get('command') == 'KeyPress':
                        self.key_reply(item.get('result'))
                    elif item.get('command') in ('MousePress', 'MouseMove', 'MouseRelease', 'BackClicked'):
                        self.pointer_reply(item['command'], item.get('result'))
                except (ValueError, KeyError): pass
        threading.Thread(target=read, daemon=True).start()
        return s

    def command(self, cmd, args=None, kind='action'):
        c = self.clients.get('_commandPipe')
        if not c: raise RuntimeError('previewer command socket not connected')
        if cmd == 'KeyPress':
            with self.key_condition:
                self.keys_pending += 1
        c.sendall(json.dumps({'version': '1.0.1', 'type': kind, 'command': cmd, 'args': args or {}}).encode() + b'\0')

    async def start(self):
        self.servers = [self.listen('_commandPipe'), self.listen('_imagePipe'), self.listen('-trace')]
        bin_dir = pathlib.Path(os.environ['PREVIEWER_BIN'])
        cmd = [str(bin_dir / 'Previewer'), '-j', os.environ['PREVIEW_ABC_DIR'], '-n', self.name, '-s', self.name,
               '-ts', self.name + '-trace', '-or', str(self.width), str(self.height), '-cr', str(self.width), str(self.height),
               '-device', 'phone', '-shape', 'rect', '-url', self.page, '-pm', 'Stage', '-av', 'ACE_2_0',
               '-sd', str(self.density), '-l', self.locale, '-cm', self.color, '-o', 'portrait' if self.height > self.width else 'landscape',
               '-sm', 'dynamic', '-lws', str(self.port), '-arp', str(self.build / 'res'),
               '-ljPath', str(self.build / 'loader.json'), '-bn', os.environ.get('PREVIEW_BUNDLE', 'com.example.harmonyagent')]
        env = dict(os.environ, LD_LIBRARY_PATH=os.environ['PREVIEWER_LIBS'] + ':' + str(bin_dir),
                   LIBGL_ALWAYS_SOFTWARE='1', LD_AUDIT=os.environ['PREVIEWER_AUDIT'], LD_PRELOAD=os.environ['PREVIEWER_SHIM'])
        env.setdefault('DISPLAY', ':97')
        self.log = (self.report / 'previewer.log').open('wb')
        self.proc = subprocess.Popen(cmd, cwd=bin_dir, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, start_new_session=True)
        threading.Thread(target=self.pump, daemon=True).start()
        for _ in range(200):
            try: self.ws = await connect('ws://127.0.0.1:%d' % self.port, max_size=30_000_000, proxy=None); break
            except OSError:
                if self.proc.poll() is not None: raise RuntimeError('previewer exited early (%s); see previewer.log' % self.proc.returncode)
                await asyncio.sleep(0.1)
        else: raise RuntimeError('previewer image socket did not open')
        self.frame_task = asyncio.create_task(self.frames_loop())
        # Querying the inspector before the first layout finishes crashes the previewer natively
        # (Inspector::GetInspector, seen on slower CI runners). Wait for a rendered frame and let it settle.
        for _ in range(300):
            if self.frames > 0 or self.crashed or self.proc.poll() is not None: break
            await asyncio.sleep(0.1)
        await asyncio.sleep(1.0)

    def pump(self):
        size = 0
        for line in self.proc.stdout:
            if size < 30_000_000: self.log.write(line); size += len(line)
            if any(p in line for p in ERROR_PATTERNS): self.errors.append(line.decode('utf-8', 'replace').strip()[:400])
            if b'[JsEngine Crash]Engine Crash Info End.' in line:
                self.crashed = True; os.killpg(self.proc.pid, signal.SIGKILL); break
        try: self.log.flush()
        except ValueError: pass  # closed by stop()

    async def frames_loop(self):
        try:
            async for data in self.ws:
                if isinstance(data, bytes):
                    pos = data.find(b'\xff\xd8\xff')
                    if pos >= 0: self.frame = data[pos:]; self.frames += 1
        except Exception: pass

    async def stop(self):
        self.stopped.set()
        if self.proc.poll() is None: os.killpg(self.proc.pid, signal.SIGKILL)
        self.proc.wait(); self.log.close(); self.image_lease.close()

    def inspector_reply(self, payload):
        # The SDK also pushes full trees on every layout. Deliver the latest
        # complete payload without constructing unused node graphs on the same
        # thread that must read the next input acknowledgement.
        self.inspector_payload = payload
        self.tree_event.set()

    async def inspect(self):
        start = time.perf_counter()
        self.tree_event.clear(); self.command('inspector')
        for _ in range(50):
            if self.tree_event.is_set():
                try:
                    tree = json.loads(self.inspector_payload)
                except (ValueError, TypeError) as error:
                    raise RuntimeError('invalid inspector reply') from error
                if time.perf_counter() - start > 2.5: break
                # Assertions, change detection and evidence all use precisely
                # the snapshot obtained by this inspection until the next one.
                self.tree = tree
                return tree
            await asyncio.sleep(0.05)
        raise RuntimeError('inspector did not answer')

    def nodes(self, evidence=False):
        found = []
        def walk(n):
            if isinstance(n, dict):
                attrs = n.get('$attrs', {})
                text = attrs.get('content') or attrs.get('label') or attrs.get('text') or attrs.get('value') or ''
                rect = [float(v) for v in n.get('$rect', '0,0,0,0').split(',')] if n.get('$rect') else [0, 0, 0, 0]
                found.append({'type': n.get('$type'), 'id': attrs.get('id', ''), 'text': text if isinstance(text, str) else '',
                              'placeholder': attrs.get('placeholder', ''), 'a11y': attrs.get('accessibilityText', '') or '',
                              'rect': rect, 'enabled': attrs.get('enabled', True) not in (False, 'false'), 'attrs': attrs})
                children = n.get('$children', [])
                if attrs.get('visibility') in ('Visibility.Hidden', 'Visibility.None'): return
                if n.get('$type') == 'Navigation':
                    # A pushed page covers the nav bar and the pages below it, which still report as visible.
                    pages = [c for c in children if isinstance(c, dict) and c.get('$type') == 'NavDestination'
                             and c.get('$attrs', {}).get('visibility') not in ('Visibility.Hidden', 'Visibility.None')]
                    if pages: children = pages[-1:]
                for c in children: walk(c)
        walk((evidence_node(self.tree) if evidence else self.tree) or {}); return found

    def find(self, target):
        # Every given key must match; nodes with no size are not on screen and are skipped.
        if 'within' in target:
            # Only nodes whose center lies inside the first element matching the "within" selector.
            box = self.find(target['within'])
            if not box: return None
            inner = dict(target); del inner['within']
            bx, by, bw, bh = box['rect']
            for n in self.nodes():
                cx, cy = n['rect'][0] + n['rect'][2] / 2, n['rect'][1] + n['rect'][3] / 2
                if bx <= cx <= bx + bw and by <= cy <= by + bh and self.matches(n, inner): return n
            return None
        for n in self.nodes():
            if self.matches(n, target): return n
        return None

    def matches(self, n, target):
        for _ in (0,):
            if n['rect'][2] <= 0 or n['rect'][3] <= 0: continue
            if 'id' in target and n['id'] != target['id']: continue
            if 'text' in target and n['text'] != target['text']: continue
            if 'contains' in target and target['contains'] not in n['text']: continue
            if 'placeholder' in target and target['placeholder'] not in n['placeholder']: continue
            if 'a11y' in target and n['a11y'] != target['a11y']: continue
            if 'a11yContains' in target and target['a11yContains'] not in n['a11y']: continue
            if 'type' in target and n['type'] != target['type']: continue
            if 'enabled' in target and n['enabled'] != target['enabled']: continue
            if 'attrs' in target and any(str(n['attrs'].get(k)) != str(v) for k, v in target['attrs'].items()): continue
            return True
        return False

    INTERACTIVE = {'Button', 'TextInput', 'TextArea', 'Search', 'Toggle', 'Checkbox', 'Radio', 'Slider', 'Select'}
    def elements(self):
        """Visible nodes that a selector can target, one per line: type | id | text | a11y | placeholder | enabled | rect."""
        lines, seen = [], set()
        for n in self.nodes(evidence=True):
            if n['rect'][2] <= 0 or n['rect'][3] <= 0: continue
            if not (n['id'] or n['text'] or n['a11y'] or n['placeholder'] or n['type'] in self.INTERACTIVE): continue
            row = ' | '.join([n['type'] or '?', 'id=' + n['id'] if n['id'] else '', repr(n['text'][:40]) if n['text'] else '',
                              'a11y=' + n['a11y'] if n['a11y'] else '', 'placeholder=' + n['placeholder'] if n['placeholder'] else '',
                              '' if n['enabled'] else 'disabled', '%d,%d %dx%d' % tuple(n['rect'])])
            if row not in seen: seen.add(row); lines.append(row)
        return lines

    def dump(self, name, limit=None):
        lines = self.elements()
        (self.report / (name + '-elements.txt')).write_text('\n'.join(lines) + '\n')
        shown = lines if limit is None else lines[:limit]
        print('   visible elements (%d%s), also in %s-elements.txt:' % (len(lines), '' if len(shown) == len(lines) else ', first %d' % len(shown), name))
        for line in shown: print('     ' + line)

    def center(self, node, offset=(0, 0)):
        return int(node['rect'][0] + node['rect'][2] / 2 + offset[0]), int(node['rect'][1] + node['rect'][3] / 2 + offset[1])

    def pointer_reply(self, name, result):
        if name == self.pointer_pending:
            self.pointer_accepted = result is True
            self.pointer_event.set()

    async def pointer(self, name, point):
        # A busy renderer may process several socket writes in a single frame.
        # Count hold time from Previewer's receipt of the corresponding
        # pointer event. An unrelated inspector update is not an acknowledgement.
        self.pointer_event.clear()
        self.pointer_pending, self.pointer_accepted = name, False
        try:
            self.command(name, point)
            if not await asyncio.to_thread(self.pointer_event.wait, 2.5):
                raise RuntimeError(name + ' did not answer')
            if not self.pointer_accepted:
                raise RuntimeError(name + ' rejected by Previewer')
        finally:
            self.pointer_pending = None

    async def back(self):
        # The SDK can leave BackClicked queued behind a large inspector
        # response. Start the scenario's settle interval after dispatch.
        await self.pointer('BackClicked', {})

    async def long_press(self, node, hold, offset=(0, 0)):
        x, y = self.center(node, offset)
        point = {'x': x, 'y': y}
        try:
            await self.pointer('MousePress', point)
            # Also let ArkUI consume the touch before timing the long press.
            await self.inspect()
            await asyncio.sleep(hold)
        finally:
            await self.pointer('MouseRelease', point)

    async def swipe(self, x1, y1, x2, y2, duration=0.3):
        steps = 12
        # Keep the requested trajectory and duration. Relative sleeps used
        # to accumulate scheduler and socket delays on every sample, slowing
        # the release velocity (and thus changing the distance of a fling).
        point = {'x': int(x1), 'y': int(y1)}
        try:
            await self.pointer('MousePress', point)
            started = time.monotonic()
            for i in range(1, steps + 1):
                delay = started + i * duration / steps - time.monotonic()
                if delay > 0:
                    await asyncio.sleep(delay)
                point = {'x': int(x1 + (x2 - x1) * i / steps), 'y': int(y1 + (y2 - y1) * i / steps)}
                await self.pointer('MouseMove', point)
                # When a receipt blocks past the next sample, sending the
                # backlog at socket speed creates an artificial fling. Resume
                # the same 12-point gesture at its requested cadence. Timely
                # receipts still use the original absolute deadlines.
                received = time.monotonic()
                if i < steps and received >= started + (i + 1) * duration / steps:
                    started = received - i * duration / steps
        finally:
            await self.pointer('MouseRelease', point)

    async def tap(self, node, offset=(0, 0)):
        # Inspector rects are "x,y,width,height" in pixels; offset moves the point from the center, in pixels.
        x, y = self.center(node, offset)
        point = {'x': x, 'y': y}
        # The socket write can finish while the SDK is still building the
        # previous tree. Time the original 60 ms from the press receipt and
        # require a release receipt before testing the result. Never replay.
        try:
            await self.pointer('MousePress', point)
            await asyncio.sleep(0.06)
        finally:
            await self.pointer('MouseRelease', point)

    # The previewer's input-method path does not reach text fields, so letters are sent as hardware
    # key presses (KEYCODE_A = 2017 ... KEYCODE_Z, KEYCODE_0 = 2000 ..., SPACE = 2050). ASCII only.
    KEYCODES = dict([(chr(ord('a') + i), 2017 + i) for i in range(26)] + [(str(i), 2000 + i) for i in range(10)]
                    + [(' ', 2050), ('.', 2044), (',', 2043), ('-', 2057), ('/', 2064), (';', 2062), ('=', 2058)])
    SHIFTED = {'@': 2002, ':': 2062, '_': 2057, '{': 2059, '}': 2060}  # typed as Shift + the base key
    SHIFT = 2047
    def key_reply(self, accepted):
        with self.key_condition:
            if not self.keys_pending: return
            self.key_rejected |= accepted is not True
            self.keys_pending -= 1
            if not self.keys_pending: self.key_condition.notify_all()

    def keyboard_complete(self):
        # Key presses can sit behind unsolicited inspector updates. Don't
        # enqueue a fresh page query while the SDK is still processing input.
        with self.key_condition:
            if not self.key_condition.wait_for(lambda: self.keys_pending == 0, timeout=2.5):
                raise RuntimeError('KeyPress did not answer')
            if self.key_rejected:
                self.key_rejected = False
                raise RuntimeError('KeyPress rejected')

    async def key(self, key):
        # Explicit UI-test caret movement only; public OHOS KEYCODE_MOVE_END=2082.
        # See https://developer.huawei.com/consumer/en/doc/harmonyos-references/js-apis-keycode
        if key != 'End':
            raise AssertionError('unrecognized test key')
        code = 2082
        for action in (0, 1):
            self.command('KeyPress', {'isInputMethod': False, 'keyCode': code, 'keyAction': action,
                                      'keyString': '', 'pressedCodes': [code]})
            await asyncio.sleep(0.02)
        await asyncio.to_thread(self.keyboard_complete)

    async def type(self, text, delay=0.0):
        for ch in text:
            if delay: await asyncio.sleep(delay)
            code, shift = self.KEYCODES.get(ch), False
            if 'A' <= ch <= 'Z': code, shift = self.KEYCODES[ch.lower()], True
            if code is None and ch in self.SHIFTED: code, shift = self.SHIFTED[ch], True
            if code is None: raise AssertionError('type supports A-Z, a-z, 0-9, space and . , - / ; = : _ { } @ only (no backspace in the previewer): %r' % ch)
            pressed = [self.SHIFT, code] if shift else [code]
            if shift: self.command('KeyPress', {'isInputMethod': False, 'keyCode': self.SHIFT, 'keyAction': 0, 'keyString': '', 'pressedCodes': [self.SHIFT]})
            for action in (0, 1):
                self.command('KeyPress', {'isInputMethod': False, 'keyCode': code, 'keyAction': action,
                                          'keyString': ch, 'pressedCodes': pressed})
                await asyncio.sleep(0.02)
            if shift: self.command('KeyPress', {'isInputMethod': False, 'keyCode': self.SHIFT, 'keyAction': 1, 'keyString': '', 'pressedCodes': [self.SHIFT]})
            await asyncio.to_thread(self.keyboard_complete)

    def targets_painted(self, targets):
        # Inspector and JPEGs are delivered on separate sockets. A tree with
        # the new route can arrive while the video still shows the last tab.
        import io
        from PIL import Image
        if not isinstance(targets, list) or not targets:
            raise ValueError('painted targets must be a non-empty list')
        if not self.frame:
            return False
        with Image.open(io.BytesIO(self.frame)) as image:
            if image.size != (self.width, self.height):
                raise AssertionError('unexpected screenshot dimensions')
            luminance = image.convert('L')
            for target in targets:
                node = self.find(target)
                if not node:
                    raise AssertionError('missing paint target ' + str(target))
                x, y, width, height = node['rect']
                left, top = max(0, round(x)), max(0, round(y))
                right, bottom = min(self.width, round(x+width)), min(self.height, round(y+height))
                if right <= left or bottom <= top:
                    raise AssertionError('offscreen paint target ' + str(target))
                lo, hi = luminance.crop((left, top, right, bottom)).getextrema()
                if hi - lo < 95:
                    return False
        return True

    async def wait_for_paint(self, targets, timeout):
        deadline = time.monotonic() + timeout
        checked = -1
        while time.monotonic() < deadline:
            if self.crashed:
                raise AssertionError('previewer crashed while painting')
            if self.frames != checked:
                checked = self.frames
                if self.targets_painted(targets):
                    # Reconfirm against the current bounds. Never combine the
                    # previous tab's image with the destination's tree.
                    await self.inspect()
                    if self.targets_painted(targets) and time.monotonic() <= deadline:
                        return
            await asyncio.sleep(0.05)
        raise AssertionError('no painted frame for ' + str(targets))

    def screenshot(self, name):
        if self.frame: (self.report / (name + '.jpg')).write_bytes(self.frame)
        if self.tree is not None:
            tree = json.dumps(self.tree, ensure_ascii=False, indent=1)
            if '"provider-api-key"' in tree:
                tree = json.dumps(evidence_node(self.tree), ensure_ascii=False, indent=1)
            (self.report / (name + '-tree.json')).write_text(tree)

async def run(build, scenario_file, report):
    scenario = json.loads(pathlib.Path(scenario_file).read_text())
    report = pathlib.Path(report) / scenario['name']; report.mkdir(parents=True, exist_ok=True)
    p = Preview(build, scenario['page'], report, **scenario.get('screen', {}))
    results, ok = [], True
    await p.start()
    try:
        for i, step in enumerate(scenario['steps'], 1):
            if step.get('only') == 'device': continue  # 只在模拟器里成立的断言，见 scripts/pang-ci/native/README.md
            label, error, before = json.dumps(step, ensure_ascii=False), None, len(p.errors)
            try:
                timeout = step.get('timeout', 8)
                if 'wait' in step: await asyncio.sleep(step['wait'])
                elif 'waitFor' in step or 'expect' in step:
                    target = step.get('waitFor') or step.get('expect'); deadline = time.time() + timeout
                    while True:
                        try:
                            await p.inspect()
                            if p.find(target): break
                        except RuntimeError:
                            if p.crashed or p.proc.poll() is not None: raise
                        # Startup can take a few seconds; keep polling until the step timeout.
                        if time.time() > deadline: raise AssertionError('not found: %s' % json.dumps(target, ensure_ascii=False))
                        await asyncio.sleep(0.3)
                elif 'expectMissing' in step:
                    await asyncio.sleep(0.5); await p.inspect()
                    if p.find(step['expectMissing']): raise AssertionError('still visible: %s' % json.dumps(step['expectMissing'], ensure_ascii=False))
                elif 'tap' in step or 'longPress' in step or 'swipe' in step or 'back' in step or 'tapAt' in step:
                    await p.inspect(); tree_before = json.dumps(p.tree, sort_keys=True)
                    if 'back' in step: await p.back()
                    elif 'tapAt' in step:
                        # Only for system dialogs (showAlertDialog), which live in a sub-window the inspector
                        # cannot see. Fractions of the screen; assert the effect in a later step.
                        fx, fy = step['tapAt']
                        if not (0 < fx < 1 and 0 < fy < 1): raise AssertionError('tapAt takes screen fractions between 0 and 1')
                        node = {'rect': [fx * p.width, fy * p.height, 0, 0]}
                        await p.tap(node)
                    elif 'swipe' in step:
                        sw = step['swipe']; w, h = p.width, p.height
                        if 'on' in sw:
                            node = p.find(sw['on'])
                            if not node: raise AssertionError('swipe target not found: %s' % json.dumps(sw['on'], ensure_ascii=False))
                            x, y = p.center(node); r = node['rect']
                        else: x, y, r = w / 2, h / 2, [0, 0, w, h]
                        dx, dy = {'up': (0, -1), 'down': (0, 1), 'left': (-1, 0), 'right': (1, 0)}[sw['direction']]
                        dist = sw.get('distance', 0.6)
                        if sw.get('fromCenter') is True:
                            # Drag a compact handle beyond its own bounds. A symmetric
                            # swipe of this length would begin on a different control.
                            if 'on' not in sw: raise AssertionError('fromCenter needs a target')
                            await p.swipe(x, y, x + dx * r[2] * dist, y + dy * r[3] * dist, sw.get('duration', 0.3))
                        else:
                            await p.swipe(x - dx * r[2] * dist / 2, y - dy * r[3] * dist / 2, x + dx * r[2] * dist / 2, y + dy * r[3] * dist / 2,
                                          sw.get('duration', 0.3))
                    else:
                        target = step.get('tap') or step.get('longPress'); node = p.find(target)
                        if not node: raise AssertionError('%s target not found: %s' % ('tap' if 'tap' in step else 'longPress', json.dumps(target, ensure_ascii=False)))
                        offset = tuple(step.get('offset', (0, 0)))
                        if 'tap' in step: await p.tap(node, offset)
                        else: await p.long_press(node, step.get('hold', 1.0), offset)
                    await asyncio.sleep(step.get('settle', 0.8)); await p.inspect()
                    if step.get('expectChange', True) and json.dumps(p.tree, sort_keys=True) == tree_before:
                        raise AssertionError('the page did not change after this step (unresponsive?)')
                elif 'dump' in step: await asyncio.sleep(0.6); await p.inspect(); p.screenshot(step['dump']); p.dump(step['dump'])
                elif 'key' in step: await p.key(step['key']); await asyncio.sleep(0.2)
                elif 'type' in step: await p.type(step['type'], step.get('delay', 0.0)); await asyncio.sleep(0.5)
                elif 'screenshot' in step:
                    await asyncio.sleep(0.6)
                    await p.inspect()
                    if 'painted' in step:
                        await p.wait_for_paint(step['painted'], timeout)
                    p.screenshot(step['screenshot'])
                if p.crashed: raise AssertionError('previewer crashed')
                if len(p.errors) > before: raise AssertionError('application error: ' + p.errors[before])
            except Exception as e:
                error, ok = str(e), False
                try: await p.inspect()
                except Exception: pass
                p.screenshot('failed-step-%02d' % i)
                print('FAIL %02d %s  -> %s' % (i, label, error), flush=True)
                try:
                    if p.tree is not None: p.dump('failed-step-%02d' % i, limit=60)
                except Exception: pass
                if p.errors[before:]: print('   application errors:\n     ' + '\n     '.join(p.errors[before:before + 5]))
            results.append({'step': i, 'action': label, 'ok': error is None, 'error': error})
            if error is None: print('PASS %02d %s' % (i, label), flush=True)
            if error and not step.get('continueOnFailure'): break
    finally:
        await p.stop()
    (report / 'result.json').write_text(json.dumps({'scenario': scenario['name'], 'ok': ok, 'steps': results}, ensure_ascii=False, indent=1))
    return ok

if __name__ == '__main__':
    sys.exit(0 if asyncio.run(run(*sys.argv[1:4])) else 1)
