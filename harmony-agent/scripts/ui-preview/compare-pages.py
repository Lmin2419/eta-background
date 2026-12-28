"""Pair Android references with actual Previewer screenshots, retaining all missing cells.

Usage: python3 scripts/ui-preview/compare-pages.py ANDROID CAPTURES OUTPUT [--components ARCHIVE_ROOT]
CAPTURES/{cover,unfolded,dark,font200}/PageName.jpg. Requires Pillow.
The per-page report distinguishes exact variants, ordinary Android reference
fallbacks and missing pairs. It never declares visual review or test success.
"""
import argparse
import csv
import json
import shutil
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

MODES = ('cover', 'unfolded', 'dark', 'font200')
REFERENCES = {
    'Home':'home-new', 'Chat':'home-chat', 'Sidebar':'hub-sidebar',
    'Projects':'hub-projects', 'ModelSheet':'panel-model', 'AttachmentSheet':'panel-add',
    'Settings':'settings-home', 'DefaultModelChooser':'settings-home-model-chooser', 'SettingsSearch':'settings-search-controls',
    'SettingsSearchEmpty':'settings-search-no-theme', 'GlobalSearch':'global-search',
    'AppearanceSettings':'appearance', 'Import':'LocalConversationImport',
    'Characters':'role-grid', 'Usage':'usage', 'ModelPresets':'model-presets',
    'DataBackup':'backup-encryption', 'BackupEncryption':'backup-password', 'BackupPassword':'backup-password',
    'DesktopChat':'desktop-chat', 'Replying':'capsule-thinking',
    'Selection':'home-multiselect', 'ReplyingAfter':'capsule-thinking', 'HubHome':'hub-home-compose',
    'ReplyText':'selection-panel', 'ReplyTextReopened':'selection-panel',
    'AfterSelection':'home-chat', 'FinishedAfter':'home-chat',
    'SettingsSearchCleared':'settings-home', 'LocalDiagnostics':'local-crash-diagnostics',
    'MoreMenu':'hub-home-actions', 'MemoryEditor':'MemoryEditor',
}


