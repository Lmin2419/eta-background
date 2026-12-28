"""Supplemental visual review using the real FoundationPreview navigation and driver.

Run after run.sh, in the same Previewer environment, with build-dir mode output-dir.
No existing scenario is filtered or changed. A failed path is recorded and makes
the command fail. Review the output with compare-pages.py.
"""
import asyncio
import json
import io
from PIL import Image
import os
from pathlib import Path
import sys
import time
from uitest import Preview

SIZES = {'cover': (600,1540), 'unfolded': (1560,1800), 'dark': (822,1792), 'font200': (822,1792)}
# Product settings only. No phone-control rows or platform actions are invoked.
ROWS = {
    'Models': {'provider':'ModelProviders','model_presets_title':'ModelPresets'},
    'Conversation': {'compaction_settings_title':'ContextCompactionSettings',
                     'conversation_title_settings_title':'ConversationTitleSettings'},
    'Tools': {'settings_tools_list':'Tools', 'web_tools_settings_title':'WebToolsSettings',
              'image_gen_settings_title':'ImageGenSettings', 'route_skills':'Skills',
              'route_mcp_servers':'McpServers','mcp_host_title':'McpServerHost',
              'ui_misc_route_subagents':'Subagents',
              'capability_workspace':'Workspace'},
    'PhoneTasks': {'route_scheduled_tasks':'ScheduledTasks'},
    'Assistant': {'speech_settings_title':'SpeechSettings'},
    'Permissions': {'ui_permission_health_3048bb':'Permissions', 'onboarding_title':'Onboarding'},
    'General': {'eta-appearance-open':'AppearanceSettings'},
    'About': {'data_backup_title':'DataBackup','pang_local_diag_title':'LocalDiagnostics'},
}


LANGUAGES = {'zh_CN':'base', 'zh_TW':'zh_Hant', 'en_US':'en_US'}


def labels(locale, build):
    # Use the actual translated label as the locator. A silent fallback to
    # simplified Chinese must not count as a successful second-language run.
    root = Path(build) / 'target-project/entry/src/main/resources'
    result = {}
    for path in (root/LANGUAGES[locale]/'element').glob('*.json'):
        for item in json.loads(path.read_text(encoding='utf-8')).get('string', []):
            result[item['name']] = item['value']
    return result


class Recorder(Preview):
    # Preserve every JPEG the SDK delivers during transitions. The desktop
    # renderer may coalesce physical vsync frames, so record its own clock.
    async def inspect(self):
        # Retry only the read of the hierarchy. Replaying a tap could dismiss
        # a sheet, flip a switch twice, or navigate somewhere else.
        for attempt in range(3):
            try:
                return await super().inspect()
            except RuntimeError as error:
                if str(error) != 'inspector did not answer' or self.crashed or attempt == 2:
                    raise
                await asyncio.sleep(.6)

    @property
    def frame(self):
        return self.current

    @frame.setter
    def frame(self, value):
        self.current = value
        if value and os.getenv('REVIEW_FRAMES') == '1':
            folder = self.report / 'frames'
            folder.mkdir(exist_ok=True)
            (folder/f'{self.frames + 1:06}-{time.monotonic_ns()}.jpg').write_bytes(value)


