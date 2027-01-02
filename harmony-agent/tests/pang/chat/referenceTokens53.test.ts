// Ported from ui/app/composer/{ReferenceTokensTest,ComposerTriggerDetectorTest,ComposerInlineTokenTrackerTest}.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { alignedReferences, decodeReferences, editReferences, encodeReferences, insertReference, referenceCaret,
  referenceLabel, referenceTrigger, typedReferences, withinReferenceLimit } from '../../../entry/src/main/ets/core/pang/chat/referenceTokens53';

test('only trigger @ at a word boundary outside committed labels, code, links, email and selection',()=>{
  for(const text of ['@','＠','（@a','先@工','hi！＠MCP:books','啊 @"my file 01.txt']){
    assert.ok(referenceTrigger(text,text.length,text.length,[]),text);
  }
  for(const text of ['a@b.com','escaped\\@a','https://x:＠abc','[x](@a','@"file name"','~~~\n@a','`@a','/','＠a，b']){
    assert.equal(referenceTrigger(text,text.length,text.length,[]),null,text);
  }
  assert.deepEqual(referenceTrigger(' @"my file!',10,10,[]),{start:1,end:10,quoted:true,query:'my file'});
  assert.equal(referenceTrigger('@abc',2,4,[]),null);
  assert.equal(referenceTrigger('@abc',4,4,[{start:0,name:'abc',chat:'x',text:'@abc'}]),null);
});
test('wire format is independent of the visible title and rejects malformed, drifting or overlapping spans',()=>{
  const raw='[{"start":0,"text":"@A","chat":"1","name":"A"},{"start":3,"text":"@A","chat":"2","name":"A"}]';
  const text='@A @A',tokens=decodeReferences(raw,text);
  assert.deepEqual(tokens.map(t=>t.chat),['1','2']);
  assert.deepEqual(JSON.parse(encodeReferences(tokens)!),JSON.parse(raw));
  assert.equal(decodeReferences(raw,'@X @A').length,1);
  assert.deepEqual(decodeReferences(raw.replace('"start":3','"start":1')),[]);
  assert.deepEqual(decodeReferences('[]','[{"chat":"1"}]'),[]);
  assert.deepEqual(decodeReferences('{}'),[]);
  assert.deepEqual(decodeReferences('bad'),[]);
  assert.equal(referenceCaret(tokens,1),2);
  assert.equal(referenceCaret(tokens,2),2);
  assert.equal(referenceLabel({mcp:'s',name:'My tools',tool:'Read docs'},''),'@MCP:My-tools/Read-docs');
  assert.equal(referenceLabel({memory:'uuid',name:'x'},'x'.repeat(47)+'🙂'),'@'+'x'.repeat(47));
});
test('insertion, trimming, atomic deletion and IME edits preserve only intact tokens',()=>{
  const before='  参考 @A  ';
  const item=insertReference(before,{start:5,end:7,query:'A',quoted:false},[],{name:'Alice',chat:'1'},'@Alice');
  assert.equal(item.text,'  参考 @Alice  ');
  assert.equal(item.cursor,11);
  assert.equal(referenceCaret(item.tokens,6),5);
  const raw=alignedReferences(encodeReferences(item.tokens),item.text,item.text.trim());
  assert.equal(decodeReferences(raw)[0].start,3);
  const edit=editReferences(item.text,'  参考 @Alic  ',item.tokens);
  assert.deepEqual(edit,{text:'  参考   ',tokens:[],cursor:5});
  const ime=editReferences(item.text,'  参考 @Alic  ',item.tokens,true);
  assert.equal(ime.text,'  参考 @Alic  ');
  assert.deepEqual(ime.tokens,[]);
  const duplicate=editReferences(item.text,'  参考 @Alice@Alice  ',item.tokens,false,5);
  assert.equal(duplicate.tokens[0].start,11);
});
test('typed Android conversation IDs preserve imported IDs, boundaries, exclusions and reference limits',()=>{
  const id='import-cda39179-c795-4783-ab2e-6a78588ffe15';
  const text='请读＠'+id+'。 @session:old-12: @conv-abcd @assistant-self `@archive-code` a@conv-xxxx www.x:@conv-xxxx @conv-file/tool';
  const refs=typedReferences(text,[],'assistant-self',id=>id==='old-12'?'旧记录':undefined);
  assert.deepEqual(refs.map(t=>t.chat),[id,'old-12','conv-abcd']);
  assert.equal(refs[1].name,'旧记录');
  for(const ref of refs)assert.equal(text.slice(ref.start,ref.start+ref.text.length),ref.text);
  assert.ok(withinReferenceLimit(refs));
  assert.ok(!withinReferenceLimit([...refs,refs[0]]));
  const memories=Array.from({length:16},(_,i)=>({memory:'m'+i,text:'@m',name:'m',start:i*2}));
  assert.ok(withinReferenceLimit(memories));
  assert.ok(!withinReferenceLimit([...memories,refs[0]]));
});