# The Android archive often contains a screen, but no capture after the
# particular action. Show it as a structural reference only, even where
# the display mode matches. Never use it to certify the missing state.
STATE_REFERENCES = {
    'ReplyCopyAll':'selection-panel', 'ReplyCopyOnly':'selection-panel',
    **{name:'hub-projects' for name in (
        'ProjectBlank','ProjectCreated','ProjectDraft','ProjectUndo','ProjectReopened','ProjectRemove')},
    'McpServerAdd':'mcp-oauth-add', 'McpSavedList':'mcp-oauth-list',
    'McpServerDetailReopen':'mcp-oauth-detail', 'McpDeleteConfirm':'mcp-oauth-detail',
    'SpeechOssError':'page-SpeechOss', 'SpeechFile':'page-SpeechRecognition',
    'ScheduledTaskDetailBottom':'ScheduledTaskDetail', 'ScheduledTaskEditCancelled':'ScheduledTaskDetail',
    'ScheduledTaskReopened':'ScheduledTaskDetail', 'ScheduledTaskEditSaved':'ScheduledTaskEditor',
    'ScheduledTaskEditingExisting':'ScheduledTaskEditor', 'ScheduledTaskEditorError':'ScheduledTaskEditor',
    'ScheduledTasksCancelled':'ScheduledTasks', 'ScheduledTaskSaved':'ScheduledTasks', 'DesktopSchedulesEmpty':'DesktopSchedules',
    'DesktopBridgeReopen':'DesktopBridgeSettings', 'DesktopBridgeManual':'DesktopBridgeSettings',
    'DesktopBridgeInvalid':'DesktopBridgeSettings', 'DesktopLinked':'DesktopSessions',
    **{name:'desktop-chat' for name in (
        'DesktopFiles','DesktopEmptyFile','DesktopEmptyFolder','DesktopFileNoMatch',
        'DesktopFilePreview','DesktopFileSearch','DesktopFileUnavailable','DesktopClearGoalDialog',
        'DesktopGoalActive','DesktopGoalPaused','DesktopGoalReopen','DesktopJobOutput',
        'DesktopPermissionOptions','DesktopTeamBoard','DesktopTeamBoardReopen')},
    **{name:'DesktopSchedules' for name in (
        'DesktopScheduleDeleteDialog', 'DesktopScheduleDelivery', 'DesktopScheduleHistoryEmpty',
        'DesktopScheduleHistoryFailed', 'DesktopScheduleInvalid', 'DesktopSchedulePaused',
        'DesktopScheduleReopen', 'DesktopScheduleSaved', 'BeforeSave16', 'BeforeSave27',
        'BeforeSave43', 'DesktopScheduleWorkdays', 'DesktopScheduleHourly', 'DesktopScheduleDailyInterval',
        'DesktopWeekdays','DesktopNoWeekdays','DesktopWeekdaysReopen')},
    **{name:'DesktopSessions' for name in (
        'DesktopSessionMenu','DesktopSessionRename','DesktopSessionArchived',
        'DesktopWorkspaceExpanded','DesktopSearchEmpty','DesktopContentMatch')},
    'DesktopApprovalAccepted':'desktop-chat',
    **{name:'SpeechSettings' for name in (
        'SpeechInitial','SpeechContinuousOn','SpeechContinuousOff','SpeechContinuousReopened','SpeechDisabledReopened')},
    'SpeechSynthesisDraft':'SpeechSynthesis', 'SpeechSynthesisSaved':'SpeechSynthesis',
    **{name:'hub-home-compose' for name in (
        'DraftAfterTabs','DraftReopened','HomeBefore','HomeLabelReady','HomeLabelBack',
        'HomeThinking','HomeThinkingReady','HomeThinkingBack')},
    'HomeLabelPicker':'panel-model','HomeThinkingPicker':'panel-model',
    'FreshSettings':'Settings', 'SettingsUnmatched':'SettingsSearchEmpty',
    'MemoryUnsaved':'Memory', 'MemorySavedDialog':'Memory',
    'MemorySaved':'Memory', 'MemoryClearCancel':'Memory', 'MemoryReopened':'Memory',
    'DesktopChatReopen':'desktop-chat', 'CharactersSaved':'Characters', 'WorkspaceDraft':'Workspace',
    'ToolsOff':'Tools', 'ToolsAll':'Tools', 'ToolsReopen':'Tools',
    'SelectionOne':'home-multiselect', 'SelectionEmpty':'home-multiselect',
    'SelectionCopyError':'home-multiselect', 'SelectionShareError':'home-multiselect',
    'SelectionAnswer':'home-multiselect', 'SelectionDeleteConfirm':'home-multiselect',
    'SelectionDeleteUnmapped':'home-multiselect', 'SelectionDeleteWriteFailed':'home-multiselect',
    'BackupPlain':'DataBackup', 'BackupInventory':'DataBackup',
    'Heading':'home-chat', 'HeadingChanged':'home-chat', 'HeadingReopened':'home-chat',
    'ReasoningPicker':'panel-model', 'HeadingPicker':'panel-model', 'DesktopScheduleRestored':'DesktopSchedules',
    'DesktopForgetDialog':'DesktopBridgeSettings', 'DesktopForgotten':'DesktopSessions',
    'DesktopForgottenReopen':'DesktopBridgeSettings', 'DesktopRetry':'DesktopBridgeSettings',
    'ScheduledTaskResized':'ScheduledTaskDetail', 'ScheduledTaskResizeRetained':'ScheduledTaskDetail',
    'ScheduledTaskErrorDismissed':'ScheduledTaskEditor',
    'ScheduledTaskModelPicker':'panel-model', 'ScheduledTaskModelChanged':'ScheduledTaskEditor',
    'Task-Capsule':'capsule-thinking', 'ChildEffortMenu':'Subagents',
    **{name:'home-chat' for name in (
        'ModelLimit', 'ModelRetried', 'ModelCancel', 'ModelReopened', 'ModelCorrected', 'ModelRecovered')},
    **{name:'Tasks' for name in (
        'Task-Running', 'Task-Stopping', 'Task-CompletedEmpty', 'cancelled-task-center',
        'lost-48-history', 'stop-48-history', 'work-48-history')},
    **{name:'home-chat' for name in (
        'cancelled-reopened', 'completed-chat', 'completed-reopened',
        'incomplete-chat', 'incomplete-reopened', 'incomplete-retried')},
    'McpServerAddAdvanced':'mcp-oauth-add', 'McpServerAddBearer':'mcp-oauth-add',
    'McpServerAddInvalid':'mcp-oauth-add', 'McpServerAddNone':'mcp-oauth-add',
    'McpServerAddReopen':'mcp-oauth-add', 'McpHostSecurity':'McpServers',
    'LoadError':'home-new', 'Recovered':'home-chat',
    'WorkspaceHome':'wide-home-chat', 'WorkspaceHomeDraft':'wide-home-chat',
    'WorkspaceSettings':'Settings','WorkspaceSettingsAbout':'Category-About',
    'WorkspaceSettingsModels':'Category-Models','WorkspaceSettingsProvider':'ModelProviders',
    'WorkspaceSettingsReopened':'Settings',
    'WorkspaceEditCanceled':'wide-home-chat', 'WorkspaceEditFailure':'wide-home-chat',
    'WorkspaceEditResent':'wide-home-chat', 'WorkspaceEditReopened':'wide-home-chat',
    'WorkspaceHeading':'wide-home-chat', 'WorkspaceHeadingChanged':'wide-home-chat',
    'WorkspaceHeadingPicker':'panel-model', 'WorkspaceHeadingReopened':'wide-home-chat',
    'WorkspaceLongReply':'wide-home-chat', 'WorkspaceLongOlder':'wide-home-chat',
    'WorkspaceLongSelected':'wide-home-chat', 'WorkspaceLongReopened':'wide-home-chat',
    **{name:'Category-Models' for name in (
        'effort-initial', 'effort-choices', 'effort-high', 'effort-off',
        'completion-enabled', 'completion-disabled', 'completion-reopened')},

    'McpCallsEmpty':'McpServers', 'McpRotateConfirm':'McpServers', 'McpServerHost':'McpServers',
    'McpServerReopen':'McpServers', 'McpServerRunning':'McpServers',
    'BrowserEmpty':'Browser', 'BrowserError':'Browser', 'BrowserReopen':'Browser',
    'SkillDescription':'Skills', 'SkillManage':'Skills', 'SkillMenu':'Skills',
    'SettingsSearchCleared':'Settings', 'Import':'DataBackup', 'MemoryEditor':'Memory',
    'InterfaceScaleDialog':'AppearanceSettings', 'ThemeMenu':'AppearanceSettings',
    'DesktopApproval':'desktop-chat', 'DesktopControls':'desktop-chat',
    'DesktopNewChat':'desktop-chat', 'DesktopMessageQueued':'desktop-chat',
    'DesktopQueueReopen':'desktop-chat', 'DesktopSteering':'desktop-chat',
    'DesktopContextUsage':'desktop-chat','DesktopTurnTiming':'desktop-chat',
    'DesktopTurnTimingReopen':'desktop-chat',
    'DesktopScheduleDraft':'DesktopSchedules', 'DesktopToolResult':'desktop-chat',
    'TitleModelSheet':'panel-model', 'WorkHistory':'hub-sidebar',
    'SelectionAfterUnmapped':'home-multiselect', 'SelectionBefore':'home-multiselect',
    'SelectionDeleteConfirmBefore':'home-multiselect', 'SelectionDeleteConfirmOldLayout':'home-multiselect',
    'SelectionDeleteWriteFailedBefore':'home-multiselect', 'SelectionEmptyBefore':'home-multiselect',
    'SelectionOneOldLayout':'home-multiselect',
    # These are chat states. Android only provides the surrounding conversation,
    # not the exact transcript, prompt or error dialog. Never label them exact.
    **{name:'home-chat' for name in (
        'LongOlder', 'LongReopened', 'LongReply', 'LongSelected', 'ReplyTextMenu',
        'BubbleMenu', 'SelectFragment', 'SelectFragmentReopen',
        'Http402', 'Http503', 'PartialDisconnect', 'BrokenMarkdown', 'BrokenThought',
        'AnswerRemoved', 'AnswerRemovedRetry', 'CalendarCollapsed', 'CalendarConfirm', 'CalendarError',
        'CodeCopy', 'CodeReopened', 'DeleteCancelled', 'DeleteDialog', 'Editing', 'FormulaCopy',
        'FormulaReopened', 'LinkReopened', 'LinkUnavailable', 'LiveSearch', 'MarkdownLink',
        'MessageMenu', 'QuestionRemoved', 'Retry', 'StoppedMarkdown', 'StoppedThought',
        'TableCopy', 'TableReopened', 'Thinking', 'ThinkingReopened', 'ToolBottom', 'ToolQuestion',
        'ToolReopened', 'ToolResult', 'WorkCollapsed', 'WorkReading', 'WorkReturned',
        'cancel-restored-draft', 'only-revised-answer-remains', 'retained-partial',
        'retained-partial-before', 'retained-retry', 'revised-and-regenerated', 'stopped',
        'svg-card', 'web-card', 'svg-expanded', 'web-expanded')},

    'SpeechSpeedMenu':'SpeechSynthesis', 'SpeechSpeedSaved':'SpeechSynthesis',
    'SpeechSpeedReopened':'SpeechSynthesis',
    'NoticeDisabled':'Permissions', 'NoticeDenied':'Permissions',
    'NoticeEnabled':'Permissions', 'NoticeOffAgain':'Permissions',
    'McpRefreshed':'mcp-oauth-detail', 'McpRefreshReopen':'mcp-oauth-detail',
}


