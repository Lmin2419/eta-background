"""Check the Android chat sample and real attachment button after moving the composer inset.

Run in the regular Previewer environment, once for each mode (light, dark, font200).
python3 scripts/ui-preview/check-composer50.py BUILD MODE REPORT
Build pages/PangConversationGallery49. Set REVIEW_FONT_LIBRARY for the font200 run.
"""
import asyncio
import json
import os
from pathlib import Path
import sys

from uitest import Preview, run


def scene(mode):
    if mode not in ('light', 'dark', 'font200'):
        raise ValueError('expected light, dark or font200')
    name = 'home-chat-' + mode
    attach = 'pang-attachment-preview-add'
    text = 'draft50'
    steps = [dict(waitFor=dict(id='gallery-chat', enabled=True), timeout=20)]
    if mode == 'dark':
        steps += [dict(tap=dict(id='gallery-theme'), settle=0.4)]
    steps += [
        dict(tap=dict(id='gallery-chat'), settle=3),
        dict(waitFor=dict(id='eta-chat-message-list'), timeout=22),
        dict(screenshot=name+'-first'),
        dict(wait=8),
        dict(expect=dict(text='第二项再展开说说。')),
        dict(expect=dict(id='eta-composer')),
        dict(expect=dict(id=attach, enabled=True)),
        dict(dump=name),
        dict(tap=dict(id=attach), settle=1.4),
        dict(waitFor=dict(id='pang-attachment-pick-folder'), timeout=10),
        dict(waitFor=dict(id='pang-attachment-folder-purpose'), timeout=10),
        dict(screenshot='attachment-open'),
        dict(tap=dict(id='pang-attachment-preview-close'), settle=1.2),
        dict(waitFor=dict(id='eta-composer'), timeout=10),
        dict(expectMissing=dict(id='pang-attachment-pick-folder')),
        dict(tap=dict(id='eta-composer'), expectChange=False),
        dict(type=text),
        dict(waitFor=dict(id='eta-composer', text=text), timeout=18),
        dict(tap=dict(id=attach), settle=1.4),
        dict(waitFor=dict(id='pang-attachment-pick-folder'), timeout=10),
        dict(tap=dict(id='pang-attachment-preview-close'), settle=1.2),
        dict(waitFor=dict(id='eta-composer', text=text), timeout=10),
        dict(expectMissing=dict(id='pang-attachment-pick-folder')),
        dict(screenshot='draft-preserved'),
    ]
    return dict(name='composer-'+mode, page='pages/PangConversationGallery49',
                screen=dict(width=822, height=1680, density=320, color='dark' if mode == 'dark' else 'light'),
                steps=steps)


def check_bounds(tree):
    controls = {}
    def visit(node):
        key = node.get('$attrs', {}).get('id')
        if key in ('eta-composer', 'pang-attachment-preview-add'):
            controls[key] = tuple(float(n)/2 for n in node['$rect'].split(','))
        for child in node.get('$children', []):
            visit(child)
    visit(tree)
    left, _, width, _ = controls['eta-composer']
    icon, _, w, h = controls['pang-attachment-preview-add']
    if abs(left-icon) >= 2 or min(w, h) < 48 or width <= w:
        raise AssertionError('composer and attachment hit bounds in dp: '+str(controls))
    print('Attachment and input bounds in dp', controls)


if __name__ == '__main__':
    build, mode, folder = sys.argv[1:4]
    Preview.locale = 'en_US'
    out = Path(folder)
    out.mkdir(parents=True, exist_ok=True)
    config = out/('composer-'+mode+'.json')
    config.write_text(json.dumps(scene(mode), indent=2), encoding='utf-8')
    if mode == 'font200':
        library = Path(os.environ['REVIEW_FONT_LIBRARY']).resolve(strict=True)
        os.environ['PREVIEWER_SHIM'] = str(library)+':'+os.environ['PREVIEWER_SHIM']
        os.environ['PREVIEW_FONT_200'] = '1'
    if not asyncio.run(run(build, config, out)):
        sys.exit(1)
    tree = out/('composer-'+mode)/('home-chat-'+mode+'-tree.json')
    check_bounds(json.loads(tree.read_text(encoding='utf-8')))