class Review:
    def __init__(self, p):
        self.p = p
        self.labels = labels(p.locale,p.build)
        self.results = {}
        self.before = b''

    async def show(self, name):
        # The inspector and the video socket run independently. Drain any
        # transition frames before saving; never accept a missing screenshot.
        if name in ('Tasks', 'Sidebar', 'Settings', 'Home'):
            # A previous tab can have a final pending frame when the inspector
            # already reports the destination. Wait for the new route to paint.
            await asyncio.sleep(4.5)
        else:
            await asyncio.sleep(2.5 if self.p.width > 1200 else 1.45)
        for _ in range(18):
            frame = self.p.frames
            if self.p.frame and name == 'Home':
                with Image.open(io.BytesIO(self.p.frame)) as current:
                    lo, hi = current.convert('L').getextrema()
                if hi - lo < 95:  # loading background only
                    await asyncio.sleep(.45)
                    continue
            if name in ('GlobalSearch','SettingsSearch','SettingsSearchEmpty','LocalSearchEmpty','InterfaceScaleDialog','ScheduledTaskEditor','McpServerAdd','SettingsSearchCleared'):
                # A blinking caret alone continually invalidates the video.
                # Require the inspected layout and all visible text to settle.
                await self.p.inspect()
                old = self.p.elements()
                await asyncio.sleep(.9)
                await self.p.inspect()
                if self.p.frame and self.p.frame != self.before and old == self.p.elements():
                    break
                continue
            await asyncio.sleep(2.2 if self.p.width > 1200 else 1.55)
            if self.p.frames == frame and self.p.frame and self.p.frame != self.before:
                break
        else:
            raise RuntimeError('no settled frame for '+name)
        await self.p.inspect()
        if not self.p.frame or self.p.crashed or self.p.errors:
            raise RuntimeError(self.p.errors[:1] or 'missing rendered frame')
        # inspect() can itself take long enough to receive a late transition.
        # Only save the last stable picture, never an earlier frame number.
        if name in ('Home','Tasks','Sidebar','Settings','Projects','DesktopSessions'):
            for _ in range(6):
                last = self.p.frames
                await asyncio.sleep(1.5)
                if last == self.p.frames and self.p.frame != self.before:
                    break
            else:
                raise RuntimeError('route still rendering '+name)
        with Image.open(io.BytesIO(self.p.frame)) as shot:
            if shot.size != (self.p.width, self.p.height):
                raise RuntimeError('unexpected frame size for '+name+': '+str(shot.size))
        self.p.screenshot(name)
        self.results[name] = {'state':'captured','frame':self.p.frames}
        print(name, 'captured', flush=True)

    async def find(self, target):
        spec = {'id':target} if isinstance(target,str) else target
        for attempt in range(13):
            await self.p.inspect()
            node = self.p.find(spec)
            if node:
                x, y, w, h = node['rect']
                # The synthetic share bar on the launch fixture covers the
                # last rows in the tree. Scroll the target above the bar.
                bottom = self.p.height - (180 if self.p.page == 'pages/PangLaunchHomePreview' else 24)
                if h >= 16 and 50 < y + h/2 < bottom:
                    return node
            if attempt in (5,9):
                w, h = self.p.width, self.p.height
                # A header can cover a row at the start of a scrolled list.
                reverse = node and node['rect'][1] < 80
                y1, y2 = (.28,.75) if reverse else (.75,.3)
                await self.p.swipe(w*.49,h*y1,w*.49,h*y2,.45)
            await asyncio.sleep(.35)
        raise RuntimeError('missing visible control '+str(spec))

    async def tap(self, target):
        # A transitioning route can publish its destination and a control
        # rectangle before the row reaches its final position.
        node = await self.find(target)
        for _ in range(6):
            await asyncio.sleep(.35)
            newer = await self.find(target)
            if newer['rect'] == node['rect']:
                break
            node = newer
        else:
            raise RuntimeError('control still moving '+str(target))
        self.before = self.p.frame
        await self.p.tap(node)
        await asyncio.sleep(.95)

    async def back(self):
        self.before = self.p.frame
        self.p.command('BackClicked')
        await asyncio.sleep(1.5)

    async def settings(self):
        await self.tap('eta-history-open')
        await self.show('Sidebar')
        await self.tap({'a11y':self.labels['action_settings']})
        await self.find('pang-settings-category-Models')
        await self.show('Settings')

    async def row(self, page, control):
        target = {'text':self.labels['pang_local_diag_title']} if page=='LocalDiagnostics' else {'id':control}
        await self.tap(target)
        for _ in range(12):
            await self.p.inspect()
            if page=='LocalDiagnostics' and self.p.find({'text':self.labels['pang_local_diag_check']}):
                break
            if not self.p.find(target):
                break
            await asyncio.sleep(.4)
        else:
            raise RuntimeError('row still visible after opening '+control)
        if page == 'Memory':
            await self.find('pang-memory-mode-edit')
        if page == 'Characters':
            await self.find('character-create-empty')
        if page == 'LocalDiagnostics':
            await self.find({'text':self.labels['pang_local_diag_check']})
        await self.show(page)
        if page == 'Memory':
            await self.tap('pang-memory-mode-edit')
            await self.find({'type':'TextArea'})
            await self.show('MemoryEditor')
            await self.tap('pang-memory-mode-preview')
            await self.find('pang-memory-mode-edit')
        elif page == 'ModelProviders':
            await self.tap('provider-add-custom')
            await self.find('provider-name')
            await self.show('ModelProviderNew')
            await self.back()
            await self.tap('provider-row-preview')
            await self.find('provider-name')
            await self.show('ModelProviderDetail')
            await self.back()
        elif page == 'AppearanceSettings':
            await self.tap('pang-interface-scale-open')
            await self.find('pang-interface-scale-input')
            await self.show('InterfaceScaleDialog')
            await self.tap('pang-interface-scale-cancel')
            await self.tap('pang-appearance-theme')
            await self.find({'text':self.labels['appearance_theme_dark']})
            await self.show('ThemeMenu')
            await self.back()
            await self.find('pang-appearance-theme')
        elif page == 'ConversationTitleSettings':
            await self.tap('aux-model')
            await self.find({'text':self.labels['conversation_title_settings_follow_conversation']})
            await self.show('TitleModelSheet')
            await self.back()
            await self.find('aux-model')
        elif page == 'SpeechSettings':
            for control_id, label, child in [
                    ('speech-open-recognition','SpeechRecognition','speech-recognition-enabled'),
                    ('speech-open-synthesis','SpeechSynthesis',{'text': self.labels['speech_asr_system']})]:
                await self.tap(control_id)
                await self.find(child)
                await self.show(label)
                if label=='SpeechRecognition' and 'SpeechOss' in os.getenv('REVIEW_GROUPS','').split(','):
                    await self.tap('speech-engine')
                    await self.tap('speech-engine-file')
                    await self.find('speech-oss-open')
                    await self.show('SpeechFile')
                    await self.tap('speech-oss-open')
                    await self.find({'text':self.labels['speech_oss_region']})
                    await self.show('SpeechOss')
                    await self.tap('speech-oss-save')
                    await self.find({'id':'speech-oss-feedback','contains':'Bucket / AccessKey'})
                    await self.show('SpeechOssError')
                    await self.back()
                    await self.find('speech-recognition-enabled')
                await self.back()
                await self.find(control_id)
        elif page == 'McpServers':
            add = {'a11y':self.labels['mcp_add_server']}
            await self.tap(add)
            await self.find({'text':self.labels['mcp_server_url']})
            await self.show('McpServerAdd')
            await self.tap({'text':self.labels['action_cancel']})
            await self.find(add)
        elif page == 'ScheduledTasks':
            await self.tap('scheduled-first')
            await self.find('scheduled-name')
            await self.show('ScheduledTaskEditor')
            await self.back()
            await self.find('scheduled-first')
        elif page == 'ImageGenSettings':
            await self.tap('image-gallery')
            await self.find({'text':self.labels['imagegen_gallery_empty_title']})
            await self.show('ImageGenGallery')
            await self.back()
            await self.find('image-config-save')
        elif page == 'DataBackup':
            for button, label in [('pang-backup-protect','BackupEncryption'),('pang-backup-plain','BackupPlain'),
                                  ('pang-data-backup-inventory','BackupInventory'),('pang-data-backup-import','Import')]:
                await self.tap(button)
                if label in ('BackupEncryption','BackupPlain'):
                    # A sheet may leave the originating page mounted. Verify
                    # the foreground controls, not the absence of its parent.
                    if label == 'BackupEncryption':
                        await self.find('pang-backup-password')
                        await self.find('pang-backup-repeat')
                    await self.find({'id':'pang-backup-accept','enabled':label=='BackupPlain'})
                else:
                    for _ in range(12):
                        await self.p.inspect()
                        if not self.p.find({'id':button}):
                            break
                        await asyncio.sleep(.4)
                    else:
                        raise RuntimeError('did not open '+button)
                await self.show(label)
                await self.back()
                await self.find(button)
        elif page == 'Characters':
            await self.tap('character-create-empty')
            await self.find('character-name')
            await self.show('CharacterEditor')
            await self.tap('character-name')
            await self.p.type('botanist')
            await self.find({'id':'character-save', 'enabled':True})
            await self.tap('character-save')
            await self.find('character-start-chat')
            await self.show('CharacterDetail')
            for key, name, control in (
                ('character_detail_edit_persona','CharacterPersona','character-persona-name'),
                ('character_memory_title','CharacterMemory','character-notes-content')
            ):
                await self.tap({'text':self.labels[key]})
                await self.find(control)
                await self.show(name)
                await self.back()
                await self.find({'text':self.labels[key]})
            await self.back()
            await self.find({'a11y':'botanist'})
            await self.show('CharactersSaved')
        await self.back()
        await self.find(target)

    async def calendar(self):
        # Use the same dispatch, approval and history as the home flow.
        # An invalid interval must be rejected before any external handoff.
        await self.tap('eta-composer')
        await self.p.type('calendar-invalid-48')
        await self.tap({'a11y':'发送','enabled':True})
        await self.find({'contains':'Planning 48'})
        await self.show('CalendarConfirm')
        await self.tap({'text':'确认'})
        await self.find({'contains':'这是预览数据'})
        await self.tap({'id':'pang-work-process-header','a11y':'展开工作过程'})
        await self.find({'contains':'日历时间范围无效'})
        await self.show('CalendarError')
        await self.tap({'id':'pang-work-process-header','a11y':'收起工作过程'})
        await self.show('CalendarCollapsed')

    async def run(self, groups):
        if self.p.page == 'pages/PangCharacterOriginalLayoutPreview':
            await self.tap({'a11y':self.labels['action_back']})
            await self.tap('character-fixture-open-app')
        await self.find('eta-composer')
        await asyncio.sleep(2)
        await self.show('Home')
        if 'Notices' in groups:
            if self.p.page != 'pages/PangLaunchHomePreview':
                raise ValueError('notice review requires the synthetic notification service')
            await self.settings()
            await self.tap('pang-settings-category-Permissions')
            await self.tap('pang-settings-row-ui_permission_health_3048bb')
            key = 'permission-chat-notifications'
            for page, label in [('NoticeDisabled','pang_chat_notice_preference_off'),
                                ('NoticeDenied','pang_local_notice_failed'),
                                ('NoticeEnabled','pang_chat_notice_preference_on'),
                                ('NoticeOffAgain','pang_chat_notice_preference_off')]:
                if page != 'NoticeDisabled':
                    await self.tap(key)
                await self.find({'text':self.labels[label]})
                await self.show(page)
            return
        if 'Picker' in groups:
            await self.tap({'a11yContains':self.labels['model_switch_current'].split('%')[0].strip()})
            await self.find('model-picker-close')
            full = self.p.page == 'pages/PangModelPickerProductPreview'
            if full:
                await self.find('effort-slider')
                await self.find('model-picker-search')
            else:
                await self.find('manage-models')
            await self.show('ReasoningPicker' if full else 'ModelSheet')
            await self.tap('model-picker-close')
            await self.find('eta-composer')
            await self.p.inspect()
            if self.p.find({'id':'model-preset-picker-list'}):
                raise RuntimeError('picker did not close')
            return
        if 'Calendar' in groups:
            await self.calendar()
            return
        if 'Panels' in groups and self.p.page == 'pages/FoundationPreview':
            await self.tap('pang-attachment-preview-add')
            await self.find('pang-attachment-pick-image')
            await self.show('AttachmentSheet')
            await self.tap('pang-attachment-preview-close')
            await self.find('eta-composer')
            await self.tap({'a11yContains':self.labels['model_switch_current'].split('%')[0].strip()})
            await self.find('model-picker-close')
            await self.show('ModelSheet')
            await self.tap('model-picker-close')
            await self.find('eta-composer')
            await self.tap('pang-home-local-search')
            await self.find('pang-local-search-input')
            await self.show('GlobalSearch')
            await self.back()
            await self.find('eta-composer')
        if 'Home' in groups and self.p.page == 'pages/FoundationPreview':
            for tab, name in [('tasks','Tasks'),('projects','Projects'),('desktop','DesktopSessions')]:
                await self.tap('pang-hub-tab-'+tab)
                if tab == 'tasks':
                    await self.find('pang-tasks-tab-running')
                await self.show(name)
                if tab == 'desktop':
                    await self.tap('desktop-settings')
                    await self.find('desktop-code')
                    await self.show('DesktopBridgeSettings')
                    await self.back()
                    await self.find('desktop-setup')
                    await self.back()
                else:
                    await self.tap('pang-hub-tab-chat')
                await self.find('eta-composer')
        if not groups or groups == ['Home']:
            return
        await self.settings()
        if 'Community' in groups:
            await self.tap('pang-settings-category-Models')
            await self.tap('pang-settings-row-provider')
            await self.tap('provider-catalog')
            await self.find({'text':self.labels['eta_catalog_snapshot']})
            await self.find({'text':self.labels['pang_catalog_refresh_error']})
            await self.show('CommunityCatalog')
            await self.tap({'text':'302.AI'})
            await self.find('catalog41-protocol-row')
            await self.find({'text':'https://api.302.ai/v1'})
            await self.show('CommunityCatalogProvider')
            await self.back()
            await self.find({'text':self.labels['eta_catalog_snapshot']})
            if groups == ['Community']:
                return
            await self.back()
            await self.find('provider-catalog')
            await self.back()
            await self.find('pang-settings-row-provider')
            await self.back()
            await self.find('pang-settings-category-Models')
        if 'DefaultModel' in groups:
            await self.tap('settings-default-model')
            await self.find('settings-model-close')
            await self.show('DefaultModelChooser')
            await self.tap('settings-model-close')
            await self.find('settings-default-name')
        if self.p.page == 'pages/PangMemoryInAppPreview':
            await self.tap('pang-settings-category-Conversation')
            await self.show('Category-Conversation')
            await self.row('Memory','pang-settings-row-memory')
            return
        if self.p.page == 'pages/PangCharacterOriginalLayoutPreview':
            await self.tap('pang-settings-category-Tools')
            await self.show('Category-Tools')
            await self.row('Characters','pang-settings-row-eta_characters')
            return
        if 'Usage' in groups:
            await self.tap({'text':self.labels['pang_usage_title']})
            await self.find({'text':self.labels['usage_empty_summary']})
            await self.show('Usage')
            await self.back()
            await self.find({'text':self.labels['pang_usage_title']})
        for category, items in ROWS.items():
            if category not in groups:
                continue
            key = 'pang-settings-category-'+category
            await self.tap(key)
            await self.show('Category-'+category)
            for row, page in items.items():
                if os.getenv('REVIEW_PAGES') and page not in os.environ['REVIEW_PAGES'].split(','):
                    continue
                control = row if row.startswith('eta-') else 'pang-settings-row-'+row
                try:
                    await self.row(page, control)
                except Exception as error:
                    self.results[page] = str(error)
                    print(page, error, flush=True)
                    await self.p.inspect()
                    if not any(n['id'].startswith('pang-settings-row-') for n in self.p.nodes()):
                        raise
            await self.back()
            await self.find(key)
        # A scrolled Search is still present in the hierarchy, even when
        # the sticky title intercepts a click at its center. Move it entirely
        # below the bar before focusing it, then validate the typed text.
        for _ in range(5):
            await self.p.inspect()
            search = self.p.find({'id':'pang-settings-search'})
            if search and search['rect'][1] >= 100:
                break
            await self.p.swipe(self.p.width*.45,self.p.height*.31,self.p.width*.45,self.p.height*.88,.55)
            await asyncio.sleep(1.5)
        else:
            raise RuntimeError('settings search remains under the app bar')
        await self.tap('pang-settings-search')
        await asyncio.sleep(.8)
        await self.p.type('zzzz')
        await self.find({'id':'pang-settings-search','text':'zzzz'})
        await self.find({'text':self.labels['hub_settings_search_empty']})
        await self.show('SettingsSearchEmpty')
        await self.tap('pang-settings-clear-empty')
        # In large type, locating General first scrolls the list and changes
        # the evidence. Capture the top first, then check the lower category.
        await self.find('pang-settings-category-Models')
        await self.show('SettingsSearchCleared')
        await self.find('pang-settings-category-General')
        if 'SearchResults' in groups:
            # MCP is searchable in all three locales via the hardware keyboard.
            for _ in range(5):
                await self.p.inspect()
                search = self.p.find({'id':'pang-settings-search'})
                if search and search['rect'][1] >= 100:
                    break
                await self.p.swipe(self.p.width*.45,self.p.height*.31,self.p.width*.45,self.p.height*.88,.55)
                await asyncio.sleep(1.5)
            else:
                raise RuntimeError('cleared search is obscured')
            await self.tap('pang-settings-search')
            await asyncio.sleep(.8)
            await self.p.type('mcp')
            await self.find({'id':'pang-settings-search','text':'mcp'})
            await self.find('pang-settings-row-route_mcp_servers')
            await self.show('SettingsSearch')


