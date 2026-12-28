"""Verify actual switch states and rectangles in media48-voice-read-in-app screenshot trees."""
import argparse
import json
from pathlib import Path

# Each pair is (selected, enabled). Disabling the provider must not erase
# the user's preferences, and a cancelled provider edit must not be saved.
EXPECTED = {
    'SpeechInitial': ((False, False), (True, False)),
    'SpeechContinuousOn': ((True, True), (True, True)),
    'SpeechContinuousOff': ((True, True), (False, True)),
    'SpeechContinuousReopened': ((True, True), (False, True)),
    'SpeechDisabledReopened': ((True, False), (False, False)),
}
ROWS = ('speech-auto-read', 'speech-continuous')


def read_switches(path):
    values = {}
    def visit(node, row=None):
        attrs = node.get('$attrs', {})
        if attrs.get('id') in ROWS:
            row = attrs['id']
        if row and node.get('$type') == 'Toggle':
            if row in values:
                raise ValueError(f'{path}: duplicate {row}')
            checked = str(attrs['isOn']).lower()
            enabled = attrs['enabled']
            if checked not in ('true', 'false') or type(enabled) is not bool:
                raise ValueError(f'{path}: invalid switch state {row}')
            rect = tuple(map(float, node['$rect'].split(',')))
            if len(rect) != 4 or min(rect[2:]) <= 0:
                raise ValueError(f'{path}: invalid switch bounds {row}')
            values[row] = ((checked == 'true', enabled), rect)
        for child in node.get('$children', []):
            visit(child, row)
    visit(json.loads(path.read_text(encoding='utf8')))
    return [values[row] for row in ROWS]


def verify(folder):
    if json.loads((folder/'result.json').read_text(encoding='utf8'))['ok'] is not True:
        raise ValueError(f'{folder}: scenario did not pass')
    initial = None
    for name, expected in EXPECTED.items():
        switches = read_switches(folder/(name+'-tree.json'))
        state = tuple(s[0] for s in switches)
        positions = tuple(s[1] for s in switches)
        if state != expected:
            raise ValueError(f'{folder}/{name}: {state} != {expected}')
        if initial is None:
            initial = positions
        if positions != initial:
            raise ValueError(f'{folder}/{name}: moved from {initial} to {positions}')
    print(folder.name, len(EXPECTED), initial)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directories', type=Path, nargs='+')
    for directory in parser.parse_args().directories:
        verify(directory)
