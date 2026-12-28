"""Lay out three Previewer runs side by side and list English Han-text candidates.

Pass the three capture directories for the same device mode and a fresh output
directory. Filenames, locale markers, inspector trees and dimensions must match.
A Han character may belong to fixture data. Review each candidate in the frame.
"""
import argparse
import csv
import gzip
import json
from pathlib import Path
import re
from types import SimpleNamespace

from PIL import Image, ImageDraw, ImageFont
from uitest import Preview

LOCALES = ('zh_CN', 'zh_TW', 'en_US')


def english_candidates(folder, name):
    path = folder / (name + '-tree.json')
    if path.is_file():
        tree = json.loads(path.read_bytes())
    else:
        with gzip.open(str(path) + '.gz') as stream:
            tree = json.load(stream)
    width, height = float(tree['width']), float(tree['height'])
    for node in Preview.nodes(SimpleNamespace(tree=tree)):
        x, y, w, h = node['rect']
        if min(w, h) <= 0 or x+w <= 0 or x >= width or y+h <= 0 or y >= height:
            continue
        for field in ('text', 'placeholder', 'a11y'):
            value = node[field]
            if isinstance(value, str) and re.search('[\u3400-\u9fff\uf900-\ufaff]', value):
                yield name, node['type'], node['id'], field, value


def inventory(folder, locale):
    if (folder / 'locale.txt').read_text().strip() != locale:
        raise ValueError(f'Wrong locale in {folder}')
    report = json.loads((folder/'review.json').read_bytes())
    pages = {p.stem for p in folder.glob('*.jpg')}
    if not pages or pages != set(report) or not all(report[p]['state'] == 'captured' for p in pages):
        raise ValueError(f'Incomplete captures in {folder}')
    for name in pages:
        tree = folder / (name+'-tree.json')
        if not tree.is_file() and not Path(str(tree)+'.gz').is_file():
            raise ValueError(f'Missing inspector tree {tree}')
    return pages


def compare(folders, output):
    inventories = [inventory(f, lang) for f, lang in zip(folders, LOCALES, strict=True)]
    pages = inventories[0]
    if any(group != pages for group in inventories):
        raise ValueError('Page sets differ between locales')
    output.mkdir(parents=True, exist_ok=False)
    font = ImageFont.load_default(size=20)
    suspects = []
    for name in sorted(pages):
        sheet = None
        for i, (folder, lang) in enumerate(zip(folders, LOCALES)):
            with Image.open(folder / (name+'.jpg')) as im:
                if sheet is None:
                    w, h = im.size
                    sheet = Image.new('RGB', (3*w+16, h+40), '#dedede')
                elif im.size != (w, h):
                    raise ValueError(f'Different capture sizes for {name}')
                x = i*(w+8)
                ImageDraw.Draw(sheet).text((x+10, 8), lang+'    '+name, font=font, fill='#181818')
                sheet.paste(im, (x, 40))
        sheet.save(output / (name+'.jpg'), quality=94, subsampling=0)
        suspects.extend(english_candidates(folders[-1], name))
    with (output / 'english-review.csv').open('w', encoding='utf-8-sig', newline='') as stream:
        writer = csv.writer(stream)
        writer.writerow(['page','type','id','source','candidate'])
        writer.writerows(suspects)
    print(f'{len(pages)} pages x {len(LOCALES)} languages, {len(suspects)} English review candidates')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for key in (*LOCALES, 'output'):
        parser.add_argument(key, type=Path)
    args = parser.parse_args()
    compare([getattr(args, lang) for lang in LOCALES], args.output)
