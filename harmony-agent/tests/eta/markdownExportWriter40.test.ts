// PANG Harmony 40: deterministic local export, no access to any files.
import test from 'node:test';
import assert from 'node:assert/strict';
import { writeMarkdownBytes, MARKDOWN_EXPORT_CHUNK_BYTES, MARKDOWN_EXPORT_MAX_BYTES, prepareMarkdownExportBytes, selectedMarkdownDocument, writeVerifiedMarkdown } from '../../entry/src/main/ets/core/eta/markdownExportWriter';
import { ConversationMarkdownExporter as E, ExportLabels } from '../../entry/src/main/ets/core/eta/conversationMarkdownExporter';
import { userMessage } from '../../entry/src/main/ets/core/eta/model/conversation';
const labels:ExportLabels={user:'User',assistant:'Assistant',thinking:'Thinking',toolLineFormat:'%s %s',toolsLineFormat:'%s',argumentsFormat:'%s',resultFormat:'%s',imagesFormat:'%d',toolStatusRunning:'Running',toolStatusSuccess:'Success',toolStatusFailed:'Failed',toolStatusUnknown:'Unknown',noticeStopped:'Stopped',noticeEmptyResult:'Empty',noticeModelRetry:'Retry',noticeRuntimeFailed:'Failed',noticeInterrupted:'Interrupted'};
test('large UTF-8 markdown survives partial writes including split multibyte characters',async()=>{
  const text=E.export('Synthetic', [userMessage('u','日本語繁體中文👩🏽‍💻\n'.repeat(10000))],labels);
  const bytes=new TextEncoder().encode(text),output=new Uint8Array(bytes.byteLength);
  let offset=0,calls=0,max=0;
  await writeMarkdownBytes(bytes,async chunk=>{
    calls++;max=Math.max(max,chunk.byteLength);
    // Simulate short writes including a split within a multibyte UTF-8 sequence.
    const written=Math.min(chunk.byteLength,calls===1?15:9001);
    output.set(chunk.subarray(0,written),offset);offset+=written;return written;
  },'local export failed');
  assert.ok(calls>1);assert.ok(max<=MARKDOWN_EXPORT_CHUNK_BYTES);
  assert.equal(offset,bytes.byteLength);assert.deepEqual(output,bytes);
  assert.equal(new TextDecoder('utf-8',{fatal:true}).decode(output),text);
});
test('invalid byte counts fail rather than falsely reporting a full local export',async()=>{
  for(const count of [0,-1,NaN,Infinity,0.5,4]){
    let calls=0;
    await assert.rejects(writeMarkdownBytes(new Uint8Array([1,2,3]),async()=>{calls++;return count;},'local export failed'),/local export failed/);
    assert.equal(calls,1);
  }
});
test('writer errors propagate unchanged and later chunks are not retried',async()=>{
  const error=new Error('test file writer refused write');let attempts=0;
  await assert.rejects(writeMarkdownBytes(new Uint8Array(100),async()=>{attempts++;if(attempts===1)return 3;throw error;},'local export failed'),caught=>caught===error);
  assert.equal(attempts,2);
});
test('empty output causes no writes',async()=>{
  let calls=0;await writeMarkdownBytes(new Uint8Array(),async()=>{calls++;return 0;},'local export failed');assert.equal(calls,0);
});
test('export snapshot preflight rejects empty/oversized before encoding and checks encoded bytes before picker',()=>{
  let calls=0;
  const encode=(text:string)=>{calls++;return new TextEncoder().encode(text);};
  for(const invalid of ['', 'a'.repeat(MARKDOWN_EXPORT_MAX_BYTES+1)])assert.throws(()=>prepareMarkdownExportBytes(invalid,encode,'local export failed'),/local export failed/);
  assert.equal(calls,0);
  const text='日本語繁體中文😀';
  const expected=new TextEncoder().encode(text);
  assert.deepEqual(prepareMarkdownExportBytes(text,encode,'local export failed'),expected);
  assert.equal(calls,1);
  const multibyte='中'.repeat(Math.floor(MARKDOWN_EXPORT_MAX_BYTES/3)+1);
  assert.ok(multibyte.length<MARKDOWN_EXPORT_MAX_BYTES);
  assert.throws(()=>prepareMarkdownExportBytes(multibyte,encode,'local export failed'),/local export failed/);
  assert.equal(calls,2);
  assert.equal(prepareMarkdownExportBytes('a'.repeat(MARKDOWN_EXPORT_MAX_BYTES),encode,'local export failed').byteLength,MARKDOWN_EXPORT_MAX_BYTES);
  for(const broken of [()=>new Uint8Array(),()=>{throw Error('synthetic private detail');}]){
    assert.throws(()=>prepareMarkdownExportBytes('fixture',broken,'local export failed'),error=>error instanceof Error&&error.message==='local export failed');
  }
});
test('all newline variants in the title preserve exactly one heading',()=>{
  const output=E.export('甲\r\n乙\r丙\n丁',[userMessage('u','original\r\nbody')],labels);
  assert.equal(output,'# 甲 乙 丙 丁\n\n## User\n\noriginal\r\nbody\n');
});

