#!/usr/bin/env python3
"""验收脚本自己的检查：选择器、坐标、分组、假服务、安装包补丁。不需要模拟器。"""
import json, sys, tempfile, threading, unittest, urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path
HERE = Path(__file__).resolve().parent; sys.path.insert(0, str(HERE))
import drive, model_server, overlay, plan  # noqa: E402

def node(kind, box, children=(), **attrs): return {'$type': kind, '$rect': box, '$attrs': attrs, '$children': list(children)}

class Native(unittest.TestCase):
    def test_legacy_history53_has_one_owner_and_never_reseeds_on_restart(self):
        path = 'tests/device/chat/history53.json'
        scene = json.loads((plan.PROJECT / path).read_text())
        self.assertEqual(plan.scenes('refs/heads/harmony/pang-41-chat').count(path), 1)
        self.assertEqual(drive.device_page(scene), 'pages/Index')
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed longHistory53')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        for bad in ({'name':'other'}, {'page':'pages/FoundationPreview'}, {'old':True}, {'longHistory53':False},
                    {'trialImages':True}, {'shotPrompt':True}, {'trialBackup':'plain'}, {'seed':True}):
            with self.assertRaises(drive.Stop): drive.seed_options(dict(scene, **bad))
        steps = scene['steps']
        restart = steps.index({'restart':True})
        for half in (steps[:restart], steps[restart+1:]):
            self.assertIn({'tap':{'id':'eta-history-open'}}, half)
            numbers = [step['scrollEarlier53'] for step in half if 'scrollEarlier53' in step]
            self.assertEqual(numbers[-4:], [6,5,4,1])
            self.assertEqual(numbers, sorted(set(numbers), reverse=True))
            self.assertTrue(any('question-005' in step.get('dump','') for step in half))
            self.assertTrue(any('question-004' in step.get('dump','') for step in half))
        self.assertFalse(any('continueOnFailure' in step or 'only' in step for step in steps))

    def test_legacy_history53_swipes_down_in_the_list_and_refuses_gaps_and_jumps(self):
        scene = json.loads((plan.PROJECT / 'tests/device/chat/history53.json').read_text())
        class Window:
            def __init__(self,frames): self.frames, self.actions = iter(frames), []
            def look(self, command=''):
                if command: self.actions.append(command)
                cells = [node('Text', f'28,{100+80*i},130,30', text='旧版提问%03d' % number)
                         for i,number in enumerate(next(self.frames))]
                self.nodes = drive.flatten(node('List','10,80,350,420', cells, id='eta-chat-message-list'), (380,800))
        sample = Window([[6,7,8],[5,6,7],[4,5,6]])
        self.assertIn('[4, 5, 6]', drive.do(sample,scene,{'scrollEarlier53':4},HERE))
        self.assertEqual(len(sample.actions),2)
        for action in sample.actions:
            self.assertTrue(action.startswith('uitest uiInput swipe '))
            x1,y1,x2,y2 = map(int,action.split()[3:7])
            self.assertTrue(10 < x1 == x2 < 360 and 80 < y1 < y2 < 500)
        for frames in ([[5,6],[7,8]], [[4,6]], [[4,5,5]], [[2,3,4]], [[]], [[6,7]]*15):
            with self.assertRaises(drive.Stop): drive.earlier_page53(Window(frames),scene,4)

    def test_scroll_to_stays_in_the_named_list_when_only_a_sliver_shows(self):
        """data48-gallery-in-app 断过两次的末帧：那条消息只露出几个像素，左侧列表里有同名的一行，以前会一直去滑左侧。"""
        target = {'text': 'same', 'within': {'id': 'chat'}}
        def page(top, left=True):
            return drive.flatten(node('Stack', '0,0,632,968', [
                *([node('Scroll', '0,39,312,901', [node('Text', '56,273,231,18', content='same')], id='side')] if left else []),
                node('Text', '372,51,200,22', content='same', id='title'),
                node('List', '312,95,320,712', [node('Text', f'454,{top},142,26', content='same')], id='chat')]), (632, 968))
        class Phone:
            width, height, swipes, moves = 632, 968, [], True
            def look(self, before=''):
                if before:
                    x1, y1, x2, y2 = map(int, before.split('swipe ')[1].split(' ')[:4]); self.swipes.append((x1, y1, x2, y2))
                    if self.moves and x1 >= 312 and y2 > y1: self.top = 128
                self.nodes = page(self.top)
        for top in (71, 81):
            phone = Phone(); phone.top, phone.swipes = top, []
            self.assertEqual(drive.do(phone, {}, {'scrollTo': target}, None), '')
            self.assertEqual([(x1, y2 > y1) for x1, y1, x2, y2 in phone.swipes], [(472, True)])
        stuck = Phone(); stuck.top, stuck.swipes, stuck.moves = 71, [], False
        with self.assertRaisesRegex(drive.Stop, '还是看不到'): drive.do(stuck, {}, {'scrollTo': target}, None)
        self.assertEqual({x1 for x1, *_ in stuck.swipes}, {472}); self.assertEqual(len(stuck.swipes), 14)

    def test_output_receivers_are_home_only_and_exclusive(self):
        for mode, seed in [('speech','trialOutputSpeech'), ('generated','trialOutputGenerated')]:
            path = 'tests/device/media/output-' + mode + '.json'
            scene = json.loads((plan.PROJECT / path).read_text())
            self.assertEqual(drive.seed_options(scene), ' --ps pangSeed ' + seed)
            self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
            self.assertEqual(plan.scenes('refs/heads/harmony/pang-41-media').count(path), 1)
            for other in ({'old':True}, {'seed':False}, {'page':'pages/FoundationPreview'}, {'devicePage':'pages/Other'},
                          {'trialImages':True}, {'trialSpeech':True}, {'trialArtifact':True}, {'trialBackup':'plain'},
                          {'trialOutput':'other'}, {'rejectChatSpeechWrite':True}, {'syntheticProfileKeys':True},
                          {'name':'other'}, {'settingsModels':True}, {'rejectPresetRead':True}, {'sampleDocument':True}):
                for fresh in (True, False):
                    with self.assertRaises(drive.Stop): drive.seed_options({**scene, **other}, fresh)
            steps = scene['steps']
            self.assertFalse(any('only' in s or 'continueOnFailure' in s or 'tapAt' in s for s in steps))
            self.assertEqual(steps.count({'restart':True}), 1)
            taps = [step['tap'].get('id') for step in steps if 'tap' in step]
            if mode == 'speech':
                self.assertEqual(taps.count('speech-probe-copy'), 2)
                self.assertEqual([s['waitFor']['text'] for s in steps if s.get('waitFor',{}).get('id') == 'speech-probe-copy-result'],
                                 ['复制失败，请重试', '已复制'])
            else:
                self.assertEqual(taps.count('generated-save'), 2)
                self.assertEqual(taps.count('generated-share'), 2)
                self.assertEqual([s['expectImageOutput'] for s in steps if 'expectImageOutput' in s],
                                 ['absent','cancelled','saved','refused','shared','reopened'])
                self.assertIn({'type':'image-output-51'}, steps)
                self.assertEqual([s['tap']['text'] for s in steps if 'text' in s.get('tap',{})], ['确认', 'image-output-51'])
                self.assertEqual([s['tap'] for s in steps if s.get('tap', {}).get('text') == 'image-output-51'],
                                 [{'text':'image-output-51', 'within':{'id':'pang-sidebar-list'}}])
                self.assertIn({'waitFor':{'contains':'生成图片并保存到图库'},'timeout':25}, steps)
    def test_generated_tool_only_for_matching_user_request_and_available_tool(self):
        body = {'messages':[{'role':'user', 'content':'image-output-51'}]}
        self.assertIsNone(model_server.requested_image(body))
        body['tools'] = [{'type':'function','function':{'name':'generate_image'}}]
        tool = model_server.requested_image(body)['function']
        self.assertEqual(tool['name'], 'generate_image')
        self.assertEqual(json.loads(tool['arguments']), {'prompt':'Tiny blue planet','count':1})
        body['messages'].append({'role':'tool','content':'image-output-51'})
        self.assertIsNone(model_server.requested_image(body))
        body['messages'] = [{'role':'user','content':'image-output-51-other'}]
        self.assertIsNone(model_server.requested_image(body))
    def test_image_output_witness_rejects_empty_wrong_and_changed_files(self):
        import base64
        class Phone:
            files = {}
            event = ''
            def hdc(self, *args):
                if args[-2] in self.files: Path(args[-1]).write_bytes(self.files[args[-2]])
            def sh(self, command):
                if command.startswith('cat '): return self.event
                path = command.split('test ! -e ')[1].split()[0]
                return '' if path in self.files or (path.endswith('-event') and self.event) else 'absent'
        phone = Phone()
        scene = json.loads((plan.PROJECT / 'tests/device/media/output-generated.json').read_text())
        def check(stage): return drive.do(phone, scene, {'expectImageOutput':stage}, None)
        with self.assertRaises(drive.Stop): drive.do(None, {'page':'pages/Index'}, {'expectImageOutput':'absent'}, None)
        with self.assertRaises(drive.Stop): check('path')
        saved, shared = [f'{drive.FILES}/pang-trial-{kind}.png' for kind in ('saved','shared')]
        check('absent')
        phone.event = 'cancelled'
        check('cancelled')
        phone.files[saved] = b''
        with self.assertRaises(drive.Stop): check('cancelled')
        phone.event = 'saved'
        with self.assertRaises(drive.Stop): check('saved')
        phone.files[saved] = base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=')
        check('saved')
        phone.event = 'refused'
        check('refused')
        phone.files[shared] = phone.files[saved]
        with self.assertRaises(drive.Stop): check('refused')
        phone.event = 'shared'
        check('shared'); check('reopened')
        phone.files[shared] = base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=')
        with self.assertRaises(drive.Stop): check('reopened')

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

    def test_settings_search_uses_nine_models_only_on_fresh_home(self):
        scene = {'settingsModels':True, 'page':'pages/PangModelPickerProductPreview',
                 'name':'model51-search-default-in-app','devicePage':'pages/Index'}
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed settingsModels')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        for other in ('syntheticProfileKeys', 'reasoningModel', 'old', 'trialImages', 'sampleDocument',
                      'trialSpeech', 'rejectPresetRead', 'rejectFirstDelete', 'catalogUpgrade'):
            with self.assertRaises(drive.Stop):
                drive.seed_options({**scene,other:True})
        for override in ({'page':'pages/FoundationPreview'}, {'devicePage':None}, {'name':'other'}, {'seed':False}):
            with self.assertRaises(drive.Stop):
                drive.seed_options({**scene, **override})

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

    def test_trial_speech_only_in_a_fresh_home_journey(self):
        scene = {'page': 'pages/Index', 'trialSpeech': True}
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed trialSpeech')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        for override in ({'seed':False}, {'old':True}, {'page':'pages/FoundationPreview'},
                         {'devicePage':'pages/PangBoundSpeechPreview'}, {'trialImages':True},
                         {'settingsModels':True}, {'reasoningModel':True}, {'syntheticProfileKeys':True},
                         {'sampleDocument':True}, {'rejectFirstDelete':True}, {'catalogUpgrade':True}, {'rejectPresetRead':True}):
            with self.assertRaises(drive.Stop): drive.seed_options({**scene, **override})

    def test_trial_images_are_exclusive_and_not_recreated_on_restart(self):
        scene={'trialImages':True,'page':'pages/Index'}
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed trialImages')
        self.assertEqual(drive.seed_options(scene,False), ' --ps pangSeed no')
        for override in ({'seed':False}, {'old':True}, {'page':'pages/FoundationPreview'},
                         {'devicePage':'pages/PangGeneratedPreview'}, {'reasoningModel':True},
                         {'sampleDocument':True}, {'rejectFirstDelete':True}, {'syntheticProfileKeys':True}):
            with self.assertRaises(drive.Stop): drive.seed_options({**scene,**override})

    def test_character_trials_start_with_real_home_and_empty_via_delete(self):
        for kind in ('default', 'hero', 'import', 'share'):
            path = 'tests/pang/library/library49-character-' + kind + '-in-app.json'
            scene = json.loads((plan.PROJECT / path).read_text())
            self.assertEqual(plan.scenes('refs/heads/harmony/pang-41-library').count(path), 1)
            self.assertEqual(drive.device_page(scene), 'pages/Index')
            self.assertEqual(drive.seed_options(scene), ' --ps pangSeed role' + kind.capitalize())
            self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
            for bad in ({'trialRole':'wrong'}, {'devicePage':None}, {'trialPicker':'photo'}, {'seed':False},
                        {'name':'other'}, {'old':True}, {'trialBackup':'plain'}, {'trialImages':True}):
                with self.assertRaises(drive.Stop): drive.seed_options({**scene, **bad})
            steps = [step for step in scene['steps'] if step.get('only') != 'preview']
            self.assertEqual(steps[0]['waitFor'], {'id':'eta-composer'})
            self.assertLess(next(i for i,s in enumerate(steps) if s.get('tap',{}).get('id')=='character-delete-confirm'),
                            next(i for i,s in enumerate(steps) if s.get('waitFor',{}).get('id')=='character-create-empty'))
            split = steps.index({'restart':True,'only':'device'})
            self.assertIn({'id':'character-detail-name','text':'muse' if kind=='hero' else 'Nova'},
                          [s.get('waitFor') for s in steps[split+1:]])

    def test_trial_picker_reads_only_current_home_sample_and_never_reseeds(self):
        choices = {'chat49-paths':'folder', 'chat49-photos':'photo', 'data49-image-omission':'photo',
                   'tools49-skill-share':'skill'}
        for name, mode in choices.items():
            path = next((plan.PROJECT / 'tests/pang').rglob(name + '.json'))
            scene = json.loads(path.read_text())
            self.assertEqual(drive.device_page(scene), 'pages/Index')
            self.assertEqual(drive.seed_options(scene), ' --ps pangSeed pick' + mode.capitalize())
            self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no' +
                             (' --ps pangPickerRead skill' if mode == 'skill' else ''))
            self.assertEqual(sum('restart' in s for s in scene['steps']), 1)
            for change in [{'name':'other'}, {'page':'pages/Other'}, {'trialPicker':'unknown'},
                           {'trialPicker':'skill' if mode != 'skill' else 'folder'}, {'seed':False},
                           {'old':True}, {'trialOutput':'speech'}, {'trialImages':True}, {'trialSpeech':True},
                           {'sampleDocument':True}, {'trialBackup':'plain'}, {'settingsModels':True}]:
                for fresh in (False, True):
                    with self.assertRaises(drive.Stop): drive.seed_options({**scene, **change}, fresh)

    def test_regeneration_first_launch_uses_same_nine_models_from_real_home(self):
        root = HERE.parents[2]
        scene = json.loads((root / 'tests/pang/chat/chat51-regenerate-search.json').read_text())
        self.assertEqual(drive.device_page(scene), 'pages/Index')
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed regenerateModels')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        others = ('syntheticProfileKeys', 'old', 'reasoningModel', 'sampleDocument', 'rejectFirstDelete',
                  'settingsModels', 'trialImages', 'trialSpeech', 'catalogUpgrade', 'rejectPresetRead', 'trialArtifact', 'rejectCommandRole')
        for change in [{'seed': False}, {'name': 'different'}, {'page': 'pages/FoundationPreview'},
                       {'devicePage': None}] + [{k: True} for k in others]:
            with self.assertRaises(drive.Stop):
                drive.seed_options({**scene, **change})
        models = "['示例模型','示例推理模型','fixture-a','fixture-b','fixture-c','fixture-d','fixture-e','fixture-f','fixture-extra']"
        self.assertIn('sample.models=' + models, (HERE / 'overlay/ChatProduct.ets').read_text())
        self.assertIn('selected.models=' + models, (root / 'entry/src/main/ets/pages/PangConversationGallery49.ets').read_text())
        restart = scene['steps'].index({'restart': True, 'only': 'device'})
        self.assertIn({'expectChatRequests': 1, 'only': 'device'}, scene['steps'][:restart])
        self.assertIn({'expectChatRequests': 2, 'only': 'device'}, scene['steps'][restart+1:])

    def test_read_live_search_controls_only_when_selection_handles_hide_the_sheet(self):
        screen = (416, 848)
        page = node('Column','[0,0],[416,1096]', [node('Text','[30,35],[165,76]',id='pang-chat-subtitle',content='示例模型')])
        field = node('TextInput','66.000000,588.000000,260.000000,44.000000', id='chat-regenerate-search', text='', focused=True)
        cancel = node('Button','[345,588],[392,632]', id='chat-regenerate-search-cancel', label='取消')
        def inspect(first, second=cancel, base=page):
            return drive.inspected_nodes({'windowTree':base, 'attachedSearch':[first,second]}, screen)
        # Same call as Phone.look. Reading the next frame must never carry these controls forward.
        actual=inspect(field)
        self.assertEqual([v['id'] for v in actual if v['id']],['pang-chat-subtitle','chat-regenerate-search','chat-regenerate-search-cancel'])
        self.assertEqual(drive.focused_input_top(actual[-2],'chat-regenerate-search'),588)
        self.assertEqual(actual[-1]['text'],'取消')
        self.assertEqual(drive.inspected_nodes(page,screen),drive.flatten(page,screen))
        missing = drive.flatten(page,screen)
        for stale in [node('TextInput','[66,588],[326,632]', id='chat-regenerate-search', focused=False),
                      node('TextInput','[66,588],[326,632]', id='another-field', focused=True),
                      node('TextInput','[66,1110],[326,1154]', id='chat-regenerate-search', focused=True),
                      node('TextInput','[66,588],[326,632]', id='chat-regenerate-search', focused=True, opacity=0)]:
            self.assertEqual(inspect(stale),missing)
        self.assertEqual(inspect(field,page),missing)
        # Never repair a control already present, even if it is disabled or offscreen.
        offscreen = node('TextInput','[66,1110],[326,1154]', id='chat-regenerate-search', focused=True)
        self.assertEqual(inspect(field,base=offscreen),drive.flatten(offscreen,screen))
        self.assertEqual(inspect(field, node('Button','[345,850],[392,894]',id='chat-regenerate-search-cancel')),missing)
        self.assertEqual(inspect(field, node('Button','[345,588],[392,632]',id='chat-regenerate-search-cancel', enabled=False)),missing)

    def test_regeneration_keyboard_targets_only_the_focused_visible_field_without_a_second_tap(self):
        from types import SimpleNamespace
        scene = json.loads((plan.PROJECT / 'tests/pang/chat/chat51-regenerate-search.json').read_text())
        field = 'chat-regenerate-search'
        self.assertEqual(scene['typeIntoFocusedField'], field)
        calls = []

        def run(settings, target=field, actual=field, focused=True, top=588, disappear=False):
            calls.clear()
            tree = node('TextInput', f'[66,{top}],[326,{top + 44}]', id=actual, focused=focused)
            def look(cmd=''):
                calls.append(cmd)
                if disappear and cmd: phone.nodes = []
            phone = SimpleNamespace(field={'id': target}, spot=(196,610), keyboard=248,
                                    nodes=drive.flatten(tree,(416,848)), look=look)
            drive.do(phone, settings, {'type':'absent'}, None)

        for on in (True, 'true'):
            run(scene, focused=on)
            self.assertEqual(len(calls), 2)
            self.assertTrue(calls[1].startswith('uitest uiInput text absent '))
        for kwargs in ({'focused': False}, {'focused':'false'}, {'actual':'eta-composer'}, {'top':835}, {'top':1134}):
            with self.assertRaises(drive.Stop):
                run(scene, **kwargs)
            self.assertEqual(calls, [''])
        with self.assertRaises(drive.Stop):
            run(scene, disappear=True)
        self.assertEqual(len(calls), 2)
        run({})
        self.assertTrue(calls[1].startswith('uitest uiInput inputText 196 610 absent '))
        run(scene, target='eta-composer', actual='eta-composer')
        self.assertTrue(calls[1].startswith('uitest uiInput inputText 196 610 absent '))

    def test_command_role_failure_only_occurs_on_the_first_installation(self):
        scene = json.loads((plan.PROJECT / 'tests/pang/chat/chat51-command-recovery.json').read_text())
        self.assertEqual(drive.device_page(scene), 'pages/Index')
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed rejectCommandRole')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        others = ('syntheticProfileKeys', 'old', 'reasoningModel', 'sampleDocument', 'rejectFirstDelete',
                  'settingsModels', 'trialImages', 'trialSpeech', 'trialArtifact', 'catalogUpgrade', 'rejectPresetRead', 'regenerateModels')
        for change in [{'seed': False}, {'name': 'different'}, {'page': 'pages/FoundationPreview'},
                       {'devicePage': None}] + [{k: True} for k in others]:
            with self.assertRaises(drive.Stop):
                drive.seed_options({**scene, **change})
        sample = '{"version":1,"roles":[{"id":"command-role-51","name":"reader51","description":"Role command sample"}]}'
        self.assertIn(sample, (HERE / 'overlay/NativeBridge.ets').read_text())
        self.assertIn(sample, (plan.PROJECT / 'entry/src/main/ets/pages/PangConversationGallery49.ets').read_text())
        split = scene['steps'].index({'restart': True, 'only': 'device'})
        for steps in [scene['steps'][:split], scene['steps'][split+1:]]:
            self.assertIn({'expectChatRequests': 0, 'only': 'device'}, steps)
            self.assertTrue(any(s.get('waitFor') == {'id': 'character-detail-name', 'text': 'reader51'} for s in steps))
        self.assertIn({'tap': {'id': 'chat-command-retry'}}, scene['steps'][:split])
        self.assertIn({'expectMissing': {'id': 'chat-command-retry'}}, scene['steps'][split+1:])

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

    def test_only_disposable_home_scene_can_reject_one_chat_speech_write(self):
        scene = json.loads((plan.PROJECT / 'tests/device/model/chat-read-retry.json').read_text())
        self.assertEqual(drive.device_page(scene), 'pages/Index')
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed rejectChatSpeechWrite')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        others = ('syntheticProfileKeys', 'old', 'reasoningModel', 'sampleDocument', 'rejectFirstDelete',
                  'settingsModels', 'trialImages', 'trialSpeech', 'trialArtifact', 'catalogUpgrade',
                  'rejectPresetRead', 'regenerateModels', 'rejectCommandRole')
        invalid = [{'seed':False}, {'name':'wrong'}, {'page':'pages/Index'}, {'devicePage':'pages/PangModelPickerProductPreview'}]
        for patch in invalid + [{key:True} for key in others]:
            with self.assertRaises(drive.Stop):
                drive.seed_options({**scene,**patch})
        self.assertEqual(sum(bool(step.get('restart')) for step in scene['steps']), 2)
        self.assertEqual(sum(step.get('tap',{}).get('id') == 'model-picker-auto-read' for step in scene['steps']), 2)
        self.assertTrue(any(step.get('waitFor',{}).get('id') == 'model-picker-auto-read-error' for step in scene['steps']))
        regular = json.loads((plan.PROJECT / 'tests/pang/model/model51-chat-auto-read-in-app.json').read_text())
        self.assertEqual(drive.seed_options(regular), '')
        storage = Path('entry/src/main/ets/platform/RuntimeStorage.ets')
        self.assertNotIn('refuseChatSpeechWrite', (plan.PROJECT / storage).read_text())
        import shutil
        with tempfile.TemporaryDirectory() as folder:
            app = Path(folder)
            shutil.copytree(plan.PROJECT / 'entry/src', app / 'entry/src')
            overlay.main(app, HERE / 'overlay')
            result = (app / storage).read_text()
            self.assertEqual(result.count("this.key==='speech_preferences' && NativeBridge.refuseChatSpeechWrite(raw)"), 1)
            self.assertIn('return this.db.write(this.key,raw);', result)

    def test_preset_rejection_is_exclusive_one_shot_storage_failure_in_test_copy(self):
        scene = json.loads((plan.PROJECT / 'tests/pang/model/model51-preset-read-in-app.json').read_text())
        self.assertEqual(drive.device_page(scene), 'pages/Index')
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed rejectPresetRead')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        invalid = [{'seed':False}, {'name':'wrong'}, {'page':'pages/FoundationPreview'}, {'devicePage':'pages/PangModelPickerProductPreview'}]
        invalid += [{k:True} for k in ('catalogUpgrade','syntheticProfileKeys','reasoningModel','old','trialImages',
                                       'settingsModels','trialSpeech','sampleDocument','rejectFirstDelete')]
        for patch in invalid:
            with self.assertRaises(drive.Stop):
                drive.seed_options({**scene,**patch})
        self.assertIn({'restart':True,'only':'device'}, scene['steps'])
        storage = Path('entry/src/main/ets/platform/RuntimeStorage.ets')
        self.assertNotIn('NativeBridge.refusePresetRead', (plan.PROJECT / storage).read_text())
        import shutil
        with tempfile.TemporaryDirectory() as folder:
            app = Path(folder)
            shutil.copytree(plan.PROJECT / 'entry/src',app / 'entry/src')
            overlay.main(app,HERE / 'overlay')
            result=(app / storage).read_text()
            self.assertEqual(result.count("this.key==='pang_model_presets_v1' && NativeBridge.refusePresetRead()"),1)
            self.assertIn('return this.db.read(this.key);', result)
            self.assertIn('return this.db.write(this.key,raw);', result)

    def test_cached_catalog_upgrade_and_fresh_catalog_play_the_same_home_journey(self):
        previous = json.loads((plan.PROJECT / 'tests/pang/model/model49-catalog-empty.json').read_text())
        bundled = json.loads((plan.PROJECT / 'tests/device/model/catalog-snapshot.json').read_text())
        self.assertEqual(drive.device_page(previous), 'pages/Index')
        self.assertEqual(bundled['steps'][:3], [
            {'waitFor':{'id':'onboarding-finish'},'timeout':25},
            {'tap':{'id':'onboarding-finish'},'settle':1.7},
            {'waitFor':{'id':'eta-composer'},'timeout':20}])
        self.assertEqual(drive.device_page(bundled), 'pages/Index')
        self.assertEqual(drive.seed_options(previous), ' --ps pangSeed catalogUpgrade')
        self.assertEqual(drive.seed_options(previous, False), ' --ps pangSeed no')
        self.assertEqual(drive.seed_options(bundled), ' --ps pangSeed no')
        self.assertEqual(drive.seed_options(bundled, False), ' --ps pangSeed no')
        for invalid in ({'seed':False}, {'name':'different'}, {'page':'pages/PangModelCatalogPreview'},
                        {'syntheticProfileKeys':True}, {'old':True}, {'reasoningModel':True},
                        {'rejectFirstDelete':True}, {'sampleDocument':True}):
            with self.assertRaises(drive.Stop):
                drive.seed_options({**previous, **invalid})
        self.assertIn({'waitFor':{'text':'可导入提供商（173）'}, 'timeout':15}, previous['steps'])
        self.assertIn({'waitFor':{'text':'可导入提供商（186）'}, 'timeout':15}, bundled['steps'])
        for rows, source, count in ((previous['steps'],'本地缓存目录',173), (bundled['steps'],'内置目录快照',186)):
            split = rows.index({'restart':True, 'only':'device'})
            for section in (rows[:split], rows[split+1:]):
                texts = [s.get('waitFor',{}).get('text') for s in section if s.get('only') != 'preview']
                self.assertIn(source, texts)
                self.assertIn('可导入提供商（%d）' % count, texts)
                self.assertIn('已选 0 / 113 个模型', texts)
                if count == 186:
                    self.assertIn('思考 Off/Low/High/Max', [s.get('waitFor',{}).get('contains') for s in section])
        fresh = iter(bundled['steps'])
        for step in previous['steps']:
            if step.get('only') == 'preview':
                continue
            expected = json.dumps(step, ensure_ascii=False).replace('本地缓存目录', '内置目录快照')
            self.assertIn(json.loads(expected.replace('可导入提供商（173）', '可导入提供商（186）')), fresh)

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
    def test_dock_swipe_starts_inside_the_handle(self):
        phone = drive.Phone(360, 720)
        phone.nodes = drive.flatten(node('Button', '[96,512],[264,556]', id='handle'), (360, 720))
        pull = {'fromCenter': True, 'direction': 'up', 'distance': 2, 'duration': .4}
        with self.assertRaises(drive.Stop): drive.act(phone, {'swipe': pull}, 1)
        pull['on'] = {'id': 'handle'}
        self.assertEqual(drive.act(phone, {'swipe': pull}, 1), 'uitest uiInput swipe 180 534 180 446 220')
        pull['direction'] = 'down'
        self.assertEqual(drive.act(phone, {'swipe': pull}, 1), 'uitest uiInput swipe 180 534 180 622 220')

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
        with self.assertRaises(urllib.error.HTTPError) as rejected:
            ask('quota-prefix-51')
        with rejected.exception as result:
            self.assertEqual(result.code, 429)
            self.assertEqual(result.headers.get('Retry-After'), '0')
            data = result.read()
            self.assertGreater(len(data), 65536)
            self.assertEqual(json.loads(data[:16384])['error'],
                             {'code':'insufficient_quota','message':model_server.PRIVATE})
        self.assertIn('[DONE]', ask('quota-prefix-51-other'))
        review = ask('review-fixture-49')
        first = json.loads(review.splitlines()[0].removeprefix('data: '))['choices'][0]
        self.assertEqual(first['finish_reason'], 'tool_calls')
        self.assertEqual(len(first['delta']['tool_calls']), 1)
        call = first['delta']['tool_calls'][0]['function']
        self.assertEqual(call['name'], 'file_read')
        self.assertEqual(json.loads(call['arguments']), {'name': 'Missing.md'})
        self.assertIn('[DONE]', review)
        self.assertNotIn('tool_calls', ask('review-fixture-49-extra'))
        for text, amount in (('chart-card-49', 24), ('revise-chart-49', 57)):
            rows = ask(text).splitlines()
            events = [json.loads(row[6:]) for row in rows if row.startswith('data: {')]
            card = ''.join(e['choices'][0]['delta'].get('content', '') for e in events if e.get('choices'))
            self.assertEqual(card, '```chart\n{"kind":"bar","title":"Weekly","data":[["Mon",'+str(amount)+'],["Tue",33]]}\n```')
            self.assertIn('data: [DONE]', rows)
            self.assertNotIn('Weekly', ask(text + '-other'))
        def calls_for(text):
            data = ask(text)
            self.assertIn('[DONE]', data)
            event = json.loads(data.splitlines()[0].removeprefix('data: '))['choices'][0]
            self.assertEqual(event['finish_reason'], 'tool_calls')
            return event['delta']['tool_calls']
        note, = calls_for('file-fixture-49')
        self.assertEqual(note['function']['name'], 'file_read')
        self.assertEqual(json.loads(note['function']['arguments']), {'name': 'Notes.md'})
        for question in ('plan-fixture-49', 'notice-fixture-49'):
            plan_call, = calls_for(question)
            self.assertEqual(plan_call['function']['name'], 'update_plan')
            steps = json.loads(plan_call['function']['arguments'])['steps']
            self.assertEqual([(s['text'], s['status']) for s in steps],
                             [('Map', 'done'), ('Draft', 'doing'), ('Record', 'skipped'), ('Review', 'todo')])
        for i, (label, entry) in enumerate(zip(('天气助手', '行程助手'), calls_for('parallel49'), strict=True)):
            self.assertEqual(entry['id'], 'parallel-' + str(i))
            self.assertEqual(entry['function']['name'], 'subagent')
            self.assertEqual(json.loads(entry['function']['arguments']),
                             dict(description=label, readonly=True, prompt='核对行程'))
            result = ask('[' + label + ']\n核对行程')
            self.assertLess(result.index('核对中。'), result.index('核对完成。'))
        for text in ('file-fixture-49', 'plan-fixture-49', 'notice-fixture-49', 'parallel49'):
            self.assertNotIn('tool_calls', ask(text + '-extra'))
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
        running = ask('running-strip-49')
        self.assertLess(running.index('Preparing\\nCollecting sources'), running.index('这是预览数据'))
        self.assertIn('data: [DONE]', running)
        self.assertNotIn('Collecting sources', ask('running-strip-49-other'))
        streamed = ask('paragraphs-48')
        self.assertEqual(streamed.count('旧版很多段。'), 1500)
        self.assertLess(streamed.index('到此为止'), streamed.index('[DONE]'))
        self.assertNotIn('旧版很多段。', ask('paragraphs-48-other'))
        for name, count, last in [('sources-49', 2, '明日风力'), ('many-sources-49', 16, '气象报告 16')]:
            stream = ask(name)
            self.assertIn('天气晴朗 [1]。明天有风 [2]。', stream)
            self.assertIn('天气晴朗 [1]。明天有风 [2]。', source)
            self.assertNotIn('tool_calls', stream)
            self.assertLess(stream.index('annotations'), stream.index('[DONE]'))
            frames = [json.loads(line[6:])['choices'][0]['delta'] for line in stream.splitlines()
                      if line.startswith('data: {') and 'annotations' in line]
            self.assertEqual(len(frames), 1)
            references = frames[0]['annotations']
            self.assertEqual(len(references), count)
            self.assertEqual(references[-1]['url_citation']['title'], last)
            self.assertEqual(references, model_server.source_annotations(name))
        self.assertNotIn('annotations', ask('sources-49-other'))
    def test_home_document_seed_is_fresh_and_exclusive(self):
        folder = plan.PROJECT / 'tests/pang/chat'
        for name in ('chat49-file-full', 'chat49-file-preview'):
            scene = json.loads((folder / (name + '.json')).read_text())
            self.assertEqual(drive.device_page(scene), 'pages/Index')
            self.assertEqual(drive.seed_options(scene), ' --ps pangSeed sampleDocument')
            self.assertIn({'only': 'device', 'restart': True}, scene['steps'])
            self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
            for invalid in ({'seed': False}, {'name': 'anything'}, {'reasoningModel': True},
                            {'syntheticProfileKeys': True}, {'rejectFirstDelete': True},
                            {'page': 'pages/PangSelectionFailurePreview'}):
                with self.assertRaises(drive.Stop):
                    drive.seed_options({**scene, **invalid})

    def test_workspace_draft_uses_real_local_path_across_process_restart(self):
        scene = json.loads((plan.PROJECT / 'tests/device/chat/workspace-draft.json').read_text())
        self.assertEqual(drive.device_page(scene), 'pages/Index')
        self.assertEqual(drive.seed_options(scene), ' --ps pangSeed sampleDocument')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        rows = scene['steps']
        start = rows.index({'restart': True})
        self.assertIn({'type': '/workspace/Notes.md'}, rows[:start])
        self.assertIn({'type': '/workspace'}, rows[:start])
        self.assertNotIn({'type': '/workspace/Notes.md'}, rows[start:])
        self.assertIn({'id': 'pang-attachment-page', 'contains': 'Preview row 1'},
                      [r.get('waitFor') for r in rows[start:]])

    def test_home_tool_responses_and_wait_states(self):
        from unittest.mock import patch
        def run(text, tool=None):
            rows = [dict(role='user', content=text)]
            if tool:
                rows.append(dict(role='tool', tool_call_id=tool, content='ok'))
            body = dict(messages=rows)
            events = []
            with patch.object(model_server.time, 'sleep') as sleep:
                done = model_server.chat_stream(body, model_server.asked(body), events.append)
            return done, events, sleep
        self.assertFalse(run('wait-fixture-49')[0])
        run('wait-fixture-49')[2].assert_called_once_with(7.5)
        run('wait-fixture-49-extra')[2].assert_not_called()
        run('notice-fixture-49', 'plan-49')[2].assert_called_once_with(13.75)
        run('plan-fixture-49', 'plan-49')[2].assert_not_called()
        done, events, _ = run('parallel49', 'parallel-1')
        self.assertTrue(done)
        self.assertIn('已核对两份报告。', events[0])
        self.assertEqual(json.loads(events[1])['usage']['total_tokens'], 42)
        self.assertFalse(run('parallel49', 'parallel-0')[0])

        self.assertEqual(model_server.chat_tools('child49-malformed'), [])
        parent = model_server.chat_tools('child49')[0]
        self.assertEqual(parent['function']['name'], 'subagent')
        self.assertEqual(json.loads(parent['function']['arguments']),
                         dict(description='天气助手',prompt='整理天气预报',readonly=True,fork=True))
        handled, events, _ = run('[天气助手]\n整理天气预报')
        self.assertTrue(handled)
        self.assertIn('核对预报来源。', events[0])
        self.assertEqual(json.loads(events[1])['choices'][0]['delta']['tool_calls'][0]['id'], 'child-search-49')
        for call, text in [('child-search-49','天气预报：晴。'),('child-preview-49','分身已返回。')]:
            handled, events, _ = run('child49', call)
            self.assertTrue(handled)
            self.assertIn(text, events[0])
            self.assertEqual(json.loads(events[1])['usage']['prompt_tokens_details']['cached_tokens'], 8)
        self.assertEqual(model_server.chat_tools('[天气助手]\n检查只读工具')[0]['function']['name'], 'file_write')
        run('[天气助手]\n等待下一份预报')[2].assert_called_once_with(45)
        run('stop-tools-52','stop-search-52')[2].assert_called_once_with(15)
        self.assertEqual(model_server.chat_tools('search-failure-52')[0]['function']['name'], 'web_search')
        self.assertFalse(model_server.chat_tools('stop-tools-52 extra'))

    def test_english_stop_only_in_selected_disposable_scenes(self):
        self.assertEqual(drive.locale_options({}), '')
        for stem in ['stop-en', 'stop-tool-en']:
            path = 'tests/device/chat/' + stem + '.json'
            scene = json.loads((plan.PROJECT / path).read_text())
            self.assertIn(path, plan.scenes('refs/heads/harmony/pang-41-chat'))
            self.assertEqual(drive.device_page(scene), 'pages/Index')
            self.assertEqual(drive.locale_options(scene), ' --ps pangTrialLocale en')
            for change in [dict(name='other'),dict(trialLocale='en extra'),dict(screen={})]:
                with self.assertRaises(drive.Stop):
                    drive.locale_options(dict(scene, **change))
            self.assertEqual(sum(s.get('restart',False) for s in scene['steps']),1)
            self.assertEqual(sum(s.get('waitFor',{}).get('text') == 'Stopped' for s in scene['steps']),2)
            self.assertEqual(sum(s.get('expectMissing',{}).get('contains') == '已停止' for s in scene['steps']),2)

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
    def test_product_retry_window_and_replay_use_real_http_status_and_request_counts(self):
        from unittest.mock import patch
        import urllib.error
        server = ThreadingHTTPServer(('127.0.0.1', 0), model_server.Handler)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        def ask(text):
            body = dict(stream=True, messages=[dict(role='user', content=text)])
            req = urllib.request.Request(f'http://127.0.0.1:{server.server_port}/v1/chat/completions',
                                         data=json.dumps(body).encode())
            with urllib.request.build_opener(urllib.request.ProxyHandler({})).open(req) as reply:
                return reply.read().decode()
        with patch.object(model_server.time, 'sleep', lambda _: None):
            for text in ('retry-cold-51', 'retry-now-51', 'model-failure-503-fixture'):
                with self.assertRaises(urllib.error.HTTPError) as failure:
                    ask(text)
                with failure.exception as result:
                    self.assertEqual(result.code, 503)
                    self.assertIn(model_server.PRIVATE, result.read().decode())
                    self.assertEqual(result.headers.get('Retry-After'), '55' if text.startswith('retry-') else None)
            with self.assertRaises(urllib.error.HTTPError) as failure:
                ask('retry-expiry-51')
            with failure.exception as result:
                self.assertEqual(result.code, 503)
                self.assertEqual(result.headers.get('Retry-After'), '18')
                self.assertIn(model_server.PRIVATE, result.read().decode())
            self.assertIn('列表第二项', ask('retry-now-51'))
            self.assertIn('列表第二项', ask('retry-expiry-51'))
        for name, requests in [('retry-now', 2), ('retry-cold', 1), ('retry-expiry', 2), ('model-outage', 2)]:
            scene = json.loads((plan.PROJECT / ('tests/device/chat/' + name + '.json')).read_text())
            self.assertEqual(drive.device_page(scene), 'pages/Index')
            self.assertEqual(drive.seed_options(scene), '')
            rows = scene['steps']
            split = rows.index({'restart': True})
            self.assertIn({'expectChatRequests': 1}, rows[:split])
            self.assertIn({'expectChatRequests': requests}, rows[split+1:])
            if name == 'retry-expiry':
                self.assertFalse(any(step.get('tap', {}).get('id') == 'chat-retry-now' for step in rows))
            if name.startswith('retry-'):
                self.assertIn({'expectMissing': {'id':'chat-retry-now'}}, rows[split+1:])
                self.assertIn({'expectMissing': {'id':'chat-retry-seconds'}}, rows[split+1:])

    def test_overlay_fits_the_current_source(self):
        with tempfile.TemporaryDirectory() as folder:
            import shutil; app = Path(folder); shutil.copytree(plan.PROJECT / 'entry/src', app / 'entry/src'); overlay.main(app, HERE / 'overlay'); self.assertIn('示例模型服务', (app / 'entry/src/main/ets/platform/ChatProduct.ets').read_text())
            scaled = 'entry/src/main/ets/platform/EtaAppearance.ets'
            rendered = (app / scaled).read_text()
            self.assertIn("NativeBridge.content()==='pages/PangDesktopWorkspacePreview'?baseline:compactDensity49(baseline,size.width)", rendered)
            self.assertNotIn('PangDesktopWorkspaceAdjustedPreview', rendered)
            self.assertNotIn('NativeBridge', (plan.PROJECT / scaled).read_text())
            role = (app / 'entry/src/main/ets/platform/PangLocalRoles.ets').read_text()
            self.assertIn('NativeBridge.rejectCommandRole?new CommandRoleStorage', role)
            self.assertLess(role.index('NativeBridge.rejectCommandRole=false;'), role.index("throw Error('First command role read unavailable')"))
            self.assertIn('return super.read();', role)
            storage = (app / 'entry/src/main/ets/platform/RuntimeStorage.ets').read_text()
            self.assertLess(storage.index('NativeBridge.rejectFirstDelete = false;'), storage.index('await store.save(before,after,'))
            pages = json.loads((app / 'entry/src/main/resources/base/profile/main_pages.json').read_text())['src']
            self.assertEqual(pages[0], 'pages/Index'); self.assertIn('pages/FoundationPreview', pages)
            selected = plan.scenes('refs/heads/harmony/pang')
            required = {drive.device_page(json.loads((plan.PROJECT / scene).read_text())) for scene in selected}
            self.assertEqual(required - set(pages), set())
            self.assertIn('pages/PangSettingsGallery49', pages)
            self.assertEqual(len(set(pages)), len(pages))
            official = json.loads((plan.PROJECT / 'entry/src/main/resources/base/profile/main_pages.json').read_text())['src']
            self.assertNotIn('pages/PangSettingsGallery49', official)
            self.assertFalse(set(pages).difference(official) & {'pages/PangMemoryLongImageSelectionFixture'})
            self.assertTrue((app / 'entry/src/main/ets/platform/SampleImages.ts').is_file())
            self.assertTrue((app / 'entry/src/main/ets/platform/TableSamples.ts').is_file())
            platform = app / 'entry/src/main/ets/platform'
            import base64, io, zipfile
            zipped = (platform / 'TrialSkillZip.ts').read_text().split("'")[1]
            with zipfile.ZipFile(io.BytesIO(base64.b64decode(zipped, validate=True))) as skill:
                self.assertEqual(skill.read('timer/assets/example.txt'), b'offline sample')
                self.assertIn('description: 提醒我处理日常事项。', skill.read('timer/SKILL.md').decode())
            self.assertFalse((plan.PROJECT / 'entry/src/main/ets/platform/TrialSkillZip.ts').exists())
            trial = (platform / 'pang/media/ChatAttachmentStore.ets').read_text()
            self.assertIn('NativeBridge.trialPicker.folder(options)', trial)
            self.assertIn('NativeBridge.trialPicker.photos(options)', trial)
            self.assertIn('NativeBridge.trialPicker.character({maxSelectNumber:1})', (platform / 'CharacterFiles.ets').read_text())
            self.assertIn('NativeBridge.characterId(uuid)', role)
            page = (platform.parent / 'pages/Index.ets').read_text()
            self.assertIn("if(NativeBridge.trialRole==='roleShare')", page)
            self.assertIn('previewCharacterLink(link,new NativeCardEncoding())', page)
            self.assertIn('this.trialSharedRole=link;', page)
            self.assertNotIn('trialSharedRole', (plan.PROJECT / 'entry/src/main/ets/pages/Index.ets').read_text())
            self.assertIn('pickedAttachmentPath(picked[0],request)', trial)
            self.assertIn('await copySelection(uri,path);', trial)
            self.assertIn('return readSkill(bytes,new SkillCodec(),true);', (platform / 'ImportSkill.ets').read_text())
            self.assertIn('trialTableXlsx', (app / 'entry/src/main/ets/platform/NativeBridge.ets').read_text())
            selected_storage = (app / 'entry/src/main/ets/platform/RuntimeStorage.ets').read_text()
            self.assertIn("this.key==='pang_image_studio'&&NativeBridge.trialImages&&!this.galleryReadAttempted", selected_storage)
            self.assertEqual(selected_storage.count('this.galleryReadAttempted=true;'),1)
            self.assertIn('return this.db.read(this.key);',selected_storage)
            studio = (app / 'entry/src/main/ets/platform/pang/media/ImageStudioPort.ets').read_text()
            self.assertIn('trial.reply(wire.url, wire.headers, wire.body)', studio)
            self.assertIn("if (NativeBridge.trialImages?.cancelledTrial) throw Error('sample removal denied');", studio)
            self.assertLess(studio.index('NativeBridge.trialImages?.cancelledTrial'),studio.index('await fs.unlink(this.path(id));'))
            self.assertNotIn('cancelledTrial',(plan.PROJECT / 'entry/src/main/ets/platform/pang/media/ImageStudioPort.ets').read_text())
            self.assertIn('cancel():void{NativeBridge.trialImages?.cancel();if(this.active)this.detach(this.active);}', studio)
            self.assertRegex(studio, r'if\(this\.active!==req\)return;\s*this\.active=undefined;\s*try\{req\.destroy\(\);\}catch\(_\)\{\}')
            platform = app / 'entry/src/main/ets/platform'
            self.assertTrue((platform / 'SampleSpeech.ets').is_file())
            self.assertEqual((platform / 'SampleOutputs.ets').read_text(), (HERE / 'overlay/SampleOutputs.ets').read_text())
            bridge = (platform / 'NativeBridge.ets').read_text()
            self.assertIn("want.parameters?.pangSeed === 'trialOutputSpeech'", bridge)
            self.assertIn("want.parameters?.pangSeed === 'trialOutputGenerated'", bridge)
            self.assertIn('NativeBridge.trialClipboard = undefined;', bridge)
            self.assertIn('NativeBridge.trialAlbum = undefined;', bridge)
            probe = (platform.parent / 'ui/pang/media/SpeechSystemProbe.ets').read_text()
            self.assertIn('await (NativeBridge.trialClipboard||pasteboard.getSystemPasteboard()).setData(data);', probe)
            self.assertIn('if(data.getProperty().shareOption!==pasteboard.ShareOption.LOCALDEVICE)', probe)
            gallery = (platform / 'pang/media/GeneratedGallery.ets').read_text()
            self.assertIn('NativeBridge.trialAlbum||photoAccessHelper.getPhotoAccessHelper(context)', gallery)
            self.assertIn('NativeBridge.trialAlbum||imageOutputPort(context)', gallery)
            self.assertIn('await fs.copyFile(from.fd,to.fd);await fs.fsync(to.fd);', gallery)
            self.assertIn('if(!photoDestinationsValid(targets,sources))', gallery)
            voice = (platform / 'VoiceDevice.ets').read_text()
            self.assertIn('NativeBridge.trialSpeech?new SampleSpeech():new SpeechService()', voice)
            self.assertIn('NativeBridge.trialSpeech||SpeechService.supported', voice)
            self.assertIn('await req.request(wire.url,options)', studio)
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

    def test_media_services_use_initial_home_and_no_reseed(self):
        for name, mode in [('media49-account-voices-in-app','voices'), ('media49-browser-receipts-in-app','receipts')]:
            scene = json.loads((plan.PROJECT / 'tests/pang/media' / (name + '.json')).read_text())
            self.assertEqual(drive.device_page(scene), 'pages/Index')
            self.assertEqual(drive.seed_options(scene), ' --ps pangMedia ' + mode)
            self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no' + (' --ps pangMedia voices' if mode=='voices' else ''))
            for patch in ({'page':'pages/Test'}, {'name':'other'}, {'mediaSample':'unknown'}, {'trialSpeech':True}, {'seed':False}):
                with self.assertRaises(drive.Stop): drive.seed_options(dict(scene, **patch))
        with tempfile.TemporaryDirectory() as folder:
            import shutil
            main = Path(folder)
            platform = Path('ets/platform')
            live = plan.PROJECT / 'entry/src/main' / platform
            (main / platform).mkdir(parents=True)
            for name in ['VoiceCatalogDevice.ets','BrowserHost.ets']: shutil.copy(live / name, main / platform)
            overlay.media_services(main, HERE / 'overlay')
            self.assertFalse((live / 'MediaSamples.ets').exists())
            self.assertIn("NativeBridge.mediaSample==='voices'", (main / platform / 'VoiceCatalogDevice.ets').read_text())
            browser = (main / platform / 'BrowserHost.ets').read_text()
            self.assertIn('code===BROWSER_READ_SCRIPT', browser)
            self.assertIn('await this.controller.runJavaScript(code)', browser)

    def test_media_refresh_sample_only_runs_for_the_narrow_real_home(self):
        path = 'tests/device/media/browser-narrow-53.json'
        scene = json.loads((plan.PROJECT / path).read_text())
        self.assertEqual(drive.device_page(scene), 'pages/Index')
        self.assertEqual(drive.seed_options(scene), ' --ps pangMedia refresh')
        self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no')
        self.assertEqual(plan.scenes('refs/heads/harmony/pang-41-media').count(path), 1)
        for patch in ({'name':'other'}, {'page':'pages/FoundationPreview'}, {'devicePage':'pages/Test'},
                      {'mediaSample':'receipts'}, {'seed':False}, {'trialSpeech':True}, {'trialOutput':'speech'}):
            for fresh in (True, False):
                with self.assertRaises(drive.Stop): drive.seed_options(dict(scene, **patch), fresh)
        steps = scene['steps']
        self.assertEqual([s['waitFor']['enabled'] for s in steps if s.get('waitFor', {}).get('id') == 'browser-refresh'],
                         [False, True, False])
        self.assertEqual([s['waitFor'].get('text') for s in steps if s.get('waitFor', {}).get('id') == 'browser-address'
                          and 'text' in s['waitFor']], ['https://first.example/', 'first.example', 'again.example'])
        self.assertEqual(sum(s.get('tap', {}).get('id') == 'browser-refresh' for s in steps), 1)
        self.assertFalse(any({'only','continueOnFailure','tapAt'} & set(s) for s in steps))
        with tempfile.TemporaryDirectory() as folder:
            main = Path(folder)
            panel = Path('ets/components/BrowserPanel.ets')
            original = (plan.PROJECT / 'entry/src/main' / panel).read_text()
            (main / panel).parent.mkdir(parents=True)
            (main / panel).write_text(original)
            overlay.browser_refresh_sample(main)
            patched = (main / panel).read_text()
            self.assertNotIn('refreshResponse', original)
            sample, plain = patched.split("      if(NativeBridge.mediaSample==='refresh'){\n")[1].split('      }else{\n      Web(', 1)
            self.assertTrue(sample.endswith('.onInterceptRequest((event)=>refreshResponse(event?.request))\n'))
            self.assertIn('this.loaded(event?.url', sample)
            self.assertIn('this.loaded(event?.url', plain)
            self.assertNotIn('refreshResponse', plain)
            self.assertEqual(patched.count('this.host.controller.refresh();'), original.count('this.host.controller.refresh();'))

    def test_media_voice_catalog_pages_and_failures(self):
        server = ThreadingHTTPServer(('127.0.0.1', 0), model_server.Handler)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        root = f'http://127.0.0.1:{server.server_port}/sample-voices/'
        def page(path, data=None):
            with urllib.request.urlopen(root+path, data=data, timeout=3) as result:
                return json.load(result)
        first = page('first')
        self.assertEqual(first['voices'][1]['id'], 'voice-river')
        self.assertEqual(page(first['next_page_token'])['voices'][0]['voiceId'], 'voice-mist')
        self.assertEqual(page('empty'), {'voices':[]})
        with self.assertRaises(urllib.error.HTTPError) as err: page('denied')
        self.assertEqual(err.exception.code, 403)
        self.assertEqual(page('minimax', b'{"voice_type":"all"}')['voice_cloning'][0]['voice_id'], 'mini-sun')
        with self.assertRaises(urllib.error.HTTPError) as err: page('minimax')
        self.assertEqual(err.exception.code, 404)

    def test_media_receipts_require_the_real_observation_for_the_empty_form(self):
        body = dict(messages=[dict(role='user',content='receipts-49')])
        def calls():
            events=[]
            if not model_server.chat_stream(body, model_server.asked(body), events.append): return []
            return json.loads(events[0])['choices'][0]['delta']['tool_calls']
        self.assertEqual(calls(), [])
        body['tools']=[dict(function=dict(name=n)) for n in ('browser_read','browser_input')]
        read, = calls()
        self.assertEqual(read['function']['name'],'browser_read')
        reply=dict(role='tool',tool_call_id=read['id'],content='{}')
        body['messages'].append(reply)
        self.assertEqual(calls(), [])
        page = dict(url='about:blank',nodes=[dict(tag='INPUT',label='Sample note',id=0)])
        reply['content'] = json.dumps(dict(ok=True,data=dict(observation_id='browser-123-0-1',page=page)))
        write, = calls()
        self.assertEqual(write['function']['name'],'browser_input')
        self.assertEqual(json.loads(write['function']['arguments']),
                         dict(observation_id='browser-123-0-1',node_id=0,text='blue'))
        page['url'] = 'https://example.invalid'
        reply['content'] = json.dumps(dict(ok=True,data=dict(observation_id='browser-123-0-1',page=page)))
        self.assertEqual(calls(), [])

    def test_old_table_uses_only_local_input_files_in_the_disposable_app(self):
        import base64, io, zipfile
        with tempfile.TemporaryDirectory() as temp:
            main = Path(temp)
            (main / 'ets/platform').mkdir(parents=True)
            overlay.table_samples(main)
            source = (main / 'ets/platform/TableSamples.ts').read_text()
            csv, book = [base64.b64decode(line.split("'")[1], validate=True) for line in source.splitlines()]
            self.assertIn(b'"One=two\nB2=not a separate cell",7', csv)
            with zipfile.ZipFile(io.BytesIO(book)) as data:
                self.assertIsNone(data.testzip())
                self.assertIn(b'<c r="A2051"><v>2051</v></c>', data.read('xl/worksheets/sheet1.xml'))
                self.assertIn(b'<c r="AA3"><v>27</v></c>', data.read('xl/worksheets/sheet2.xml'))
        self.assertFalse((plan.PROJECT / 'entry/src/main/ets/platform/TableSamples.ts').exists())
    def test_product_never_ships_the_trial_image_service(self):
        for path in (plan.PROJECT / 'entry/src').rglob('*'):
            if path.suffix in ('.ets', '.ts', '.json', '.json5'):
                text = path.read_text()
                self.assertNotIn('SampleSpeech', text, path)
                self.assertNotIn('SampleOutputs', text, path)
                self.assertNotIn('trialOutput', text, path)
                self.assertNotIn('image-output-51', text, path)
                self.assertNotIn('trialSpeech', text, path)
                self.assertNotIn('SampleImages', text, path)
                self.assertNotIn('galleryexample', text, path)


    def test_task_samples_only_enter_their_own_index_scene(self):
        from types import SimpleNamespace
        for suffix, seed, witness in [('health', 'taskSettings', 'settings'), ('preset-editor', 'taskDenied', 'denied'),
                                      ('update', 'taskUpdates', ''), ('completion', 'taskNoSources', '')]:
            data = json.loads((plan.PROJECT / 'tests/pang/tasks' / f'task49-{suffix}.json').read_text())
            self.assertEqual(drive.device_page(data), 'pages/Index')
            self.assertEqual(drive.seed_options(data), ' --ps pangSeed ' + seed)
            self.assertEqual(drive.seed_options(data, False), ' --ps pangSeed no')
            for extra in ({'old': True}, {'page': 'pages/Index'}, {'trialTask': 'unregistered'}, {'trialSpeech': True}):
                with self.assertRaises(drive.Stop):
                    drive.seed_options(dict(data, **extra))
            steps = [s for s in data['steps'] if 'expectTaskPermission' in s]
            self.assertEqual(steps, [{'expectTaskPermission': witness, 'only': 'device'}] if witness else [])
            for step in steps:
                drive.do(SimpleNamespace(sh=lambda _: witness), data, step, None)
                with self.assertRaises(drive.Stop):
                    drive.do(SimpleNamespace(sh=lambda _: ''), data, step, None)
        self.assertEqual(model_server.pace('local task history'), model_server.pace('local task fixture'))
        self.assertEqual(model_server.pace('ordinary'), 0.5)

    def test_storage_samples_do_not_reseed_on_reopen(self):
        import task_samples
        from types import SimpleNamespace
        for suffix, stages in (('', ['initial', 'cleared', 'cleared']), ('-dark', ['initial', 'initial'])):
            scene = json.loads((plan.PROJECT / 'tests/pang/tasks' / f'task49-storage{suffix}.json').read_text())
            self.assertEqual(drive.device_page(scene), 'pages/Index')
            self.assertEqual(drive.seed_options(scene), ' --ps pangSeed taskStorage')
            self.assertEqual(drive.seed_options(scene, False), ' --ps pangSeed no --ps pangTaskRead storage')
            self.assertEqual([s['expectStorageFiles'] for s in scene['steps'] if 'expectStorageFiles' in s], stages)
            with self.assertRaises(drive.Stop): drive.seed_options(dict(scene, sampleDocument=True))
            for stage in stages:
                step = {'expectStorageFiles': stage}
                files = task_samples.files(scene, stage)
                self.assertEqual(files['pang-trial-crashes.json'], 1229056 if stage == 'initial' else None)
                self.assertEqual(sum(v or 0 for k, v in files.items() if 'generated-images/' in k), 614656 if stage == 'initial' else 0)
                def shell(command):
                    name, = [name for name in files if name in command]
                    return 'absent' if files[name] is None else str(files[name])
                drive.do(SimpleNamespace(sh=shell), scene, step, None)
                with self.assertRaises(drive.Stop):
                    drive.do(SimpleNamespace(sh=lambda _: ''), scene, step, None)

    def test_task_release_uses_the_local_server(self):
        server = ThreadingHTTPServer(('127.0.0.1', 0), model_server.Handler)
        thread = threading.Thread(target=server.serve_forever, daemon=True); thread.start()
        try:
            with urllib.request.urlopen(f'http://127.0.0.1:{server.server_port}/task52/releases', timeout=3) as res:
                release, = json.load(res)
                self.assertEqual(release['tag_name'], 'etax-2031010101-cafe42')
                self.assertEqual(release['assets'], [{'name': 'pang.hap', 'state': 'uploaded'}])
                self.assertTrue(release['html_url'].endswith('/releases/tag/' + release['tag_name']))
        finally:
            server.shutdown(); server.server_close(); thread.join()

    def test_product_never_ships_the_bridge(self):
        for path in (plan.PROJECT / 'entry/src').rglob('*'):
            if path.suffix in ('.ets', '.ts', '.json', '.json5'): self.assertNotIn('NativeBridge', path.read_text(), path)

if __name__ == '__main__': unittest.main()
