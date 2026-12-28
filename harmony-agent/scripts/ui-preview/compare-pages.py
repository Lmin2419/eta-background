"""Pair Android references with actual Previewer screenshots, retaining all missing cells.

Usage: python3 scripts/ui-preview/compare-pages.py ANDROID CAPTURES OUTPUT
CAPTURES/{cover,unfolded,dark,font200}/PageName.jpg. Requires Pillow.
The per-page report distinguishes exact variants, ordinary Android reference
fallbacks and missing pairs. It never declares visual review or test success.
"""
import argparse
import csv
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
    'AfterSelection':'home-chat', 'FinishedAfter':'home-chat',
    'SettingsSearchCleared':'settings-home', 'LocalDiagnostics':'local-crash-diagnostics',
    'MoreMenu':'hub-home-actions', 'MemoryEditor':'MemoryEditor',
}


# The Android archive often contains a screen, but no capture after the
# particular action. Show it as a structural reference only, even where
# the display mode matches. Never use it to certify the missing state.
STATE_REFERENCES = {
    'McpServerAdd':'mcp-oauth-add', 'McpSavedList':'mcp-oauth-list',
    'McpServerDetailReopen':'mcp-oauth-detail', 'McpDeleteConfirm':'mcp-oauth-detail',
    'SpeechOssError':'page-SpeechOss', 'SpeechFile':'page-SpeechRecognition',
    'ScheduledTaskDetailBottom':'ScheduledTaskDetail', 'ScheduledTaskEditCancelled':'ScheduledTaskDetail',
    'ScheduledTaskReopened':'ScheduledTaskDetail', 'ScheduledTaskEditSaved':'ScheduledTaskEditor',
    'ScheduledTaskEditingExisting':'ScheduledTaskEditor', 'ScheduledTaskEditorError':'ScheduledTaskEditor',
    'ScheduledTaskSaved':'ScheduledTasks', 'DesktopSchedulesEmpty':'DesktopSchedules',
    'DesktopBridgeReopen':'DesktopBridgeSettings', 'DesktopBridgeManual':'DesktopBridgeSettings',
    'DesktopBridgeInvalid':'DesktopBridgeSettings', 'DesktopLinked':'DesktopSessions',
    'DesktopChatReopen':'desktop-chat', 'CharactersSaved':'Characters', 'WorkspaceDraft':'Workspace',
    'ToolsOff':'Tools', 'ToolsAll':'Tools', 'ToolsReopen':'Tools',
    'SelectionOne':'home-multiselect', 'SelectionEmpty':'home-multiselect',
    'SelectionCopyError':'home-multiselect', 'SelectionShareError':'home-multiselect',
    'SelectionAnswer':'home-multiselect', 'SelectionDeleteConfirm':'home-multiselect',
    'SelectionDeleteUnmapped':'home-multiselect', 'SelectionDeleteWriteFailed':'home-multiselect',
    'BackupPlain':'DataBackup', 'BackupInventory':'DataBackup',
}


def reference(folder, page, mode):
    stem = REFERENCES.get(page, page)
    if page.startswith('Category-'):
        stem = 'settings-cat-' + page.split('-', 1)[1]
    alternates = {'Sidebar': 'sidebar-empty38', 'Settings': 'refine37-settings'}
    for name in dict.fromkeys(('k10-'+page, 'review37-'+page, alternates.get(page,stem), stem, page)):
        match = folder / f'{name}-{mode}.png'
        if match.is_file():
            return match, True
    for name in (stem+'-light', 'page-'+page, 'k10-'+page+'-light', stem):
        match = folder / (name+'.png')
        if match.is_file():
            return match, False
    base = STATE_REFERENCES.get(page)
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


def compare(android, captures, output):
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
                ref, exact = reference(android, page, mode)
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
                writer.writerow((page, mode, ref.name if ref else '', file.name if file.is_file() else '',
                                 match, str(dest.relative_to(output)) if file.is_file() and ref else '', unpaired))


if __name__ == '__main__':
    args = argparse.ArgumentParser(description=__doc__)
    for name in ('android', 'captures', 'output'):
        args.add_argument(name, type=Path)
    a = args.parse_args()
    compare(a.android, a.captures, a.output)
