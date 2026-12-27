import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseStaticGraphic,staticGraphicView,StaticGraphic } from '../../../entry/src/main/ets/core/pang/data/staticGraphic';
import { localArtifactCatalog,previewLocalArtifact } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { currentGallerySample,gallerySampleMatches } from '../../../entry/src/main/ets/core/pang/data/gallerySamplePreview';
import { galleryConversationDates,galleryDisplayLayout } from '../../../entry/src/main/ets/core/pang/data/galleryDisplayLayout';
import { localGallerySourceId } from '../../../entry/src/main/ets/core/eta/presentation/localGalleryView';
import { createStaticGraphicFlowFixture,SAFE_GRAPHIC } from '../../../entry/src/main/ets/pages/PangStaticGraphicFlowFixture';

const wrap=(body:string)=>'<svg viewBox="0 0 200 100">'+body+'</svg>';
const rect='<rect x="20" y="10" width="60" height="32" fill="#C62828"/>';
const circle='<circle cx="140" cy="60" r="20" fill="#1565C0"/>';
test('allowlisted rectangle/circle preserve exact geometry, order, RGB and aspect ratio',()=>{
 const graphic=parseStaticGraphic(SAFE_GRAPHIC)!;
 assert.deepEqual(graphic,{width:200,height:100,shapes:[
  {kind:'rect',x:20,y:10,width:60,height:32,fill:'#C62828'},
  {kind:'circle',x:120,y:40,width:40,height:40,fill:'#1565C0'}
 ]});
 assert.deepEqual(staticGraphicView(graphic),{ratio:2,shapes:[
  {kind:'rect',x:'10%',y:'10%',width:'30%',height:'32%',fill:'#C62828'},
  {kind:'circle',x:'60%',y:'40%',width:'20%',height:'40%',fill:'#1565C0'}
 ]});
 assert.deepEqual(parseStaticGraphic(wrap('<rect fill="#c62828" width="60" x="20" height="32" y="10" />\n'+circle)),graphic);
 assert.ok(!JSON.stringify(graphic).includes('<svg'));
});
test('fail closed on any XML syntax, unsupported content, URI, style or event attribute',()=>{
 const bad=[
  '<!DOCTYPE svg>'+SAFE_GRAPHIC,
  '<?xml version="1.0"?>'+SAFE_GRAPHIC,
  SAFE_GRAPHIC.replace('<svg ','<svg xmlns="http://www.w3.org/2000/svg" '),
  wrap(rect+'<script/>'),wrap(rect+'<a/>'),wrap(rect+'<image/>'),wrap(rect+'<!--comment-->'),
  wrap(rect+'<path/>'),wrap('<g>'+rect+'</g>'),wrap(rect+'<text>caption</text>'),
  wrap(rect+'<style/>'),wrap(rect+'<![CDATA[geometry]]>'),wrap(rect+'&amp;'),
  wrap(rect.replace('fill="#C62828"','fill="url(#paint)"')),
  wrap(rect.replace('fill="#C62828"','style="fill:red"')),
  wrap(rect.replace('/>',' onclick="x"/>')),wrap(rect.replace('/>',' href="https://example.invalid/"/>')),
  wrap(rect.replace('/>',' href="data:image/svg+xml;base64,AA"/>')),
  wrap(rect.replace('/>',' href="file:///local"/>')),
  wrap(rect.replace('/>',' transform="translate(1)"/>')),
  wrap(rect.replace('/>',' id="r"/>')),
  wrap(rect.replace('/>',' x="20"/>')),
  wrap(rect.replace(' x="20"','')),wrap(rect.replace('width="60"',"width='60'")),
  SAFE_GRAPHIC+' ',SAFE_GRAPHIC+'<svg/>',wrap(rect+'</rect>'),wrap(''),
  wrap(rect+'\u0000'),wrap(rect+'\u00a0')
 ];
 for(const sample of bad)assert.equal(parseStaticGraphic(sample),null,sample);
});
test('strict bounded integer geometry, aspect ratio, opaque RGB, shape count and source size',()=>{
 const bad=[
  wrap(rect.replace('x="20"','x="-1"')),wrap(rect.replace('x="20"','x="1.5"')),
  wrap(rect.replace('width="60"','width="0"')),wrap(rect.replace('width="60"','width="201"')),
  wrap(circle.replace('r="20"','r="71"')),wrap(circle.replace('cx="140"','cx="199"')),
  wrap(rect.replace('#C62828','#C62')),wrap(rect.replace('#C62828','#C62828FF')),
  wrap(rect.replace('#C62828','red')),wrap(rect.replace('x="20"','x="020"')),
  SAFE_GRAPHIC.replace('0 0 200 100','1 0 200 100'),SAFE_GRAPHIC.replace('0 0 200 100','0 0 200 0'),
  SAFE_GRAPHIC.replace('0 0 200 100','0 0 200 10'),SAFE_GRAPHIC.replace('0 0 200 100','0 0 2049 1000'),
  wrap(rect.repeat(33)),wrap(' '.repeat(4097)+rect)
 ];
 for(const sample of bad)assert.equal(parseStaticGraphic(sample),null,sample);
 assert.equal(parseStaticGraphic(wrap(rect.repeat(32)))?.shapes.length,32);
 const validated=parseStaticGraphic(SAFE_GRAPHIC)!;
 for(const change of [{fill:'url(x)'},{x:NaN},{width:0},{kind:'path'},{x:190}]){
  const forged={...validated,shapes:[{...validated.shapes[0],...change}]} as StaticGraphic;
  assert.equal(staticGraphicView(forged),null);
 }
 assert.equal(staticGraphicView({...validated,shapes:[{...validated.shapes[1],width:39}]}),null);
});
test('real committed app-shell gallery only exposes supported geometry, revalidates source and retains unsupported original route',async()=>{
 const f=await createStaticGraphicFlowFixture(),c=f.controller;await c.initialize();
 c.navigateHub('gallery');assert.equal(c.snapshot().screen,'gallery');
 const doc=c.ports.chats.snapshot(),catalog=localArtifactCatalog(doc);
 assert.equal(catalog.entries.length,2);
 const good=catalog.entries.find(x=>x.graphicPreview===true)!,inert=catalog.entries.find(x=>x.graphicPreview!==true)!;
 assert.equal(good.id,'["graphic-own-2","static-safe-run",0,"graphic"]');
 assert.equal(inert.id,'["graphic-own-1","static-inert-run",0,"graphic"]');
 assert.equal(JSON.stringify(catalog).includes('C62828'),false);
 const sample=currentGallerySample(doc,good)!;
 assert.deepEqual(sample,{kind:'graphic',graphic:parseStaticGraphic(SAFE_GRAPHIC)});
 assert.equal(currentGallerySample(doc,inert),null);
 assert.deepEqual(previewLocalArtifact(doc,inert.reference),{kind:'openOriginal'});
 assert.equal(localGallerySourceId(doc,inert),f.webId);
 const expanded=galleryDisplayLayout(catalog,galleryConversationDates(doc),'','web',1,632,good.id);
 assert.ok(expanded.days.some(day=>day.rows.some(row=>row.selected&&row.entries.length===1&&row.entries[0].id===good.id)));
 const changed=structuredClone(doc);
 changed.conversations.find(x=>x.id===good.reference.conversationId)!.turns[0].reply=changed.conversations.find(x=>x.id===good.reference.conversationId)!.turns[0].reply.replace('#C62828','#C62829');
 assert.equal(gallerySampleMatches(changed,good,sample),false);
 const unsupported=structuredClone(doc);unsupported.conversations.find(x=>x.id===good.reference.conversationId)!.turns[0].reply='\x60\x60\x60svg\n<svg><text>literal</text></svg>\n\x60\x60\x60';
 assert.equal(currentGallerySample(unsupported,good),null);
 assert.equal(gallerySampleMatches(unsupported,good,sample),false);
 const deleted={...doc,conversations:doc.conversations.filter(x=>x.id!==good.reference.conversationId)};
 assert.equal(currentGallerySample(deleted,good),null);
 assert.equal(currentGallerySample(doc,{...good,id:'forged'}),null);
 assert.equal(f.rejectedRequests(),0);assert.deepEqual(c.ports.chats.snapshot(),doc);
});
test('renderer draws only projected native geometry through existing explicit gallery selection',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url);
 const renderer=readFileSync(new URL('ets/ui/pang/data/PangStaticGraphicPreview.ets',root),'utf8');
 assert.match(renderer,/Rect\(\).*\.fill\(shape.fill\)/);assert.match(renderer,/Circle\(\).*\.fill\(shape.fill\)/);
 assert.doesNotMatch(renderer,/WebView|Web\(|loadUrl|loadData|fetch\(|fileIo|Image\(|Canvas\(|\.onClick\(/);
 const product=readFileSync(new URL('ets/ui/pang/data/ArtifactLibraryScreen.ets',root),'utf8');
 assert.match(product,/currentGallerySample\(this.readSnapshot\(\),entry\)/);
 assert.match(product,/entry.graphicPreview===true/);assert.match(product,/PangStaticGraphicPreview\(\{view:this.previewGraphic\}\)/);
 const scene=JSON.parse(readFileSync(new URL('local-number-artifact-preview.json',import.meta.url),'utf8'));
 assert.ok(scene.steps.slice(19).some((step:{expect?:{id?:string}})=>step.expect?.id==='pang-static-graphic-circle-1'));
 assert.ok(scene.steps.slice(19).some((step:{waitFor?:{text?:string}})=>step.waitFor?.text==='Synthetic unsupported vector source'));
});
