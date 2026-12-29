#!/usr/bin/env python3
"""Check ProjectsHubTab.kt and ProjectEmptyChatState.kt from native fixture trees."""
import json
import sys
from pathlib import Path

errors = []


def check(name, actual, expected):
    print(f'{name}: {actual:.1f} / {expected:.1f} dp')
    if abs(actual - expected) >= 2:
        errors.append(name)


def controls(path):
    tree = json.loads(path.read_text())
    density = float(tree['$resolution'])
    nodes = {}

    def collect(node):
        key = node.get('$attrs', {}).get('id', '')
        if key.startswith('project-'):
            nodes[key] = [float(n) / density for n in node['$rect'].split(',')]
        for child in node.get('$children', []):
            collect(child)

    collect(tree)
    return float(tree['width']) / density, nodes


def one(nodes, prefix):
    key, = (name for name in nodes if name.startswith(prefix))
    return nodes[key]


def projects(path, new_chat):
    width, nodes = controls(path)
    create = one(nodes, 'project-hub-create')
    card = one(nodes, 'project-card-')
    title = one(nodes, 'project-hub-title-')
    menu = one(nodes, 'project-hub-menu-')
    check('create.top', create[1], 8)
    check('create.right', width - create[0] - create[2], 16)
    check('create.height', create[3], 48)
    check('card.left', card[0], 16)
    check('card.width', card[2], width - 32)
    check('card.top', card[1], 8 + 48 + 12)
    check('menu.height', menu[3], 48)
    check('menu.top', menu[1] - card[1], 6)
    check('menu.right', width - 16 - menu[0] - menu[2], 4)
    check('title.left', title[0] - card[0], 14 + 36 + 12)
    check('title.height', title[3], 22)
    if new_chat:
        action = one(nodes, 'project-hub-new-')
        label = one(nodes, 'project-hub-path-')
        check('actions.gap', menu[0] - action[0] - action[2], 0)
        check('actions.height', action[3], 48)
        check('label.left', label[0], title[0])
        check('label.gap', label[1] - title[1] - title[3], 0)
        check('label.height', label[3], 18)
        check('empty.height', card[3], 6 + 48 + 6 + 18 + 14)
    else:
        chat = one(nodes, 'project-hub-chat-')
        date = one(nodes, 'project-hub-time-')
        check('chat.height', chat[3], 44)
        check('chat.top', chat[1] - card[1], 6 + 48 + 6)
        check('chat.bottom', card[1] + card[3] - chat[1] - chat[3], 6)
        check('date.height', date[3], 18)
        check('date.trailing', width - 16 - date[0] - date[2], 16)


def empty(path):
    _, nodes = controls(path)
    wrapper = nodes['project-empty']
    name = nodes['project-empty-name']
    label = nodes['project-empty-path']
    guide = nodes['project-empty-guide']
    edit = nodes['project-empty-edit']
    files = nodes['project-empty-files']
    check('name.inset', name[0] - wrapper[0], 28)
    check('name.width', name[2], wrapper[2] - 56)
    check('name.top', name[1] - wrapper[1], 48 + 12)
    check('name.height', name[3], 22)
    check('path.gap', label[1] - name[1] - name[3], 6)
    check('path.height', label[3], 18)
    check('guide.gap', guide[1] - label[1] - label[3], 4)
    check('guide.height', guide[3], 18)
    check('files.height', files[3], 44)
    check('files.gap', files[1] - guide[1] - guide[3], 16)
    check('edit.height', edit[3], 44)
    check('edit.gap', edit[0] - files[0] - files[2], 8)
    check('buttons.bottom', wrapper[1] + wrapper[3] - files[1] - files[3], 0)


hub = Path(sys.argv[1])
projects(hub / '41-library-project-hub/projects-hub-reference-tree.json', False)
projects(hub / 'library49-project-folder-in-app/ProjectCreated-tree.json', True)
if len(sys.argv) == 3:
    empty(Path(sys.argv[2]) / 'library49-project-empty-in-app/EmptyProjectSaved-tree.json')
if errors:
    raise SystemExit('Differences of 2dp or more: ' + ', '.join(errors))
