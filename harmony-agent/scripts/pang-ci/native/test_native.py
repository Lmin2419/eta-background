#!/usr/bin/env python3
"""验收脚本自己的检查：选择器、坐标、分组、假服务、安装包补丁。不需要模拟器。"""
import json, sys, tempfile, threading, unittest, urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path
HERE = Path(__file__).resolve().parent; sys.path.insert(0, str(HERE))
import drive, model_server, overlay, plan  # noqa: E402

def node(kind, box, children=(), **attrs): return {'$type': kind, '$rect': box, '$attrs': attrs, '$children': list(children)}

class Native(unittest.TestCase):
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
        streamed = ask('paragraphs-48')
        self.assertEqual(streamed.count('旧版很多段。'), 1500)
        self.assertLess(streamed.index('到此为止'), streamed.index('[DONE]'))
        self.assertNotIn('旧版很多段。', ask('paragraphs-48-other'))
    def test_overlay_fits_the_current_source(self):
        with tempfile.TemporaryDirectory() as folder:
            import shutil; app = Path(folder); shutil.copytree(plan.PROJECT / 'entry/src', app / 'entry/src'); overlay.main(app, HERE / 'overlay'); self.assertIn('示例模型服务', (app / 'entry/src/main/ets/platform/ChatProduct.ets').read_text())
            pages = json.loads((app / 'entry/src/main/resources/base/profile/main_pages.json').read_text())['src']
            self.assertEqual(pages[0], 'pages/Index'); self.assertIn('pages/FoundationPreview', pages)
            self.assertTrue((app / 'entry/src/main/ets/platform/SampleImages.ts').is_file())
            self.assertTrue((app / 'entry/src/main/ets/platform/TableSamples.ts').is_file())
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

    def test_product_never_ships_the_bridge(self):
        for path in (plan.PROJECT / 'entry/src').rglob('*'):
            if path.suffix in ('.ets', '.ts', '.json', '.json5'): self.assertNotIn('NativeBridge', path.read_text(), path)

if __name__ == '__main__': unittest.main()