async def main(build, mode, out):
    width, height = SIZES[mode]
    folder = Path(out)/mode
    folder.mkdir(parents=True, exist_ok=True)
    if mode == 'font200' and not os.environ.get('PREVIEW_FONT_200'):
        raise RuntimeError('font200 requires a verified native 2x font configuration')
    fixture = os.getenv('REVIEW_FIXTURE','FoundationPreview')
    if fixture not in ('FoundationPreview','PangMemoryInAppPreview','PangCharacterOriginalLayoutPreview','PangModelPickerProductPreview','PangLaunchHomePreview'):
        raise ValueError('unknown review fixture')
    p = Recorder(build,'pages/'+fixture,folder,width,height,320,'dark' if mode=='dark' else 'light')
    p.locale = os.getenv('REVIEW_LOCALE', 'zh_CN')
    if p.locale not in LANGUAGES:
        raise ValueError('review locale must be one of '+str(list(LANGUAGES)))
    review = Review(p)
    groups = os.getenv('REVIEW_GROUPS','Home,Panels,'+','.join(ROWS)).split(',')
    (folder/'locale.txt').write_text(p.locale)
    await p.start()
    try:
        if mode=='font200' and b'[visual-review] ArkUI pipeline font scale 2.0' not in (folder/'previewer.log').read_bytes():
            raise RuntimeError('the renderer did not confirm the scale')
        await review.run(groups)
    except Exception as error:
        review.results['_failure'] = str(error)
        raise
    finally:
        await p.stop()
        (folder/'review.json').write_text(json.dumps(review.results,ensure_ascii=False,indent=2))
    if not review.results or any(not isinstance(value,dict) or value['state']!='captured' for value in review.results.values()):
        raise SystemExit(1)


if __name__ == '__main__':
    asyncio.run(main(*sys.argv[1:]))
