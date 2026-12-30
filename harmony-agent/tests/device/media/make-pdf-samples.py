"""Create two local files for the PDF Kit checks documented in 50-media-device.md."""
from pathlib import Path
import sys


def sample():
    objects = [
        b'<< /Type /Catalog /Pages 2 0 R >>',
        b'<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>',
        *[f'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 320 460] /Resources << /Font << /F1 5 0 R >> >> /Contents {number} 0 R >>'.encode()
          for number in (6, 7)],
        b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
    ]
    for label in ('First page - BLUE', 'Second page - GREEN'):
        ink = '0.06 0.25 0.63' if label.startswith('First') else '0.02 0.4 0.26'
        body = f'{ink} rg 24 350 272 70 re f 1 g BT /F1 20 Tf 38 378 Td ({label}) Tj ET\n'.encode()
        objects.append(f'<< /Length {len(body)} >>\nstream\n'.encode() + body + b'endstream')
    content = bytearray(b'%PDF-1.4\n')
    offsets = []
    for number, obj in enumerate(objects, start=1):
        offsets.append(len(content))
        content.extend(f'{number} 0 obj\n'.encode() + obj + b'\nendobj\n')
    start = len(content)
    size = 1 + len(offsets)
    content.extend(f'xref\n0 {size}\n0000000000 65535 f \n'.encode())
    for offset in offsets:
        content.extend(f'{offset:010d} 00000 n \n'.encode())
    content.extend(f'trailer\n<< /Size {size} /Root 1 0 R >>\nstartxref\n{start}\n%%EOF\n'.encode())
    return bytes(content)


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit('python3 tests/device/media/make-pdf-samples.py <new directory>')
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True)
    data = sample()
    (folder / 'two-pages.pdf').write_bytes(data)
    (folder / 'incomplete.pdf').write_bytes(data[:20])
