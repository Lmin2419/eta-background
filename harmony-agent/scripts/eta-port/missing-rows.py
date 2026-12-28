#!/usr/bin/env python3
"""列出安卓界面里有、鸿蒙没用到的文字，按安卓源文件分组。文字没用到，多半就是那一行、那个按钮或那个提示没做。

用法：python3 scripts/eta-port/missing-rows.py --eta-root <安卓参照目录> [--out docs/49-GAPS.md]
只做线索：换了说法会误报，文字在但功能没接会漏报。确认不用做的，写进 missing-rows-ok.txt（名字、空格、原因）。
"""
import argparse, glob, json, re
from pathlib import Path

PROJECT = Path(__file__).resolve().parents[2]
OK = Path(__file__).with_name('missing-rows-ok.txt')
SYSTEM = ('screens/terminal/', 'screens/enhance/', 'IslandCalibration', 'NativeAssistant', 'OneTapGrant', 'AppUpdate', 'CircleSelect')
PHONE = ('screens/safety/', 'HarmonyLinkCard', 'screens/permissions/', 'PermissionHealthStore', 'RunIndicator', 'overlay/', 'CommonTasks', 'AgentToolsCatalogUi')
GROUPS = (('电脑', ('desktop', 'Desktop', 'WorkflowRunCard')), ('任务和定时', ('scheduled', 'tasks/', 'TaskCompletion', 'TaskEvidence', 'Reminder')),
          ('模型和服务商', ('providers', 'Provider', 'models', 'ModelPreset', 'CommunityCatalog')), ('角色、项目、记忆', ('characters', 'Character', 'projects', 'memory', 'Memory', 'Skills', 'skills', 'mcp', 'Subagent')),
          ('语音和图片', ('voice', 'Speech', 'imagegen', 'GeneratedImage', 'library/', 'browser', 'Browser')), ('备份和诊断', ('backup', 'Backup', 'Diagnostics', 'diagnostics', 'usage')),
          ('聊天', ('components/', 'markdown', 'chat', 'Chat', 'Conversation')), ('外壳和设置', ('',)))

def texts(folder):
    found = {}
    for file in sorted(glob.glob(str(folder / 'res/values/*.xml'))) + sorted(glob.glob(str(folder / 'res/values-b+zh+Hans/*.xml'))):
        for name, value in re.findall(r'<string name="([^"]+)"[^>]*>(.*?)</string>', Path(file).read_text(), re.S): found[name] = re.sub(r'\s+', ' ', value).strip()
    return found

def harmony():
    code = '\n'.join(Path(f).read_text() for f in glob.glob(str(PROJECT / 'entry/src/main/ets/**/*.[et]*s'), recursive=True))
    used = set(re.findall(r'app\.(?:string|plural)\.(\w+)', code)) | set(re.findall(r"['\"]([a-z][a-z0-9_]{5,})['\"]", code)); values = set()
    for file in glob.glob(str(PROJECT / 'entry/src/main/resources/base/element/*.json')):
        values |= {row['value'].strip() for row in json.loads(Path(file).read_text()).get('string', []) if row['name'] in used}
    return used, values, code

def missing(eta):
    words = texts(eta / 'app/src/main'); used, values, code = harmony()
    ok = {line.split()[0] for line in OK.read_text().splitlines() if line.strip() and not line.startswith('#')} if OK.exists() else set()
    ui = eta / 'app/src/main/kotlin/io/github/mangi/eta/ui'; rows = []; seen = set()
    for file in sorted(ui.rglob('*.kt')):
        names = list(dict.fromkeys(re.findall(r'R\.string\.(\w+)', file.read_text())))
        gone = [n for n in names if n in words and n not in ok and n not in seen and n not in used and words[n] not in values and not (len(words[n]) > 3 and words[n] in code)]
        seen |= set(gone)
        if gone: rows.append((str(file.relative_to(ui)), len(names), [(n, words[n]) for n in gone]))
    return rows

def group(path):
    if any(k in path for k in SYSTEM): return '系统不给做的'
    if any(k in path for k in PHONE): return '手机操作（不归你）'
    return next(name for name, keys in GROUPS if any(k in path for k in keys))

def main():
    parser = argparse.ArgumentParser(); parser.add_argument('--eta-root', type=Path, required=True); parser.add_argument('--out', type=Path); args = parser.parse_args()
    rows = missing(args.eta_root); by = {}
    for path, total, gone in rows: by.setdefault(group(path), []).append((path, total, gone))
    order = [name for name, _ in GROUPS] + ['手机操作（不归你）', '系统不给做的']
    lines = ['# 49 · 安卓有、鸿蒙还没用到的文字', '', '由 `scripts/eta-port/missing-rows.py` 生成，不要手改。每一条多半对应一行设置、一个按钮、一种状态或一句提示。', '',
             '| 组 | 安卓文件 | 没用到 |', '| --- | --- | --- |'] + [f'| {g} | {len(by.get(g, []))} | {sum(len(r[2]) for r in by.get(g, []))} |' for g in order]
    for g in order[:-2]:
        lines += ['', f'## {g}']
        for path, total, gone in sorted(by.get(g, []), key=lambda r: -len(r[2])):
            lines += ['', f'### `{path}` · 缺 {len(gone)} / 用到 {total}', ''] + [f'- `{n}` {w}' for n, w in gone]
    if args.out: args.out.write_text('\n'.join(lines) + '\n')
    print('\n'.join(lines[6:6 + len(order)]))

if __name__ == '__main__': main()
