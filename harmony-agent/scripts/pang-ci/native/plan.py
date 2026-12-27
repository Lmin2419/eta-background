#!/usr/bin/env python3
"""把场景分给几台模拟器：同一种屏幕大小放一起，按步数摊平。

场景来自 tests/ui、tests/pang/<线>（和预览同一份）以及 tests/device/<线>（只在模拟器里跑，直接放文件就行，不用登记）。
子分支 harmony/pang-41-<线> 只跑自己那一线。用法：plan.py <分支 ref> [台数]，输出 GitHub 用的矩阵。"""
import importlib, json, sys
from pathlib import Path

PROJECT = Path(__file__).resolve().parents[3]
BARS = 39  # 模拟器顶上的状态栏；预览没有，所以屏幕要高出这一截，页面大小才和预览一样

def size(screen):
    density = screen.get('density', 320) / 160
    width, height = screen.get('width', 1264) / density, screen.get('height', 1848) / density
    return f'{-(-int(width) // 8) * 8}x{-(-(int(height) + BARS) // 8) * 8}'

def scenes(ref):
    sys.path.insert(0, str(PROJECT / 'scripts/ui-preview')); shards = importlib.import_module('shard-plan')
    scope = shards.scope_for_ref(ref)
    paths = [s['path'] for s in shards.selected_scenes(PROJECT, scope)]
    device = PROJECT / 'tests/device'
    folders = [device] if scope == 'all' else [device / scope]
    paths += [p.relative_to(PROJECT).as_posix() for folder in folders if folder.is_dir() for p in sorted(folder.rglob('*.json'))]
    return paths

def plan(paths, count):
    groups, names = {}, set()
    for path in paths:
        scene = json.loads((PROJECT / path).read_text())
        if scene['name'] in names: raise SystemExit('场景重名：' + scene['name'])
        names.add(scene['name']); groups.setdefault(size(scene.get('screen', {})), []).append((len(scene['steps']) + 6, path))
    jobs = [{'load': 0, 'runs': {}} for _ in range(max(1, min(count, len(paths))))]
    for shape, items in sorted(groups.items(), key=lambda g: -sum(i[0] for i in g[1])):
        # 小组整组给一台（少开几次机），大组拆开摊平。
        whole = sum(i[0] for i in items) < 400
        if whole:
            job = min(jobs, key=lambda j: j['load']); job['load'] += 40 + sum(i[0] for i in items); job['runs'][shape] = [p for _, p in items]; continue
        for cost, path in sorted(items, reverse=True):
            job = min(jobs, key=lambda j: j['load'] + (0 if shape in j['runs'] else 40))
            if shape not in job['runs']: job['load'] += 40
            job['load'] += cost; job['runs'].setdefault(shape, []).append(path)
    return [{'id': str(i), 'runs': json.dumps({k: sorted(v) for k, v in job['runs'].items()})} for i, job in enumerate((j for j in jobs if j['runs']), 1)]

if __name__ == '__main__': print(json.dumps({'include': plan(scenes(sys.argv[1]), int(sys.argv[2]) if len(sys.argv) > 2 else 6)}, ensure_ascii=False))
