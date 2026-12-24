"""Combine XML per partition, preserving failing cases. Never infer green from partial inputs."""
import os
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def collect(kind, root, minimum):
    combined = ET.Element('testsuites')
    failures = []
    seen = {}
    total = 0
    for index in range(3):
        folder = root / f'{kind}-{index}'
        paths = sorted(folder.rglob('TEST-*.xml'))
        if not paths:
            failures.append(f'missing {folder}')
        for path in paths:
            suite = ET.parse(path).getroot()
            combined.append(suite)
            for case in suite.findall('testcase'):
                key = case.get('classname'), case.get('name')
                if seen.setdefault(key, index) != index:
                    failures.append(f'duplicate {key}')
                total += 1
                if case.find('failure') is not None or case.find('error') is not None:
                    failures.append(f'failed {key}')
    if total < minimum:
        failures.append(f'{total} < {minimum}')
    combined.set('tests', str(total))
    ET.ElementTree(combined).write(f'{kind}.xml', encoding='utf-8', xml_declaration=True)
    with open(os.getenv('GITHUB_STEP_SUMMARY', os.devnull), 'a') as out:
        print(f'### {kind} · {total} tests', *failures, sep='\\n', file=out)
    print(kind, total, failures)
    return not failures


if __name__ == '__main__':
    sys.exit(0 if collect(sys.argv[1], Path('parts'), int(sys.argv[2])) else 1)
