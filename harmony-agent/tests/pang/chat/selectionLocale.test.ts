import test from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

test('selection Android plural and share string have their own valid resource file in all three languages',()=>{
  for(const [locale,share,formats] of [
    ['base','分享',['已复制 %d 条']],
    ['en_US','Share',['Copied %d message','Copied %d messages']],
    ['zh_Hant','分享',['已複製 %d 則']]
  ] as const){
    const base=new URL('../../../entry/src/main/resources/'+locale+'/element/',import.meta.url);
    const strings=JSON.parse(readFileSync(new URL('pang_line_chat.json',base),'utf8'));
    const plurals=JSON.parse(readFileSync(new URL('pang_line_chat_plural.json',base),'utf8'));
    assert.deepEqual(Object.keys(strings),['string']);
    assert.deepEqual(Object.keys(plurals),['plural']);
    assert.equal(strings.string.find((r:{name:string})=>r.name==='message_selection_share').value,share);
    assert.deepEqual(plurals.plural.find((r:{name:string})=>r.name==='message_selection_copied').value.map((v:{value:string})=>v.value),formats);
  }
});

test('generating twice checks each file and detects stale split data after an Android key is removed',()=>{
  execFileSync('python3',['-c',`
import importlib.util, json, pathlib, tempfile, sys
sys.path.insert(0,'scripts')
spec=importlib.util.spec_from_file_location('pang','scripts/port-eta-pang.py')
pang=importlib.util.module_from_spec(spec)
spec.loader.exec_module(pang)
with tempfile.TemporaryDirectory() as folder:
    root=pathlib.Path(folder)
    table={'string':[{'name':'a','value':'A'}], 'plural':[{'name':'b','value':[{'quantity':'other','value':'B'}]}]}
    for check in [False,True,False,True]: pang.emit_line_files(root,'chat',table,check)
    assert len(list(root.glob('*.json')))==2
    primary=root/'pang_line_chat.json'
    other=root/'pang_line_chat_plural.json'
    assert json.loads(primary.read_text())=={'string':table['string']}
    assert json.loads(other.read_text())=={'plural':table['plural']}
    only={'string':table['string']}
    try: pang.emit_line_files(root,'chat',only,True)
    except ValueError: pass
    else: raise AssertionError('stale plural file not detected')
    assert other.is_file()
    pang.emit_line_files(root,'chat',only,False)
    assert primary.is_file() and not other.exists()
    pang.emit_line_files(root,'chat',only,True)
    pang.emit_line_files(root,'chat',{'plural':table['plural']},False)
    assert json.loads(primary.read_text())=={'plural':table['plural']} and not other.exists()
`],{cwd:new URL('../../../',import.meta.url)});
});
