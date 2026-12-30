"""Make ordinary local input files for the table walkthrough in 50-media-device.md."""
import csv
from pathlib import Path
import sys
import zipfile

SHEET = 'http://schemas.openxmlformats.org/spreadsheetml/2006/main'
OFFICE = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships'
REL = 'http://schemas.openxmlformats.org/package/2006/relationships'
MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.'


def samples(folder):
    folder.mkdir(parents=True, exist_ok=False)
    with (folder / 'quoted.csv').open('w', newline='', encoding='utf-8') as stream:
        writer = csv.writer(stream)
        writer.writerows([['Name', 'Count'], ['One=two\nB2=not a separate cell', '7']])
    with zipfile.ZipFile(folder / 'two-sheets.xlsx', 'x', zipfile.ZIP_DEFLATED) as book:
        book.writestr('[Content_Types].xml',
                      '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
                      '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
                      '<Default Extension="xml" ContentType="application/xml"/>'
                      f'<Override PartName="/xl/workbook.xml" ContentType="{MIME}sheet.main+xml"/>'
                      f'<Override PartName="/xl/worksheets/sheet1.xml" ContentType="{MIME}worksheet+xml"/>'
                      f'<Override PartName="/xl/worksheets/sheet2.xml" ContentType="{MIME}worksheet+xml"/></Types>')
        book.writestr('_rels/.rels', f'<Relationships xmlns="{REL}"><Relationship Id="rId1" '
                      f'Type="{OFFICE}/officeDocument" Target="xl/workbook.xml"/></Relationships>')
        book.writestr('xl/workbook.xml', f'<workbook xmlns="{SHEET}" xmlns:r="{OFFICE}"><sheets>'
                      '<sheet name="Rows" sheetId="1" r:id="rId1"/>'
                      '<sheet name="Columns" sheetId="2" r:id="rId2"/></sheets></workbook>')
        book.writestr('xl/_rels/workbook.xml.rels', f'<Relationships xmlns="{REL}">'
                      f'<Relationship Id="rId1" Type="{OFFICE}/worksheet" Target="worksheets/sheet1.xml"/>'
                      f'<Relationship Id="rId2" Type="{OFFICE}/worksheet" Target="worksheets/sheet2.xml"/></Relationships>')
        data = ''.join(f'<row r="{i}"><c r="A{i}"><v>{i}</v></c></row>' for i in range(1, 2052))
        book.writestr('xl/worksheets/sheet1.xml',
                      f'<worksheet xmlns="{SHEET}"><sheetData>{data}</sheetData></worksheet>')
        columns = ''.join(f'<c r="{letter}1"><v>{index}</v></c>' for index, letter in enumerate('ABCDEFGHIJKLMNOPQRST', 1))
        book.writestr('xl/worksheets/sheet2.xml', f'<worksheet xmlns="{SHEET}"><sheetData><row r="1">{columns}</row>'
                      '<row r="3"><c r="AA3"><v>27</v></c></row></sheetData></worksheet>')


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit('python3 tests/device/media/make-table-samples.py <new directory>')
    samples(Path(sys.argv[1]))
