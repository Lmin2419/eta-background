#!/usr/bin/env python3
"""验收脚本自己的检查：选择器、坐标、分组、假服务、安装包补丁。不需要模拟器。"""
import json, sys, tempfile, threading, unittest, urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path
HERE = Path(__file__).resolve().parent; sys.path.insert(0, str(HERE))
import drive, model_server, overlay, plan  # noqa: E402

def node(kind, box, children=(), **attrs): return {'$type': kind, '$rect': box, '$attrs': attrs, '$children': list(children)}

class Native(unittest.TestCase):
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
            self.assertIn('NativeBridge.start', (app / 'entry/src/main/ets/entryability/EntryAbility.ets').read_text())
    def test_product_never_ships_the_bridge(self):
        for path in (plan.PROJECT / 'entry/src').rglob('*'):
            if path.suffix in ('.ets', '.ts', '.json', '.json5'): self.assertNotIn('NativeBridge', path.read_text(), path)

if __name__ == '__main__': unittest.main()
