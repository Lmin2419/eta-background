"""Compare every preview PASS line, including its arguments, with a full run's reviewed scenes.

Use a checkout of the run's source and a log directory containing one <job-id>.log
per shard. Accept raw GitHub job logs or extracts retaining all == and PASS lines.
Only emit metadata and counts. Never emit action arguments, user data or SDK logs.
"""
import argparse
import csv
import json
from pathlib import Path
import re
import runpy

STAMP = re.compile(r'^\d{4}-\d\d-\d\dT[\d:.]+Z ')
NAME = re.compile(r'== ([a-zA-Z0-9_.-]+)$')
PASS = re.compile(r'PASS (\d+) (\{.*\})$')


def collect(folder):
    scenes = {}
    for log in sorted(folder.glob('*.log')):
        if not log.stem.isdecimal():
            raise ValueError('Expected the workflow job number as filename')
        current = None
        for raw in log.read_text(encoding='utf-8-sig').splitlines():
            line = STAMP.sub('', raw)
            title = NAME.fullmatch(line)
            if title:
                name = title.group(1)
                if name in scenes:
                    raise ValueError(f'Duplicate scene {name}')
                current = []
                scenes[name] = (log.stem, current)
            elif line.startswith('PASS '):
                match = PASS.fullmatch(line)
                if not match or current is None:
                    raise ValueError(f'Broken step stream in job {log.stem}')
                current.append((int(match.group(1)), json.loads(match.group(2))))
    return scenes


def verify(project, folder):
    plan = runpy.run_path(str(project/'scripts/ui-preview/shard-plan.py'))
    expected = plan['scenarios'](project)
    results = collect(folder)
    names = {scene['name'] for scene in expected}
    if names != set(results):
        raise ValueError(f'Scene set differs: {sorted(names ^ results.keys())}')
    jobs = {}
    rows = []
    for i, scene in enumerate(expected):
        name = scene['name']
        job, actual = results[name]
        shard = i % plan['SHARDS']
        if jobs.setdefault(shard, job) != job:
            raise ValueError(f'Unexpected job for {name}')
        steps = json.loads((project / scene['path']).read_text(encoding='utf-8'))['steps']
        actions = [(n, s) for n, s in enumerate(steps, 1) if s.get('only') != 'device']
        # True and 1 compare equal in Python, but have different meanings in a selector.
        if not actions or json.dumps(actions, sort_keys=True) != json.dumps(actual, sort_keys=True):
            raise ValueError(f'Step numbers or actions differ for {name} ({len(actual)}/{len(actions)})')
        rows.append((name, scene['path'], scene['sha256'], scene['page'], job, shard+1,
                     len(actions), len(steps)-len(actions),
                     sum('restart' in s and s.get('only') == 'device' for s in steps)))
    if len(set(jobs.values())) != plan['SHARDS']:
        raise ValueError('Expected distinct jobs for all preview shards')
    return rows


if __name__ == '__main__':
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('project', type=Path)
    ap.add_argument('logs', type=Path)
    ap.add_argument('output', type=Path)
    options = ap.parse_args()
    verified = verify(options.project, options.logs)
    with options.output.open('w', encoding='utf-8-sig', newline='') as f:
        writer = csv.writer(f)
        writer.writerow(['scene', 'path', 'scene_sha256', 'page', 'job', 'shard',
                         'preview_steps', 'device_only_steps', 'device_only_restarts'])
        writer.writerows(verified)
    print(len(verified), 'scenes,', sum(row[6] for row in verified), 'preview steps verified,',
          sum(row[7] for row in verified), 'device-only steps pending')
