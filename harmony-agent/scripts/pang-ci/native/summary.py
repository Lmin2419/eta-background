#!/usr/bin/env python3
"""把几台模拟器的结果合成一张表。用法：summary.py <报告目录> <场景清单 matrix.json>。少一个场景也算没过。"""
import json, sys
from pathlib import Path

def main(folder, matrix):
    rows = [r for f in sorted(Path(folder).rglob('results-*.json')) for r in json.loads(f.read_text())]
    wanted = sum(len(v) for job in json.loads(Path(matrix).read_text())['include'] for v in json.loads(job['runs']).values())
    lines = [f'**{sum(r["ok"] for r in rows)} / {wanted} 走通**（整机 = 真的安装包从首页点进去；部件 = 单独一块，不能当功能完成）', '', '| 场景 | 种类 | 结果 | 步数 | 要滑才看得见 | 被键盘挡过 | 秒 | 卡在哪 |', '| --- | --- | --- | --- | --- | --- | --- | --- |']
    for r in sorted(rows, key=lambda r: (r['ok'], r['kind'] != '整机', r['name'])):
        lines.append(f"| {r['name']} | {r['kind']} | {'走通' if r['ok'] else '**没走通**'} | {r['done']}/{r['steps']} | {r['offscreen'] or ''} | {r.get('covered') or ''} | {r['seconds']} | {r['why'].replace('|', '／').replace(chr(10), ' ')[:300]} |")
    if len(rows) != wanted: lines.append(f'\n**有 {wanted - len(rows)} 个场景没有结果（模拟器没起来或中途断了）。**')
    print('\n'.join(lines)); return len(rows) == wanted and all(r['ok'] for r in rows)

if __name__ == '__main__': sys.exit(0 if main(*sys.argv[1:3]) else 1)
