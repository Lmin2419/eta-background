import test from 'node:test';
import assert from 'node:assert/strict';
import { StreamingGfmParserSession } from '../../../entry/src/main/ets/core/eta/markdown/streamingGfmParser';
import { explicitMathRanges } from '../../../entry/src/main/ets/core/eta/markdown/explicitMathFallback';
import { MarkdownCode } from '../../../entry/src/main/ets/core/eta/markdown/markdownModel';
const parse=(source:string,complete=true)=>new StreamingGfmParserSession().parse(source,complete).document.blocks;
const explicit=(source:string,complete=true)=>parse(source,complete).filter((b):b is MarkdownCode=>b.kind==='code'&&b.rawSource!==undefined);

test('a truly closed explicit display block interrupts adjacent paragraphs at exact raw offsets',()=>{
  const source='Before\n$$x^2$$\nAfter';
  const blocks=parse(source);
  assert.deepEqual(blocks.map(b=>[b.kind,b.offset]),[['paragraph',0],['code',7],['paragraph',15]]);
  const math=explicit(source)[0];
  assert.equal(math.language,'LaTeX');assert.equal(math.isMath,true);
  assert.equal(math.text.text,'x^2');assert.equal(math.rawSource,'$$x^2$$');
});

test('closed raw math protects blank and list-like lines and retains original delimiter-inclusive CRLF source',()=>{
  const raw='$$\r\na+b\r\n\r\n- x\r\n+ y\r\n$$';
  const source='before\r\n'+raw+'\r\nafter';
  const blocks=parse(source);
  assert.deepEqual(blocks.map(b=>b.kind),['paragraph','code','paragraph']);
  const math=explicit(source)[0];
  assert.equal(math.offset,source.indexOf('$$'));assert.equal(math.rawSource,raw);
  assert.equal(math.text.text,'a+b\n\n- x\n+ y');
  assert.equal(blocks[2].offset,source.indexOf('after'));
});

test('only actual closed ranges prevent formula-internal reference definitions from affecting outside text',()=>{
  const source='[label][ref]\n$$\n[ref]: #inside\n$$\n[label][ref]';
  const blocks=parse(source);
  assert.deepEqual(blocks.map(b=>b.kind),['paragraph','code','paragraph']);
  assert.equal(explicit(source)[0].text.text,'[ref]: #inside');
  for(const b of blocks){if(b.kind==='paragraph'){assert.equal(b.text.text,'[label][ref]');assert.equal(b.text.spans.some(span=>span.url),false);}}
});

test('top-level explicit admission excludes fences, nested/indented, escaped, triple, currency, malformed and unclosed forms',()=>{
  const excluded=['```text\n$$x$$\n```','    $$x$$','> $$x$$','- $$x$$','\\$$x$$','$$$x$$$','price $2 to $3','$$x\\$$','$$x\\$$$','$$x$$ trailing','$$x\n$$$','$$\n \n$$','$$x\n```text\nx\n```\n$$','$$unclosed','$$\n- x\n+ y'];
  for(const source of excluded){
    assert.equal(explicitMathRanges(source,source).size,0,source);
    assert.equal(explicit(source).length,0,source);
  }
  assert.equal(parse('$$\n- x\n+ y').some(b=>b.kind==='list'),true);
  const old=parse('\\[x^2\\]')[0];assert.equal(old.kind,'code');
  if(old.kind==='code'){assert.equal(old.isMath,true);assert.equal(old.text.text,'x^2');assert.equal(old.rawSource,undefined);}
});

