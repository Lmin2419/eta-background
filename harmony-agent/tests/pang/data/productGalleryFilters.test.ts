import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createProductGalleryFlowFixture } from '../../../entry/src/main/ets/pages/PangProductGalleryFlowFixture';
import { localArtifactCatalog, previewLocalArtifact } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { localGallerySourceId } from '../../../entry/src/main/ets/core/eta/presentation/localGalleryView';
import { GalleryDisplayFilter, galleryConversationDates, galleryDisplayLayout } from '../../../entry/src/main/ets/core/pang/data/galleryDisplayLayout';

test('actual app gallery layout uses the six Android categories and title-only search on loaded own text artifacts',async()=>{
 const f=await createProductGalleryFlowFixture(),c=f.controller;await c.initialize();
 assert.equal(c.snapshot().chat.title,'Synthetic gallery route');
 assert.equal(c.navigateHub('gallery'),undefined);
 assert.equal(c.snapshot().screen,'gallery');
 const doc=c.ports.chats.snapshot(),cat=localArtifactCatalog(doc),dates=galleryConversationDates(doc);
 const view=(kind:GalleryDisplayFilter,query='')=>galleryDisplayLayout(cat,dates,query,kind,1,632,'');
 const entries=(kind:GalleryDisplayFilter,query='')=>view(kind,query).days.flatMap(g=>g.rows.flatMap(r=>r.entries));
 assert.equal(cat.complete,true);assert.equal(entries(null).length,5);
 assert.deepEqual(new Set(entries('web').map(e=>e.reference.kind)),new Set(['page','graphic']));
 assert.equal(entries('web','LOCAL WEB').length,1);assert.equal(entries('web','Only inert source').length,0);
 assert.equal(entries('chart').length,1);assert.equal(entries('table').length,2);
 assert.equal(entries('image').length,0);assert.equal(entries('file').length,0);
 for(const entry of entries('web'))assert.deepEqual(previewLocalArtifact(doc,entry.reference),{kind:'openOriginal'});
 assert.equal(entries('page').length,1);assert.equal(entries('graphic').length,1); // unchanged legacy typed callers
 assert.equal(galleryDisplayLayout({...cat,complete:false},dates,'','image',1,632,'').complete,false);
 assert.deepEqual(c.ports.chats.snapshot(),doc);assert.equal(f.rejectedRequests(),0);
});
test('actual source-open helper rejects stale, forged, duplicate and missing identity instead of navigating to an unrelated current conversation',async()=>{
 const f=await createProductGalleryFlowFixture(),c=f.controller;await c.initialize();
 const doc=c.ports.chats.snapshot(),cat=localArtifactCatalog(doc);
 const row=cat.entries.find(e=>e.reference.kind==='page')!;
 assert.equal(localGallerySourceId(doc,row),f.webId);
 assert.equal(localGallerySourceId(doc,{...row,id:'wrong'}),null);
 assert.equal(localGallerySourceId(doc,{...row,title:'stale title'}),null);
 assert.equal(localGallerySourceId(doc,{...row,time:row.time+1}),null);
 assert.equal(localGallerySourceId(doc,{...row,reference:{...row.reference,offset:1}}),null);
 assert.equal(localGallerySourceId({...doc,conversations:doc.conversations.filter(v=>v.id!==f.webId)},row),null);
 const duplicated=structuredClone(doc);duplicated.conversations.push(duplicated.conversations.find(v=>v.id===f.webId)!);
 assert.equal(localGallerySourceId(duplicated,row),null);
 const duplicateTurn=structuredClone(doc),source=duplicateTurn.conversations.find(v=>v.id===f.webId)!;
 source.turns.push(source.turns[0]);assert.equal(localGallerySourceId(duplicateTurn,row),null);
 const changed=structuredClone(doc);
 changed.conversations.find(v=>v.id===f.webId)!.turns[0].reply=changed.conversations.find(v=>v.id===f.webId)!.turns[0].reply.replace('Gallery local web','Stale renamed web');
 assert.equal(localGallerySourceId(changed,row),null);
 assert.deepEqual(c.ports.chats.snapshot(),doc);assert.equal(f.rejectedRequests(),0);
});
test('existing actual gallery uses Android resource keys, strict source-open, original preview owner and no new web/file access',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url),src=(f:string)=>readFileSync(new URL(f,root),'utf8');
 const view=src('ets/ui/pang/data/ArtifactLibraryScreen.ets');
 const filters=[...view.matchAll(/this\.filter\(\$r\('app\.string\.(library39_\w+)'\),([^)]*)\)/g)].map(m=>[m[1],m[2]]);
 assert.deepEqual(filters,[['library39_all','null'],['library39_web',"'web'"],['library39_chart',"'chart'"],['library39_table',"'table'"],['library39_image',"'image'"],['library39_file',"'file'"]]);
 for(const locale of ['base','en_US','zh_Hant']){
  const rows=JSON.parse(src('resources/'+locale+'/element/pang_string.json')).string;
  for(const filter of filters)assert.ok(rows.some((r:{name:string})=>r.name===filter[0]));
 }
 assert.match(view,/this\.view\(\)\.total===0&&this\.view\(\)\.complete/);
 assert.match(view,/localGallerySourceId\(latest, entry\)/);assert.match(view,/attachFullOwner/);
 assert.match(view,/PangLocalArtifactPreview/);assert.match(view,/SelectedCsvArtifactViewer/);
 assert.doesNotMatch(view,/WebView|Web\(|loadUrl|loadData|fetch\(|fileIo|picker\./);
 const wrapper=src('ets/pages/PangLocalLibraryPreview.ets');
 assert.match(wrapper,/AgentAppShell\(\{state:this\.productGalleryState/);
 assert.doesNotMatch(src('ets/platform/FoundationHost.ets'),/PangProductGalleryFlowFixture/);
 assert.doesNotMatch(src('ets/core/foundation/previewFixture.ts'),/PangProductGalleryFlowFixture/);
 const scenario=JSON.parse(readFileSync(new URL('actual-gallery-product-filter-preview.json',import.meta.url),'utf8'));
 assert.equal(scenario.page,'pages/PangLocalLibraryPreview');
 assert.ok(scenario.steps.some((s:{tap?:{id?:string}})=>s.tap?.id==='pang-hub-tab-gallery'));
 assert.ok(scenario.steps.some((s:{tap?:{id?:string}})=>s.tap?.id==='pang-gallery-filter-web'));
 assert.ok(scenario.steps.every((s:{tapAt?:unknown})=>s.tapAt===undefined));
});

test('both real hub and registered route mount the same data page, not the independent preview candidate',async()=>{
 const f=await createProductGalleryFlowFixture(),c=f.controller;await c.initialize();
 const before=c.ports.chats.snapshot();c.navigateHub('gallery');assert.equal(c.snapshot().screen,'gallery');
 c.back();assert.equal(c.snapshot().screen,'chat');
 assert.equal(c.openLinePage('ArtifactLibrary','unexpected'),false);
 assert.equal(c.openLinePage('ArtifactLibrary'),true);assert.deepEqual(c.snapshot().linePages,[{name:'ArtifactLibrary',argument:''}]);
 c.back();assert.deepEqual(c.snapshot().linePages,[]);
 assert.deepEqual(c.ports.chats.snapshot(),before);assert.equal(f.rejectedRequests(),0);
 const root=new URL('../../../entry/src/main/',import.meta.url),src=(f:string)=>readFileSync(new URL(f,root),'utf8');
 const shell=src('ets/ui/eta/navigation/AgentAppShell.ets');
 assert.match(shell,/name:'ArtifactLibrary'/);
 assert.match(src('ets/ui/pang/base/PangLinePages.ets'),/DataPages\(/);
 assert.match(src('ets/ui/pang/data/DataPages.ets'),/ArtifactLibraryScreen\(\{/);
 assert.doesNotMatch(shell,/import.*PangGalleryScreen/);
});
