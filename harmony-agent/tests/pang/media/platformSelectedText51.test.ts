import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import * as reader from '../../../entry/src/main/ets/core/pang/media/selectedTextPicker';

const source=readFileSync('entry/src/main/ets/platform/pang/media/SelectedTextDocumentPicker.ets','utf8');
const code=transpileModule(source,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
function setup(){
  const uri='file://docs/Notes/note.md',calls:string[]=[];
  const state={active:true,deny:false,selection:[uri],text:'# notes',failClose:false,failRead:false,failOpen:false};
  const fileIo={
    OpenMode:{READ_ONLY:1,NOFOLLOW:2,NONBLOCK:4},
    async open(path:string,flags:number){
      calls.push('open');assert.equal(path,uri);assert.equal(flags,7);
      if(state.failOpen)throw Error('unavailable');
      return {fd:11};
    },
    async stat(){return {isFile:()=>true,ino:18,size:Buffer.byteLength(state.text),mtime:4,ctime:1};},
    async read(_fd:number,buf:ArrayBuffer,{offset}:{offset:number}){
      calls.push('read');if(state.failRead)throw Error('busy');
      const src=Buffer.from(state.text).subarray(offset,offset+buf.byteLength);
      new Uint8Array(buf).set(src);return src.length;
    },
    async close(){calls.push('close');if(state.failClose)throw Error('close');}
  };
  const fileUri={FileUri:class{readonly name='note.md';}};
  const picker={DocumentSelectOptions:class{},DocumentViewPicker:class{
    async select(opts:{maxSelectNumber:number,fileSuffixFilters:string[]}){
      calls.push('select');assert.equal(opts.maxSelectNumber,1);
      assert.deepEqual([...opts.fileSuffixFilters],['.txt','.md']);
      if(state.deny)throw Error('denied');
      return state.selection;
    }
  }};
  const output={} as {SelectedTextDocumentPicker:new(context:object)=>reader.SelectedTextPickerPort};
  runInNewContext(code,{exports:output,require:(id:string)=>{
    if(id==='@kit.CoreFileKit')return {picker,fileIo,fileUri};
    if(id==='../../../core/pang/media/selectedTextPicker')return reader;
    throw Error(id);
  }});
  return {state,calls,pick:()=>reader.chooseSelectedText(new output.SelectedTextDocumentPicker({}),()=>state.active)};
}

test('First open and explicit cancellation do not read a file. A blank result cannot be opened',async()=>{
  const f=setup();assert.deepEqual([...f.calls],[]);
  f.state.selection=[];assert.equal((await f.pick()).status,'cancelled');
  for(const invalid of ['file://','file://   ','file://docs/notes/file.md?other','https://example.invalid/a.md']){
    f.state.selection=[invalid];assert.equal((await f.pick()).status,'invalid');
  }
  assert.ok(!f.calls.includes('open'));
});

test('Denied access, empty documents and read errors never show stale text or block a later selection',async()=>{
  const f=setup();f.state.deny=true;assert.equal((await f.pick()).status,'invalid');
  f.state.deny=false;f.state.failOpen=true;assert.equal((await f.pick()).status,'invalid');
  f.state.failOpen=false;f.state.text='';assert.equal((await f.pick()).status,'invalid');
  assert.equal(f.calls.at(-1),'close');assert.ok(!f.calls.includes('read'));
  f.state.text='再试一次';f.state.failRead=true;assert.equal((await f.pick()).status,'invalid');
  assert.equal(f.calls.at(-1),'close');
  f.state.failRead=false;const ok=await f.pick();assert.equal(ok.status,'opened');
  assert.match(ok.pages[0].slice.text,/再试一次/);
});

test('A failed close discards all pages. A new user gesture can select a fresh document',async()=>{
  const f=setup();f.state.failClose=true;
  const failed=await f.pick();assert.equal(failed.status,'close-failed');assert.deepEqual(failed.pages,[]);
  f.state.failClose=false;f.state.text='新文档';
  const retry=await f.pick();assert.equal(retry.status,'opened');
  assert.equal(f.calls.filter(c=>c==='close').length,2);
  assert.match(retry.pages[0].slice.text,/新文档/);
});