test('streaming only admits real closing delimiters, never unclosed or projected-away content, and raw cache identities update',()=>{
  const parser=new StreamingGfmParserSession();
  const raw='$$a+b$$';
  assert.equal(explicitMathRanges(raw,raw.slice(0,-1)).size,0);
  const unclosed=parser.parse('Before\n$$a+b$',false).document.blocks;
  assert.ok(!unclosed.some(b=>b.kind==='code'&&b.rawSource!==undefined));
  const first=parser.parse('Before\n'+raw,false).document.blocks;
  const math=first[1];assert.equal(math.kind,'code');
  if(math.kind==='code'){assert.equal(math.rawSource,raw);}
  const next=parser.parse('Before\n'+raw+'\nAfter',false).document.blocks;
  assert.equal(next[1],math);
  const changed=parser.parse('Before\n$$a-b$$\nAfter',false).document.blocks;
  assert.notEqual(changed[1],math);
  if(changed[1].kind==='code')assert.equal(changed[1].rawSource,'$$a-b$$');
  const complete=parser.parse('Before\n$$a-b$$\nAfter',true);
  assert.equal(complete.document.blocks[1].kind,'code');
});

// A normalized bracket form and literal $$ may project to identical text;
// a reused streaming block must preserve the correct raw-source identity.
test('cache does not alias raw dollars and normalized bracket delimiters',()=>{
  const parser=new StreamingGfmParserSession();
  const original=parser.parse('\\[x\\]',false);
  const literal=parser.parse('$$x$$',false);
  assert.equal(original.renderedSource,literal.renderedSource);
  assert.notEqual(original.document.blocks[0],literal.document.blocks[0]);
  const a=original.document.blocks[0],b=literal.document.blocks[0];
  assert.equal(a.kind,'code');assert.equal(b.kind,'code');
  if(a.kind==='code'&&b.kind==='code'){assert.equal(a.rawSource,undefined);assert.equal(b.rawSource,'$$x$$');}
  const reversed=parser.parse('\\[x\\]',false).document.blocks[0];
  if(reversed.kind==='code')assert.equal(reversed.rawSource,undefined);else assert.fail('normalized math lost');
});

// A real original multiline code span must outrank the new explicit fallback.
test('single and double backtick multiline literal code retain the old paragraph and code span',()=>{
  for(const ticks of ['`','``']){
    const source=ticks+'alpha\n$$x$$\nomega'+ticks;
    for(const complete of [true,false]){
      const blocks=parse(source,complete);
      assert.equal(explicit(source,complete).length,0);
      assert.equal(blocks.length,1);assert.equal(blocks[0].kind,'paragraph');
      if(blocks[0].kind==='paragraph'){assert.equal(blocks[0].text.text,'\u2009alpha $$x$$ omega');assert.deepEqual(blocks[0].text.spans,[{kind:'code',start:0,end:18}]);}
    }
  }
});

test('unclosed or differently sized backticks do not invent an original closed code span',()=>{
  for(const source of ['`alpha\n$$x$$\nomega','``alpha\n$$x$$\nomega`','`literal`\n$$x$$','``literal` inner``\n$$x$$']){
    assert.equal(explicitMathRanges(source,source).size,1,source);
  }
});

test('escaped first backtick leaves the remaining real opener, and an escaped-looking closer inside literal code still closes',()=>{
  for(const ticks of ['``','```']){
    const source='\\'+ticks+'alpha\n$$x$$\nomega'+ticks.slice(1);
    assert.equal(explicit(source).length,0);
    const blocks=parse(source);assert.equal(blocks.length,1);assert.equal(blocks[0].kind,'paragraph');
    if(blocks[0].kind==='paragraph'){assert.equal(blocks[0].text.text,'`\u2009alpha $$x$$ omega');assert.deepEqual(blocks[0].text.spans,[{kind:'code',start:1,end:19}]);}
  }
  const source='`alpha\n$$x$$\nomega\\`';
  assert.equal(explicit(source).length,0);
  const blocks=parse(source);assert.equal(blocks.length,1);assert.equal(blocks[0].kind,'paragraph');
  if(blocks[0].kind==='paragraph'){assert.equal(blocks[0].text.text,'\u2009alpha $$x$$ omega\\');assert.deepEqual(blocks[0].text.spans,[{kind:'code',start:0,end:19}]);}
});
