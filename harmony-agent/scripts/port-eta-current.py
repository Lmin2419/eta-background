#!/usr/bin/env python3
"""Current PANG regeneration, with the historical compatibility contracts checked independently."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile
from eta_port_common import PROJECT

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check',action='store_true')
    args=parser.parse_args()
    reference=os.environ.get('PANG_REFERENCE')
    if not reference:
        raise SystemExit('Set PANG_REFERENCE to a clean detached bc97071646536047e93e2c1f2ca8a19f68e89816 worktree')
    subprocess.run(['python3',str(PROJECT/'scripts/port-eta-pang.py'),'--eta-root',reference]+(['--check'] if args.check else []),check=True,cwd=PROJECT)
    if not args.check: return
    # Still verify every historical generated asset not explicitly superseded.
    # Superseded files were checked by the strict current generator above.
    superseded={'LICENSE','entry/src/main/ets/platform/EtaFonts.ets'}
    for locale in ('base','en_US','zh_Hant'):
        for kind in ('string','plural'):
            superseded.add(f'entry/src/main/resources/{locale}/element/{kind}.json')
    for locale in ('base','dark'):
        superseded.add(f'entry/src/main/resources/{locale}/element/color.json')
    with tempfile.TemporaryDirectory(prefix='pang-legacy-check-') as temp:
        for script in ('port-eta-strings.py','port-eta-icons.mjs','port-eta-theme.py','port-eta-assets.py','port-eta-branding.py','port-eta-tools.py'):
            runner='node' if script.endswith('.mjs') else 'python3'
            subprocess.run([runner,str(PROJECT/'scripts'/script),'--output-root',temp],check=True,cwd=PROJECT)
        for file in Path(temp).rglob('*'):
            if not file.is_file(): continue
            relative=file.relative_to(temp).as_posix()
            if relative not in superseded and file.read_bytes() != (PROJECT/relative).read_bytes():
                raise ValueError('Historical generated output differs: '+relative)
    print('Legacy compatibility outputs and pinned PANG replacements checked')

if __name__=='__main__': main()
