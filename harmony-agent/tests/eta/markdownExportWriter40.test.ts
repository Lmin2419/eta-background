// PANG Harmony 40: deterministic local export, no access to any files.
import test from 'node:test';
import assert from 'node:assert/strict';
import { writeMarkdownBytes, MARKDOWN_EXPORT_CHUNK_BYTES } from '../../entry/src/main/ets/core/eta/markdownExportWriter';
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
test('all newline variants in the title preserve exactly one heading',()=>{
  const output=E.export('甲\r\n乙\r丙\n丁',[userMessage('u','original\r\nbody')],labels);
  assert.equal(output,'# 甲 乙 丙 丁\n\n## User\n\noriginal\r\nbody\n');
});