def component_references(root, manifest=None):
    if root is None:
        return {}
    root = root.resolve()
    manifest = manifest or Path(__file__).with_name('component-references.json')
    refs = {}
    for group in json.loads(manifest.read_text(encoding='utf-8'))['groups']:
        images = group['images']
        if set(images) != set(MODES):
            raise ValueError('Incomplete display variants')
        for mode, name in images.items():
            image = (root / name).resolve()
            if (Path(name).is_absolute() or not image.is_relative_to(root) or
                    image.suffix.lower() != '.png' or not image.is_file()):
                raise ValueError(f'Invalid component reference {name}')
            for page in group['pages']:
                if (page, mode) in refs:
                    raise ValueError(f'Duplicate component reference {page} {mode}')
                refs[page, mode] = image
    return refs


def reference(folder, page, mode, components=None):
    stem = REFERENCES.get(page, page)
    if page.startswith('Category-'):
        stem = 'settings-cat-' + page.split('-', 1)[1]
    alternates = {'Sidebar': 'sidebar-empty38', 'Settings': 'refine37-settings'}
    for name in dict.fromkeys(('k10-'+page, 'review37-'+page, alternates.get(page,stem), stem, page)):
        match = folder / f'{name}-{mode}.png'
        if match.is_file():
            return match, True
    # Components can illustrate the same UI in a different state or viewport.
    # Never use them in place of a full direct variant or label them exact.
    if components and (page, mode) in components:
        return components[page, mode], False
    for name in (stem+'-light', 'page-'+page, 'k10-'+page+'-light', stem):
        match = folder / (name+'.png')
        if match.is_file():
            return match, False
    base = 'ScheduledTasks' if page.startswith('Reminder-') else STATE_REFERENCES.get(page)
    if base:
        parent, _ = reference(folder, base, mode)
        return parent, False
    return None, False


