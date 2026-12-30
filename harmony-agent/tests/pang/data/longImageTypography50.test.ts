// Based on ConversationLongImage39Test.kt and LongImageText.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { articleLines, canvasArticleFont } from '../../../entry/src/main/ets/core/pang/data/longImageArticle';
import { layoutLongImagePages, nativeLongImageHasInk } from '../../../entry/src/main/ets/core/pang/data/longImageMemoryLayout';

test('Article glyphs stay proportional to the bitmap, independently of the screen density',()=>{
  assert.equal(canvasArticleFont('bold 15.75px sans-serif',2),'bold 31.5px sans-serif');
  assert.equal(canvasArticleFont('13.12px sans-serif',3),'39.36px sans-serif');
  assert.throws(()=>canvasArticleFont('13.12px sans-serif',0));
  assert.throws(()=>canvasArticleFont('13.12px sans-serif',Number.NaN));
  const text='周末去上海怎么走？'.repeat(10);
  for(const density of [1,1.5,2,3]){
    const lines=articleLines({speaker:'user',text},252,(value,style)=>{
      const physical=parseFloat(canvasArticleFont(style,density));
      return physical*value.length/density;
    })!;
    assert.equal(lines[0].text.length,19);
    assert.equal(lines.map(l=>l.text).join(''),text);
  }
});

test('Paragraph gaps do not change source text, replace a list line or clip a page footer',()=>{
  const measure=(s:string)=>s.length*13;
  const input={speaker:'assistant' as const,text:'## 路线对比\n\n推荐高铁\n\n1. 出门\n2. 过安检\n\n> 提早一小时'};
  const pages=layoutLongImagePages([input],measure,2,260,measure)!;
  assert.equal(pages.length,1);
  const rows=pages[0].blocks[0].lines;
  assert.deepEqual(rows.map(line=>line.text),['路线对比','推荐高铁','1. 出门','2. 过安检','提早一小时']);
  assert.equal(rows[0].x,27);
  assert.equal(rows[4].x,43);
  assert.ok(rows[1].y>rows[0].y+rows[0].height);
  assert.equal(rows[3].y,rows[2].y+rows[2].height);
  const parts=layoutLongImagePages([input],measure,2,150,measure)!;
  assert.ok(parts.length>1);
  for(const page of parts){
    assert.ok(page.height<=150);
    for(const block of page.blocks)assert.ok(page.height-block.bottom>=49);
  }
  assert.deepEqual(parts.flatMap(p=>p.blocks.flatMap(b=>b.lines.map(l=>l.text))),rows.map(l=>l.text));
});

test('The image verifier must find ink in the correct color on each row, including quotes',()=>{
  const measure=(s:string)=>s.length*12;
  const quote=layoutLongImagePages([{speaker:'assistant',text:'> 提前出发'}],measure,1,250,measure)![0];
  const pixels=new Uint8ClampedArray(quote.width*quote.height*4);pixels.fill(255);
  const ink={red:0,green:0,blue:0},muted={red:112,green:114,blue:119};
  const valid=()=>nativeLongImageHasInk(quote,pixels,quote.width,quote.height,ink,muted);
  assert.equal(valid(),false);
  const line=quote.blocks[0].lines[0];
  for(let x=0;x<4;x++)pixels.set([0,0,0,255],4*(line.y*quote.width+line.x+x));
  assert.equal(valid(),false);
  for(let x=0;x<4;x++)pixels.set([112,114,119,255],4*(line.y*quote.width+line.x+x));
  assert.equal(valid(),true);
});