test('picker cancellation returns no target; other/multiple or non-Markdown URI refused',()=>{
  assert.equal(selectedMarkdownDocument([]),null);
  const local='file://docs/storage/Users/currentUser/fixture%20export.md';
  assert.equal(selectedMarkdownDocument([local]),local);
  for(const uri of ['https://example.invalid/export.md','file://other/export.md','file:///tmp/fixture.md',
    'file://docs/unknown.txt','file://docs/test.md?extra=1','file://docs/test.md#fragment','file://docs/test\n.md'])
    assert.throws(()=>selectedMarkdownDocument([uri]));
  assert.throws(()=>selectedMarkdownDocument([local,local]));
});
test('same destination stat refuses nonempty/nonregular before first byte; invalid size never opens writer',async()=>{
  const bytes=new Uint8Array([1,2,3]);let writes=0;let flushes=0;
  for(const [size,regular] of [[1,true],[0,false],[-1,true]] as const){
    await assert.rejects(writeVerifiedMarkdown(bytes,{stat:async()=>({size,regular}),
      write:async()=>{writes++;return 1;},flush:async()=>{flushes++;}},'incomplete'));
  }
  assert.equal(writes,0);assert.equal(flushes,0);
  let stats=0;
  for(const length of [0,MARKDOWN_EXPORT_MAX_BYTES+1]){
    await assert.rejects(writeVerifiedMarkdown(new Uint8Array(length),{stat:async()=>{stats++;return {size:0,regular:true};},
      write:async()=>{writes++;return 1;},flush:async()=>{flushes++;}},'incomplete'));
  }
  assert.equal(stats,0);assert.equal(writes,0);
});
test('exact final length and flush required; partial or flush failure cannot report successful export',async()=>{
  const bytes=new TextEncoder().encode('本地 fixture');let position=0;let flushed=false;
  await writeVerifiedMarkdown(bytes,{stat:async()=>({size:position,regular:true}),
    write:async(chunk)=>{const n=Math.min(3,chunk.length);position+=n;return n;},
    flush:async()=>{flushed=true;}},'incomplete');
  assert.equal(position,bytes.length);assert.equal(flushed,true);
  let calls=0;await assert.rejects(writeVerifiedMarkdown(bytes,{stat:async()=>({size:0,regular:true}),
    write:async(chunk)=>{calls++;return chunk.length;},flush:async()=>{}},'incomplete'),/incomplete/);
  assert.equal(calls,1);
  let stats=0;await assert.rejects(writeVerifiedMarkdown(bytes,{stat:async()=>{stats++;return {size:0,regular:true};},
    write:async chunk=>chunk.length,flush:async()=>{throw Error('fixture flush refused');}},'incomplete'));
  assert.equal(stats,1);
});