def pair(left, right, output, mode, exact):
    with Image.open(left) as android, Image.open(right) as harmony:
        # Keep aspect ratios and the actual full frame on both sides.
        width = min(900, max(android.width, harmony.width))
        def fit(im):
            return im.convert('RGB').resize((width, round(im.height*width/im.width)), Image.Resampling.LANCZOS)
        a, b = fit(android), fit(harmony)
        sheet = Image.new('RGB', (2*width+18, max(a.height, b.height)+52), '#d5d5d5')
        sheet.paste(a, (0,52))
        sheet.paste(b, (width+18,52))
        draw = ImageDraw.Draw(sheet)
        font = ImageFont.load_default(size=18)
        draw.text((8,12), f'Android  {left.name}'+('' if exact else '  [reference only]'), font=font, fill='#181818')
        draw.text((width+26,12), f'HarmonyOS  {right.stem}  {mode}', font=font, fill='#181818')
        output.parent.mkdir(parents=True, exist_ok=True)
        sheet.save(output, quality=93, subsampling=0)


def compare(android, captures, output, components=None):
    refs = component_references(components)
    pages = sorted({p.stem for mode in MODES for p in (captures/mode).glob('*.jpg')} |
                   {p.stem[5:] for p in android.glob('page-*.png')})
    if not pages or not any(any((captures/mode).glob('*.jpg')) for mode in MODES):
        raise SystemExit('No page inventory or capture directory')
    output.mkdir(parents=True, exist_ok=True)
    if (output/'index.csv').exists():
        raise SystemExit('Use a fresh output directory to avoid mixing reviews')
    with (output/'index.csv').open('w', encoding='utf-8-sig', newline='') as index:
        writer = csv.writer(index)
        writer.writerow(('page', 'mode', 'android', 'harmony', 'match', 'pair', 'harmony_only'))
        for page in pages:
            for mode in MODES:
                file = captures/mode/(page+'.jpg')
                dest = output/page/(mode+'.jpg')
                ref, exact = reference(android, page, mode, refs)
                match = 'exact' if exact else 'reference-only'
                unpaired = ''
                if not file.is_file():
                    match = 'no-capture'
                elif not ref:
                    match = 'no-reference'
                    raw = output/'harmony-only'/mode/file.name
                    raw.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copyfile(file, raw)
                    unpaired = str(raw.relative_to(output))
                else:
                    pair(ref, file, dest, mode, exact)
                source = ref.name if ref else ''
                if ref and ref == refs.get((page, mode)):
                    source = ref.relative_to(components.resolve()).as_posix()
                writer.writerow((page, mode, source, file.name if file.is_file() else '',
                                 match, str(dest.relative_to(output)) if file.is_file() and ref else '', unpaired))


if __name__ == '__main__':
    args = argparse.ArgumentParser(description=__doc__)
    for name in ('android', 'captures', 'output'):
        args.add_argument(name, type=Path)
    args.add_argument('--components', type=Path, help='Root of optional Android component archive')
    a = args.parse_args()
    compare(a.android, a.captures, a.output, a.components)
