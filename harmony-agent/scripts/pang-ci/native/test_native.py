#!/usr/bin/env python3
"""验收脚本自己的检查：选择器、坐标、分组、假服务、安装包补丁。不需要模拟器。"""
import json, sys, tempfile, threading, unittest, urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path
HERE = Path(__file__).resolve().parent; sys.path.insert(0, str(HERE))
import drive, model_server, overlay, plan  # noqa: E402

def node(kind, box, children=(), **attrs): return {'$type': kind, '$rect': box, '$attrs': attrs, '$children': list(children)}

class Native(unittest.TestCase):
    def test_disposable_backup_scenes_only_open_home_and_read_after_two_cold_restarts(self):
        for mode in ('plain', 'protected'):
            path = 'tests/device/data/backup-' + mode + '.json'
            scene = json.loads((plan.PROJECT / path).read_text())
            self.assertEqual(drive.seed_options(scene), ' --ps pangSeed trialBackup' + mode.capitalize())
            self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no --ps pangBackupRead ' + mode)
            self.assertEqual(plan.scenes('refs/heads/harmony/pang-41-data').count(path), 1)
            for change in ({'seed':False}, {'page':'pages/FoundationPreview'}, {'devicePage':'pages/Other'},
                           {'name':'wrong'}, {'old':True}, {'trialBackup':'elsewhere'}, {'trialArtifact':True},
                           {'trialSpeech':True}, {'trialImages':True}, {'settingsModels':True}, {'syntheticProfileKeys':True},
                           {'rejectPresetRead':True}, {'regenerateModels':True}, {'path':'other'}):
                for fresh in (True, False):
                    with self.assertRaises(drive.Stop): drive.seed_options({**scene, **change}, fresh)
            steps = scene['steps']
            self.assertFalse(any('only' in s or 'continueOnFailure' in s for s in steps))
            self.assertEqual([s['expectTrialBackup'] for s in steps if 'expectTrialBackup' in s],
                             ['absent', 'absent', 'saved', 'cancelled', 'restored'])
            self.assertEqual(steps.count({'restart':True}), 2)
            saved = steps.index({'expectTrialBackup':'saved'})
            changed = steps.index({'type':'thinking-fixture-41'})
            self.assertLess(saved, changed)
            cancel, restore = [i for i, s in enumerate(steps) if s.get('restart')]
            self.assertLess(changed, cancel)
            def texts(first, end):
                return [v for s in steps[first:end] for k, v in s.items() if k == 'waitFor']
            self.assertIn({'contains':'Synthetic final answer.'}, texts(cancel, restore))
            self.assertIn({'contains':'已导入 1 个对话'}, texts(cancel, restore))
            self.assertIn({'contains':'列表第二项'}, texts(restore, None))
            self.assertIn({'expectMissing':{'contains':'Synthetic final answer.'}}, steps[restore:])
            if mode == 'protected':
                self.assertIn({'text':'两次输入的密码不同'}, texts(0, saved))
                self.assertIn({'text':'密码错误或备份文件已损坏'}, texts(changed, cancel))
            else:
                self.assertFalse(any('pang-backup-password' in str(s) for s in steps if 'tap' in s))

    def test_backup_witness_checks_generated_document_and_unchanged_input_without_logging_bytes(self):
        class Phone:
            data = None
            source = ''
            def sh(self, command): return 'absent' if self.data is None else ''
            def hdc(self, *args):
                self.source = args[-2]
                if self.data is not None: Path(args[-1]).write_bytes(self.data)
        for mode, suffix in [('plain', 'json'), ('protected', 'enc')]:
            phone = Phone()
            scene = json.loads((plan.PROJECT / ('tests/device/data/backup-' + mode + '.json')).read_text())
            def check(stage): return drive.do(phone, scene, {'expectTrialBackup':stage}, None)
            with self.assertRaises(drive.Stop): drive.do(phone, {'page':'pages/Index'}, {'expectTrialBackup':'absent'}, None)
            with self.assertRaises(drive.Stop): check('other')
            check('absent')
            with self.assertRaises(drive.Stop): check('saved')
            for invalid in (b'', b'ETABACK!\x01', b'{}', b'{"format":"eta-backup","schemaVersion":6,"messages":[]}'):
                phone.data = invalid
                with self.assertRaises(drive.Stop): check('absent')
                with self.assertRaises(drive.Stop): check('saved')
            # Only the container marker is checked here. Opening the document
            # with the entered test value is a separate action in the app.
            phone.data = b'ETABACK!\x01' + bytes(100) if mode == 'protected' else json.dumps({
                'format':'eta-backup', 'schemaVersion':6, 'conversations':[{'id':'c'}],
                'providers':[{'provider':{'name':'示例模型服务','apiKey':''}}],
                'messages':[{'conversationId':'c', 'type':'user', 'content':'trialplain51'},
                            {'conversationId':'c', 'type':'assistant', 'content':''.join(model_server.REPLY)}]}).encode()
            with self.assertRaises(drive.Stop): check('cancelled')
            if mode == 'plain':
                original = phone.data
                other = json.loads(original)
                other['providers'][0]['provider']['apiKey'] = 'unexpected-fixture'
                phone.data = json.dumps(other).encode()
                with self.assertRaises(drive.Stop): check('saved')
                phone.data = original
            for phase in ('saved', 'cancelled', 'restored'):
                self.assertEqual(check(phase), f'本次备份 {len(phone.data)} 字节')
                self.assertEqual(phone.source, f'{drive.FILES}/pang-trial-backup.eta-backup.' + suffix)
            phone.data += b' '
            with self.assertRaises(drive.Stop): check('restored')

    def test_chart_picker_only_in_a_fresh_dedicated_home_journey(self):
        scene = json.loads((plan.PROJECT / 'tests/device/data/chart-save.json').read_text())
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed trialArtifact')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        self.assertEqual([s['expectTrialChart'] for s in scene['steps'] if 'expectTrialChart' in s],
                         ['absent', 'absent', 'saved', 'reopened'])
        self.assertIn({'restart':True}, scene['steps'])
        for override in ({'seed':False}, {'old':True}, {'page':'pages/FoundationPreview'}, {'name':'different'},
                         {'devicePage':'pages/PangArtifactGallery49'}, {'trialImages':True}, {'trialSpeech':True},
                         {'settingsModels':True}, {'reasoningModel':True}, {'syntheticProfileKeys':True},
                         {'sampleDocument':True}, {'rejectFirstDelete':True}, {'catalogUpgrade':True},
                         {'rejectPresetRead':True}, {'regenerateModels':True}):
            with self.assertRaises(drive.Stop): drive.seed_options({**scene, **override})

    def test_exported_chart_is_checked_on_disk_and_after_restart(self):
        import struct, zlib
        def chunk(name, data):
            return struct.pack('>I', len(data)) + name + data + struct.pack('>I', zlib.crc32(name+data))
        def png(color):
            return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 1, 1, 8, 2, 0, 0, 0))
                    + chunk(b'IDAT', zlib.compress(b'\0' + color)) + chunk(b'IEND', b''))
        class Device:
            data = None
            def sh(self, command): return 'absent' if self.data is None else ''
            def hdc(self, *args):
                if self.data is not None: Path(args[-1]).write_bytes(self.data)
        phone = Device()
        scene = json.loads((plan.PROJECT / 'tests/device/data/chart-save.json').read_text())
        with tempfile.TemporaryDirectory() as folder:
            report = Path(folder)
            def check(stage): return drive.do(phone, scene, {'expectTrialChart':stage}, report)
            with self.assertRaises(drive.Stop): drive.do(phone, {'page':'pages/Index'}, {'expectTrialChart':'absent'}, report)
            check('absent')
            with self.assertRaises(drive.Stop): check('saved')
            valid = png(b'abc')
            for malformed in (b'', valid[:-1], valid + b'x', valid[:32] + b'?' + valid[33:]):
                phone.data = malformed
                with self.assertRaises(drive.Stop): check('saved')
            phone.data = valid
            with self.assertRaises(drive.Stop): check('absent')
            with self.assertRaises(drive.Stop): check('reopened')
            check('saved'); check('reopened')
            phone.data = png(b'xyz')
            with self.assertRaises(drive.Stop): check('reopened')


    def test_home_journey_maps_preview_only_setup_to_real_index(self):
        wrapper = 'pages/PangCharacterOriginalLayoutPreview'
        self.assertEqual(drive.device_page({'page': wrapper}), wrapper)
        self.assertEqual(drive.device_page({'page': 'pages/FoundationPreview'}), 'pages/Index')
        self.assertEqual(drive.device_page({'page': wrapper, 'devicePage': 'pages/Index'}), 'pages/Index')
        with self.assertRaises(drive.Stop):
            drive.device_page({'page': 'pages/FoundationPreview', 'devicePage': wrapper})

    def test_profile_seed_is_once_only_and_never_includes_an_input_value(self):
        scene={'page':'pages/PangSecureProfilePreview','devicePage':'pages/Index','syntheticProfileKeys':True}
        self.assertEqual(drive.device_page(scene),'pages/Index')
        self.assertEqual(drive.seed_options(scene),' --ps pangSeed syntheticProfiles')
        self.assertEqual(drive.seed_options(scene,False),' --ps pangSeed no')
        for override in ({'seed':False},{'page':'pages/FoundationPreview'},{'devicePage':None},{'reasoningModel':True}):
            with self.assertRaises(drive.Stop): drive.seed_options({**scene,**override})
        import uuid
        text=uuid.uuid4().hex
        child=node('Text','1,1,80,40',content=text,accessibilityText=text,placeholder=text)
        entries=drive.flatten(node('TextInput','1,1,90,50',[child],text=text,id='provider-api-key'),(300,300))
        self.assertTrue(entries[1]['text']==text)
        self.assertTrue(entries[0]['text']==text)
        self.assertFalse(text in ''.join(drive.listing(entries)))

    def test_capability_seed_does_not_override_blank_installs_or_open_a_preview(self):
        self.assertEqual(drive.seed_options({}), '')
        self.assertEqual(drive.seed_options({'seed':False}), ' --ps pangSeed no')
        scene={'page':'pages/PangModelPickerProductPreview','devicePage':'pages/Index','reasoningModel':True}
        self.assertEqual(drive.device_page(scene), 'pages/Index')
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed reasoning')
        with self.assertRaises(drive.Stop):
            drive.seed_options({**scene,'seed':False})
        with self.assertRaises(drive.Stop):
            drive.seed_options({'page':scene['page'],'reasoningModel':True})

    def test_rects_from_both_engines(self):
        self.assertEqual(drive.rect('10,20,30,40'), [10, 20, 30, 40])
        self.assertEqual(drive.rect('[10.00, 20.00],[40.00,60.00]'), [10, 20, 30, 40]); self.assertEqual(drive.rect(''), [0, 0, 0, 0])
    def test_selectors_skip_hidden_and_covered_pages(self):
        tree = node('root', '[0,0],[400,800]', [node('Navigation', '[0,0],[400,800]', [
            node('Button', '[0,0],[50,50]', id='below'), node('NavDestination', '[0,0],[400,800]', [
                node('Row', '[0,100],[400,200]', [node('Button', '[300,120],[360,180]', id='go', label='走', accessibilityText='去', enabled=True)], id='row'),
                node('Column', '[0,0],[9,9]', [node('Text', '[0,0],[9,9]', content='藏起来')], visibility='Visibility.None')])])])
        nodes = drive.flatten(tree, (400, 800))
        self.assertIsNone(drive.find(nodes, {'id': 'below'})); self.assertIsNone(drive.find(nodes, {'text': '藏起来'}))
        hit = drive.find(nodes, {'a11y': '去', 'enabled': True, 'within': {'id': 'row'}}); self.assertEqual(drive.center(hit), (330, 150))
        self.assertIsNone(drive.find(nodes, {'text': '走', 'type': 'Text'}))
    def test_things_scrolled_out_of_their_box_cannot_be_tapped(self):
        # 面板里的会话滑在框外，那个位置上其实是「取消」。
        tree = node('root', '[0,0],[400,800]', [node('Scroll', '[0,100],[400,400]', [node('Button', '[0,450],[200,500]', label='会话'), node('Button', '[0,380],[200,430]', label='半露')], id='form'),
                                                node('Button', '[0,440],[200,500]', label='取消')])
        nodes = drive.flatten(tree, (400, 800))
        self.assertIsNone(drive.find(nodes, {'text': '会话'}, True)); hidden = drive.find(nodes, {'text': '会话'}); self.assertFalse(drive.visible(hidden))
        self.assertEqual(tuple(hidden['box']), (0, 100, 400, 300)); self.assertEqual(drive.center(drive.find(nodes, {'text': '半露'}, True)), (100, 390))
        self.assertTrue(drive.visible({'seen': hidden['drawn']}))  # 「不该还在」仍然看得到它
    def test_transparent_things_do_not_count(self):
        tree = node('root', '[0,0],[400,800]', [node('Text', '[0,0],[20,20]', content='1.', opacity='0.000000'), node('Text', '[0,30],[20,50]', content='2.', opacity=1), node('Row', '[0,60],[90,90]', [node('Text', '[0,60],[20,80]', content='里面')], opacity=0)])
        nodes = drive.flatten(tree, (400, 800))
        self.assertIsNone(drive.find(nodes, {'text': '1.'})); self.assertTrue(drive.find(nodes, {'text': '2.'})); self.assertIsNone(drive.find(nodes, {'text': '里面'}))
    def test_closed_sidebar_and_long_lines(self):
        tree = node('root', '[0,0],[600,900]', [node('Button', '[-340,800],[-292,848]', accessibilityText='设置'), node('Column', '[0,0],[600,900]', [
            node('Text', '[30,100],[1500,500]', content='很宽的代码')], id='box')])
        nodes = drive.flatten(tree, (600, 900)); closed = {'a11y': '设置'}
        self.assertTrue(drive.find(nodes, closed)); self.assertIsNone(drive.find(nodes, closed, True)); self.assertTrue(drive.find(nodes, {'text': '很宽的代码', 'within': {'id': 'box'}}))
        phone = drive.Phone(600, 900); phone.nodes = nodes
        with self.assertRaisesRegex(drive.Stop, '屏幕外'): drive.act(phone, {'tap': closed}, 1)
    def test_menu_window_must_be_ours(self):
        window = lambda app, number, focused, *kids: {'attributes': {'type': 'root', 'bundleName': app, 'hostWindowId': number, 'focused': focused, 'bounds': '[0,0][400,800]'}, 'children': list(kids)}
        item = {'attributes': {'type': 'Text', 'text': '归档', 'bounds': '[100,300][200,340]', 'enabled': 'true'}}
        ours = {'attributes': {}, 'children': [window(drive.APP, '30', 'false', {'attributes': {'text': '下面的字', 'bounds': '[0,0][9,9]'}}), window(drive.APP, '31', 'true', item)]}
        nodes = drive.own_popups(ours, (400, 800)); self.assertEqual(drive.center(drive.find(nodes, {'text': '归档'})), (150, 320)); self.assertIsNone(drive.find(nodes, {'text': '下面的字'}))
        for other in ('com.ohos.settings', 'com.ohos.permissionmanager'):
            with self.assertRaisesRegex(drive.Stop, '不是 PANG'): drive.own_popups({'children': [window(drive.APP, '30', 'false'), window(other, '40', 'true')]}, (400, 800))
    def test_random_ids_only_in_the_two_known_places(self):
        real = 'card-["0f5109ff-6743-47ba-aa46-e7941a6cd0f9","44cfea75-a706-4cb3-80c7-c5184e6a5071",25,"chart"]'
        self.assertTrue(drive.same_id(real, 'card-["c1","r2",25,"chart"]')); self.assertFalse(drive.same_id(real, 'card-["c1","r2",127,"table"]')); self.assertFalse(drive.same_id('row-' + real[6:42], 'row-c1'))
    def test_actions_stay_on_screen(self):
        phone = drive.Phone(360, 720); phone.nodes = drive.flatten(node('List', '[0,0],[360,720]', id='list'), (360, 720))
        self.assertEqual(drive.act(phone, {'swipe': {'direction': 'up', 'distance': 1.5}}, .5), 'uitest uiInput swipe 180 717 180 2 3600')
        self.assertEqual(drive.act(phone, {'tap': {'id': 'list'}, 'offset': [20, -40]}, .5), 'uitest uiInput click 190 340')
        with self.assertRaises(drive.Stop): drive.act(phone, {'tap': {'id': 'nothing'}}, .5)
        with self.assertRaises(drive.Stop): drive.act(phone, {'tapAt': [1.2, .5]}, .5)
    def test_home_events_only_target_this_application(self):
        prefix = f'aa start -b {drive.APP} -a EntryAbility '
        for name in ('tasks', 'new_chat'):
            self.assertEqual(drive.home_want(name), prefix + '--ps pangLaunch ' + name)
        self.assertEqual(drive.home_want('empty'), prefix + '--action ohos.want.action.sendData')
        self.assertEqual(drive.home_want('share'), drive.home_want('empty') + ' --ps ohos.want.params.text incoming48')
        for item in ('', 'voice', 'tasks extra', None, ['share']):
            with self.assertRaises(drive.Stop):
                drive.home_want(item)
        with self.assertRaises(drive.Stop):
            drive.do(None, {'page': 'pages/PangLaunchHomePreview'}, {'homeWant': 'tasks'}, None)

    def test_plan_covers_each_scene_once(self):
        paths = plan.scenes('refs/heads/harmony/pang-claude'); jobs = plan.plan(paths, 6)
        got = [p for j in jobs for v in json.loads(j['runs']).values() for p in v]
        self.assertEqual(sorted(got), sorted(paths)); self.assertLessEqual(len(jobs), 6)
        line = plan.scenes('refs/heads/harmony/pang-41-library'); self.assertTrue(line and set(line) < set(paths))
    def test_model_server_matches_the_preview_words(self):
        source = (plan.PROJECT / 'entry/src/main/ets/core/foundation/previewFixture.ts').read_text()
        for part in model_server.REPLY + model_server.ARTIFACT: self.assertIn(part.replace('\\', '\\\\').replace('\n', '\\n'), source)
        server = ThreadingHTTPServer(('127.0.0.1', 0), model_server.Handler); threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.server_close); self.addCleanup(server.shutdown); model_server.time.sleep = lambda _: None
        ask = lambda text: urllib.request.build_opener(urllib.request.ProxyHandler({})).open(urllib.request.Request(f'http://127.0.0.1:{server.server_port}/v1/chat/completions', json.dumps({'stream': True, 'messages': [{'role': 'user', 'content': text}]}).encode())).read().decode()
        self.assertIn('[DONE]', ask('hi')); self.assertNotIn('usage', ask('hi')); self.assertIn('"total_tokens": 15', ask('usage-fixture-40'))
        for text, amount in (('chart-card-49', 24), ('revise-chart-49', 57)):
            rows = ask(text).splitlines()
            events = [json.loads(row[6:]) for row in rows if row.startswith('data: {')]
            card = ''.join(e['choices'][0]['delta'].get('content', '') for e in events if e.get('choices'))
            self.assertEqual(card, '```chart\n{"kind":"bar","title":"Weekly","data":[["Mon",'+str(amount)+'],["Tue",33]]}\n```')
            self.assertIn('data: [DONE]', rows)
            self.assertNotIn('Weekly', ask(text + '-other'))
        for text, value, title in (('catalog-49', 'Spring,11', 'Initial'), ('revise-catalog-49', 'Summer,22', 'Revised')):
            rows = ask(text).splitlines()
            events = [json.loads(row[6:]) for row in rows if row.startswith('data: {')]
            table = ''.join(e['choices'][0]['delta'].get('content', '') for e in events if e.get('choices'))
            self.assertEqual(table.splitlines(), ['```csv', 'Quarter,Revenue', value] + [f'Q{i},{i}' for i in range(1,8)] + ['```', '', title + ' catalog entry.'])
            self.assertIn('data: [DONE]', rows)
            self.assertNotIn('Quarter,Revenue', ask(text + '-other'))
        thinking = ask('thinking-fixture-41')
        self.assertLess(thinking.index('Recorded fixture thought A.'), thinking.index('Recorded fixture thought B.'))
        self.assertLess(thinking.index('Recorded fixture thought B.'), thinking.index('Synthetic final answer.'))
        self.assertNotIn('Synthetic final answer.', ask('thinking-fixture-41-other'))
        streamed = ask('paragraphs-48')
        self.assertEqual(streamed.count('旧版很多段。'), 1500)
        self.assertLess(streamed.index('到此为止'), streamed.index('[DONE]'))
        self.assertNotIn('旧版很多段。', ask('paragraphs-48-other'))
    def test_home_deletion_and_model_request_witness(self):
        folder = plan.PROJECT / 'tests/pang/chat'
        retry, mixed = (json.loads(next(folder.glob(f'{n}-*.json')).read_text()) for n in (80,81))
        for scene in (retry, mixed):
            self.assertEqual(scene['page'], 'pages/FoundationPreview')
            self.assertEqual(drive.device_page(scene), 'pages/Index')
            self.assertIn({'restart':True, 'only':'device'}, scene['steps'])
        self.assertEqual(drive.seed_options(retry),' --ps pangSeed rejectFirstDelete')
        self.assertEqual(drive.seed_options(retry, False),' --ps pangSeed no')
        for invalid in [{'seed':False}, {'page':'pages/PangSelectionFailurePreview'}, {'reasoningModel':True}]:
            with self.assertRaises(drive.Stop):
                drive.seed_options({**retry, **invalid})
        with tempfile.TemporaryDirectory() as temp:
            report = Path(temp) / 'scenes' / mixed['name']
            log = Path(temp) / 'model-server.log'
            phone = drive.Phone(600, 900)
            marker = '12:00:00 PANG_CHAT_REQUEST\n'
            log.write_text(marker)
            phone.initial_chat_requests = drive.chat_requests(report)
            check = {'expectChatRequests':1, 'only':'device'}
            self.assertEqual(mixed['steps'].count(check), 2)
            for n in (0, 2):
                log.write_text(marker*(1+n))
                with self.assertRaises(drive.Stop): drive.do(phone, mixed, check, report)
            log.write_text(marker*2)
            self.assertIn('1 次',drive.do(phone, mixed, check, report))
    def test_overlay_fits_the_current_source(self):
        with tempfile.TemporaryDirectory() as folder:
            import shutil; app = Path(folder); shutil.copytree(plan.PROJECT / 'entry/src', app / 'entry/src'); overlay.main(app, HERE / 'overlay'); self.assertIn('示例模型服务', (app / 'entry/src/main/ets/platform/ChatProduct.ets').read_text())
            storage = (app / 'entry/src/main/ets/platform/RuntimeStorage.ets').read_text()
            self.assertLess(storage.index('NativeBridge.rejectFirstDelete = false;'), storage.index('await store.save(before,after,'))
            pages = json.loads((app / 'entry/src/main/resources/base/profile/main_pages.json').read_text())['src']
            self.assertEqual(pages[0], 'pages/Index'); self.assertIn('pages/FoundationPreview', pages)
            self.assertIn('NativeBridge.start', (app / 'entry/src/main/ets/entryability/EntryAbility.ets').read_text())
            data_files = (app / 'entry/src/main/ets/platform/DataFiles.ets').read_text()
            self.assertIn('NativeBridge.trialArtifact?NativeBridge.artifactDestination(name):await new picker.DocumentViewPicker(context).save', data_files)
            self.assertIn('await fs.write(file.fd,part);', data_files)
            self.assertIn('written.size!==bytes.byteLength', data_files)
            bridge = (app / 'entry/src/main/ets/platform/NativeBridge.ets').read_text()
            self.assertIn("throw Error('save permission denied')", bridge)
            self.assertIn('return [fileUri.getUriFromPath(path)];', bridge)
            self.assertNotIn('trialArtifact', (plan.PROJECT / 'entry/src/main/ets/platform/DataFiles.ets').read_text())
            self.assertIn("NativeBridge.trialBackup = undefined;", bridge)
            self.assertIn("seed === 'no' && (read === 'protected' || read === 'plain')", bridge)
            platform = Path('entry/src/main/ets/platform')
            provider = (app / platform / 'TrialBackupPicker.ets').read_text()
            self.assertEqual(provider, (HERE / 'overlay/TrialBackupPicker.ets').read_text())
            self.assertNotIn('fileIo.write', provider)
            self.assertNotIn('fileIo.unlink', provider)
            self.assertFalse((plan.PROJECT / platform / 'TrialBackupPicker.ets').exists())
            # Undo just the two picker calls and local URI mapping. This must
            # recover the whole production adapter, including all validation.
            patched = (app / platform / 'HarmonyBackup.ets').read_text()
            for edge in ("import { NativeBridge } from './NativeBridge';\n",
                         'NativeBridge.trialBackup?NativeBridge.trialBackup.select(options):',
                         'NativeBridge.trialBackup?NativeBridge.trialBackup.save(options):',
                         'NativeBridge.trialBackup?NativeBridge.trialBackup.resolve(uri):'):
                self.assertEqual(patched.count(edge), 1)
                patched = patched.replace(edge, '')
            self.assertEqual(patched, (plan.PROJECT / platform / 'HarmonyBackup.ets').read_text())
    def test_product_never_ships_the_bridge(self):
        for path in (plan.PROJECT / 'entry/src').rglob('*'):
            if path.suffix in ('.ets', '.ts', '.json', '.json5'): self.assertNotIn('NativeBridge', path.read_text(), path)

if __name__ == '__main__': unittest.main()
