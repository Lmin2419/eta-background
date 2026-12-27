import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { memoryLongImageFixture } from '../../../entry/src/main/ets/pages/PangMemoryLongImageFlowFixture';
import { projectSelectedLongImageText } from '../../../entry/src/main/ets/core/pang/data/selectedLongImageText';
import { wrapLongImageLiteral,layoutLongImageMemory,nativeLongImageHasInk,boundedBitmapDimensions,LONG_IMAGE_WIDTH,LONG_IMAGE_MAX_HEIGHT,LONG_IMAGE_MAX_PIXELS } from '../../../entry/src/main/ets/core/pang/data/longImageMemoryLayout';
// Unit-only deterministic measurement; real UI scene must pass native
// measureText, readback and bitmap transfer, never this measurement substitute.
const width=(s:string)=>Array.from(s).length*9;
test('explicit selected literal page keeps complete measured line text and source block ordering',()=>{
 const source=memoryLongImageFixture(),selection={conversationId:source.id,messageIds:['second-assistant','first-assistant','first-user']};
 const blocks=projectSelectedLongImageText(source,selection)!;
 assert.equal(blocks.length,3);const layout=layoutLongImageMemory(blocks,width)!;
 assert.equal(layout.width,LONG_IMAGE_WIDTH);assert.ok(layout.height<=LONG_IMAGE_MAX_HEIGHT);
 assert.deepEqual(layout.blocks.map(b=>b.speaker),['user','assistant','assistant']);
 for(let i=0;i<layout.blocks.length;i++){
  const lines=layout.blocks[i].lines;
  assert.equal(lines.map(l=>l.text).join(''),blocks[i].text.replace(/\r\n|\r|\n/g,''));
  for(const l of lines){assert.ok(width(l.text)<=l.width);assert.ok(l.y>=layout.blocks[i].top&&l.y+l.height<=layout.blocks[i].bottom);}
 }
 assert.doesNotMatch(JSON.stringify(layout),/DO NOT RENDER|NOT SELECTED MODEL METADATA/);
 assert.equal(projectSelectedLongImageText(source,{conversationId:source.id,messageIds:['first-user','not-existing']}),null);
 assert.equal(projectSelectedLongImageText(source,{conversationId:source.id,messageIds:[]}),null);
});
test('line wrapper keeps spaces/CJK and blank line breaks, rejects unsupported wide complex graphemes instead of cutting them',()=>{
 for(const s of ['alpha beta gamma delta','中文问答以及日本語かなカナ','abc   defghijk  ']){
  const rows=wrapLongImageLiteral(s,45,width)!;
  assert.equal(rows.join(''),s);assert.ok(rows.every(r=>width(r)<=45));
 }
 assert.deepEqual(wrapLongImageLiteral('a\n\nB',45,width),['a','','B']);
 assert.deepEqual(wrapLongImageLiteral('👩🏽‍💻',200,width),['👩🏽‍💻']);
 assert.equal(wrapLongImageLiteral('👩🏽‍💻'.repeat(30),40,width),null);
 assert.equal(wrapLongImageLiteral('a\u0000',45,width),null);
 assert.equal(wrapLongImageLiteral('a\tb',45,width),null);
 assert.equal(wrapLongImageLiteral('nonblank',45,()=>0),null);
 assert.equal(wrapLongImageLiteral('x',2,width),null);
 assert.equal(layoutLongImageMemory([{speaker:'user',text:'X'.repeat(6001)}],width),null);
 assert.equal(layoutLongImageMemory([{speaker:'assistant',text:('nine words\n').repeat(150)}],width),null);
 assert.equal(layoutLongImageMemory([{speaker:'assistant',text:'X'}],()=>NaN),null);
});
test('bounded native readback evidence requires exact byte dimensions and real ink in every nonblank row',()=>{
 const layout=layoutLongImageMemory([{speaker:'user',text:'first\nsecond'}],width)!;
 const w=layout.width,h=layout.height,rgba=new Uint8ClampedArray(w*h*4);rgba.fill(255);
 const ink={red:26,green:26,blue:25};
 assert.equal(nativeLongImageHasInk(layout,rgba,w,h,ink),false);
 const paint=(i:number)=>{
  const line=layout.blocks[0].lines[i];
  for(let x=line.x;x<line.x+3;x++){
   const offset=(line.y*w+x)*4;
   rgba[offset]=ink.red;rgba[offset+1]=ink.green;rgba[offset+2]=ink.blue;rgba[offset+3]=255;
  }
 };
 paint(0);assert.equal(nativeLongImageHasInk(layout,rgba,w,h,ink),false);
 paint(1);assert.equal(nativeLongImageHasInk(layout,rgba,w,h,ink),true);
 assert.equal(nativeLongImageHasInk(layout,new Uint8ClampedArray(4),w,h,ink),false);
 assert.equal(boundedBitmapDimensions(320,1024),true);assert.equal(boundedBitmapDimensions(320,LONG_IMAGE_MAX_PIXELS),false);
 assert.equal(boundedBitmapDimensions(NaN,100),false);
});
test('actual preview uses supported native memory bitmap, owns close and fails closed; synthetic fixture not registered production',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url),src=(name:string)=>readFileSync(new URL(name,root),'utf8');
 const view=src('ets/ui/pang/data/PangLongImageMemoryPreview.ets');
 assert.match(view,/projectSelectedLongImageText\(conversation,selection\)/);
 assert.match(view,/OffscreenCanvasRenderingContext2D\(layout\.width,layout\.height,this\.settings\)/);
 assert.match(view,/canvas\.getImageData\(0,0,layout\.width,layout\.height\)/);
 assert.match(view,/nativeLongImageHasInk\(layout,pixels\.data/);
 assert.match(view,/metrics\.height>line\.height/);
 assert.match(view,/canvas\.transferToImageBitmap\(\)/);
 assert.match(view,/this\.display\.transferFromImageBitmap\(this\.bitmap\)/);
 assert.match(view,/this\.bitmap\?\.close\(\)/);
 assert.doesNotMatch(view,/fileIo|picker\.|new ImageBitmap\(|toDataURL|WebView|fetch\(|loadUrl|clipboard/);
 assert.doesNotMatch(src('ets/platform/FoundationHost.ets'),/PangMemoryLongImageSelectionFixture|PangLongImageMemoryPreview/);
 assert.equal((JSON.parse(src('resources/base/profile/main_pages.json')).src as string[]).includes('pages/PangLocalLibraryPreview'),false);
 for(const locale of ['base','en_US','zh_Hant']){
  const rows=JSON.parse(src('resources/'+locale+'/element/pang_line_data.json')).string;
  for(const key of ['message_selection_user','longimage39_preview','longimage39_limit','longimage39_loading','longimage39_failed','longimage39_selection_changed'])
   assert.ok(rows.some((r:{name:string;value:string})=>r.name===key&&r.value.trim()));
 }
});

test('explicit Previewer palette is identical to committed light native resources; default still uses native theme without fallback',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url),src=(name:string)=>readFileSync(new URL(name,root),'utf8');
 const fixture=src('ets/pages/PangMemoryLongImageSelectionFixture.ets');
 const component=src('ets/ui/pang/data/PangLongImageMemoryPreview.ets');
 const colors=JSON.parse(src('resources/base/element/pang_color.json')).color as {name:string;value:string}[];
 for(const [field,key] of [['paperArgb','pang_canvas'],['inkArgb','pang_text_primary'],['secondaryArgb','pang_text_secondary'],['questionArgb','pang_user_bubble']]){
  const value=colors.find(r=>r.name===key)!.value;
  assert.ok(fixture.includes(field+':0x'+value.slice(1)));
  assert.ok(component.includes(field+":resources.getColorSync($r('app.color."+key+"').id)"));
 }
 const label=(JSON.parse(src('resources/base/element/pang_line_data.json')).string as {name:string;value:string}[]).find(r=>r.name==='message_selection_user')!.value;
 assert.ok(fixture.includes("userLabel:'"+label+"'"));
 assert.match(fixture,/readPreviewFixturePalette:\(\)=>this\.previewPalette\(\)/);
 assert.match(component,/readPreviewFixturePalette:\(\)=>LongImagePaletteInput\|null=\(\)=>null;/);
 assert.match(component,/if\(fixtureInput\)\{input=fixtureInput;\}else\{/);
 assert.match(component,/const user=input\.userLabel;/);
});
