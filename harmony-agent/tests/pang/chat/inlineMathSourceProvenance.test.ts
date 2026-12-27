// Literal source evidence only; the existing display text/spans and renderer are unchanged.
import test from 'node:test';
import assert from 'node:assert/strict';
import { StreamingGfmParserSession } from '../../../entry/src/main/ets/core/eta/markdown/streamingGfmParser';
import { inlineText } from '../../../entry/src/main/ets/core/eta/markdown/markdownInline';
import { renderSpans } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { normalizeTexMath } from '../../../entry/src/main/ets/core/eta/markdown/texMathDelimiters';
import { MarkdownParagraph } from '../../../entry/src/main/ets/core/eta/markdown/markdownModel';

function paragraph(source:string,complete=true):MarkdownParagraph{
  const blocks=new StreamingGfmParserSession().parse(source,complete).document.blocks;
  assert.equal(blocks.length,1);assert.equal(blocks[0].kind,'paragraph');
  return blocks[0] as MarkdownParagraph;
}
test('exact true parenthesized and double dollar source ranges discriminate otherwise identical literal code rendering',()=>{
  const paren='prefix \\(x^2\\) suffix';
  const double='prefix $$x^2$$ suffix';
  const literal='prefix `x^2` suffix';
  const a=paragraph(paren),b=paragraph(double),c=paragraph(literal);
  assert.deepEqual(a.text,b.text);assert.deepEqual(a.text,c.text);
  assert.deepEqual(renderSpans(a.text),renderSpans(b.text));assert.deepEqual(renderSpans(a.text),renderSpans(c.text));
  assert.equal(a.text.text,'prefix \u2009x^2\u2009 suffix');
  const common={sourceStart:7,sourceEnd:14,latex:'x^2',textStart:7,textEnd:12};
  assert.deepEqual(a.inlineMathSources,[{delimiter:'paren',rawSource:'\\(x^2\\)',...common}]);
  assert.deepEqual(b.inlineMathSources,[{delimiter:'doubleDollar',rawSource:'$$x^2$$',...common}]);
  assert.equal(c.inlineMathSources,undefined);
  for(const [source,p] of [[paren,a],[double,b],[literal,c]] as const){
    assert.deepEqual(p.text,inlineText(normalizeTexMath(source),new Map()));
    if(p.inlineMathSources){const r=p.inlineMathSources[0];assert.equal(source.slice(r.sourceStart,r.sourceEnd),r.rawSource);}
  }
});
test('single dollar exact raw text is unchanged and escaped/currency examples are not math evidence',()=>{
  const raw='prefix $x^2$ suffix',escaped='prefix \\$x^2\\$ suffix';
  const a=paragraph(raw),b=paragraph(escaped);
  assert.deepEqual(a.text,b.text);
  assert.deepEqual(a.inlineMathSources,[{delimiter:'dollar',sourceStart:7,sourceEnd:12,rawSource:'$x^2$',latex:'x^2',textStart:7,textEnd:12}]);
  assert.equal(b.inlineMathSources,undefined);
  for(const source of ['price $4 and $20 per million','cost $4-$20 monthly','price $20','value $4$ only',
    'plain `$x^2$` literal','[label $x^2$](https://example.invalid)','ordinary prefix \\$x^2\\$ suffix',
    'prefix $x^2 unclosed','prefix $ x^2$ suffix','prefix $x^2$abc suffix','prefix abc$x^2$ suffix']){
    const p=paragraph(source);assert.equal(p.inlineMathSources,undefined,source);
    assert.deepEqual(p.text,inlineText(normalizeTexMath(source),new Map()),source);
  }
});
test('Android immediate closer rejects earlier currency and admits actual following bounded raw formula at exact UTF-16 positions',()=>{
  const prefix='😀 first\r\n\r\n';
  const line='单价 $4，当 $n \\ge 10$ 时打折';
  const source=prefix+line;
  const blocks=new StreamingGfmParserSession().parse(source,true).document.blocks;
  assert.equal(blocks.length,2);const p=blocks[1] as MarkdownParagraph;
  assert.equal(p.kind,'paragraph');assert.equal(p.offset,prefix.length);
  const raw='$n \\ge 10$',local=line.indexOf(raw),start=source.indexOf(raw);
  assert.deepEqual(p.inlineMathSources,[{delimiter:'dollar',sourceStart:start,sourceEnd:start+raw.length,rawSource:raw,
    latex:'n \\ge 10',textStart:local,textEnd:local+raw.length}]);
  assert.equal(source.slice(start,start+raw.length),raw);
  assert.equal(p.text.text.slice(local,local+raw.length),raw);
  assert.deepEqual(p.text,inlineText(line,new Map()));
});
test('source evidence only follows actual top-level lexical traversal and exact literal output; unsupported, nested and synthetic cases never change rendered text',()=>{
  const code='prefix `\\(x^2\\)` suffix',link='prefix [\\(x^2\\)](https://example.invalid) suffix';
  const emph='prefix **\\(x^2\\)** suffix',unclosed='prefix \\(x^2 suffix',rawSpaces='prefix $a  +  b$ suffix';
  for(const source of [code,link,emph,unclosed,rawSpaces]){
    const p=paragraph(source);assert.equal(p.inlineMathSources,undefined,source);
    assert.deepEqual(p.text,inlineText(normalizeTexMath(source),new Map()),source);
  }
  const unsupported='prefix \\(\\sqrt{z}\\) suffix';
  const p=paragraph(unsupported);
  assert.deepEqual(p.text,inlineText(normalizeTexMath(unsupported),new Map()));
  assert.ok(p.text.spans.some(s=>s.kind==='code'));
  assert.equal(p.inlineMathSources?.[0].rawSource,'\\(\\sqrt{z}\\)'); // literal source evidence, not support
  const nested=new StreamingGfmParserSession().parse('> prefix \\(x^2\\) suffix',true).document.blocks[0];
  assert.equal(nested.kind,'quote');
  if(nested.kind==='quote'){const n=nested.blocks[0] as MarkdownParagraph;assert.equal(n.inlineMathSources,undefined);}
  const multiline=paragraph('prefix \\(x^2\\) suffix\nnext line');
  assert.equal(multiline.inlineMathSources,undefined);
  const open=paragraph('prefix \\(x^2',false);assert.equal(open.inlineMathSources,undefined);
  const syntheticClosure=paragraph('prefix **\\(x^2\\)',false);assert.equal(syntheticClosure.inlineMathSources,undefined);
});
test('streaming cache distinguishes normalized inline source variants while preserving retained block identity',()=>{
  const session=new StreamingGfmParserSession();
  const a=session.parse('prefix \\(x^2\\) suffix',false).document.blocks[0] as MarkdownParagraph;
  const b=session.parse('prefix $$x^2$$ suffix',false).document.blocks[0] as MarkdownParagraph;
  assert.notEqual(a,b);assert.deepEqual(a.text,b.text);
  assert.equal(a.inlineMathSources?.[0].delimiter,'paren');assert.equal(b.inlineMathSources?.[0].delimiter,'doubleDollar');
  const same=session.parse('prefix $$x^2$$ suffix\n\nnext',false).document.blocks[0];
  assert.equal(same,b);
  const back=session.parse('prefix \\(x^2\\) suffix\n\nnext',false).document.blocks[0] as MarkdownParagraph;
  assert.notEqual(back,b);assert.equal(back.inlineMathSources?.[0].rawSource,'\\(x^2\\)');
  const literal=session.parse('prefix `x^2` suffix\n\nnext',false).document.blocks[0] as MarkdownParagraph;
  assert.equal(literal.inlineMathSources,undefined);assert.deepEqual(literal.text,back.text);
  const edge=paragraph('prefix \\(x^2\\)');
  assert.equal(edge.inlineMathSources?.[0].textEnd,edge.text.text.length);
  assert.equal(edge.text.text.slice(edge.inlineMathSources?.[0].textStart),'\u2009x^2');
});

test('source evidence is bounded without truncating existing literal text or spans',()=>{
  const many=Array.from({length:140},()=>'$x^2$').join(' ');
  const p=paragraph(many);
  assert.equal(p.inlineMathSources?.length,128);
  assert.deepEqual(p.text,inlineText(many,new Map()));
  for(const s of p.inlineMathSources||[])assert.equal(many.slice(s.sourceStart,s.sourceEnd),s.rawSource);
  const long='prefix $'+'x'.repeat(257)+'$ suffix';
  const oversize=paragraph(long);
  assert.equal(oversize.inlineMathSources,undefined);
  assert.deepEqual(oversize.text,inlineText(long,new Map()));
  // Existing standalone parenthesis behavior deliberately stays as it was;
  // this provenance-only change does not reclassify whole math blocks.
  const standalone=new StreamingGfmParserSession().parse('\\(x^2\\)',true).document.blocks[0];
  assert.equal(standalone.kind,'code');
  if(standalone.kind==='code')assert.equal(standalone.text.text,'x^2');
});
