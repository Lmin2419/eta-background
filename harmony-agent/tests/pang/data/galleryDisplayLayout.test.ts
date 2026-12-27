import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { CatalogEntry,localArtifactCatalog } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { localGallerySourceId } from '../../../entry/src/main/ets/core/eta/presentation/localGalleryView';
import { openSelectedCsvArtifact } from '../../../entry/src/main/ets/core/pang/data/selectedCsvArtifact';
import { galleryConversationDates,galleryDisplayLayout,galleryDisplayDayKey,galleryDisplayRowKey } from '../../../entry/src/main/ets/core/pang/data/galleryDisplayLayout';
import { currentGallerySample, gallerySampleMatches } from '../../../entry/src/main/ets/core/pang/data/gallerySamplePreview';
const jan=(day:number)=>new Date(2026,0,day,12).getTime();
const csv='A,B,C,D\n1,2,3,4\n2,3,4,5\n3,4,5,6\n4,5,6,7\n5,6,7,8\n6,7,8,9\n7,8,9,10\n8,9,10,11\n';
const chart=(title:string)=>'```chart\n'+JSON.stringify({kind:'bar',title,data:[['A',2]]})+'\n```';
async function fixture(){let raw='',seq=0,now=jan(1),writes=0;const storage={read:async()=>raw,write:async(v:string)=>{raw=v;writes++;}};const repo=new ConversationRepository(storage,()=>String(++seq),()=>now);await repo.load();const a=await repo.create('synthetic-profile','chat');let t=await repo.begin(a,'Synthetic older table','fixed-model','synthetic-profile','chat','old-table');await repo.finish(a,t.turnId,'completed','```csv\n'+csv+'```');now=jan(2);const b=await repo.create('synthetic-profile','chat');t=await repo.begin(b,'Second own conversation','fixed-model','synthetic-profile','chat','other-chart');await repo.finish(b,t.turnId,'completed',chart('Other chart'));now=jan(3);t=await repo.begin(a,'New own artifacts','fixed-model','synthetic-profile','chat','new-artifacts');await repo.finish(a,t.turnId,'completed',chart('New chart')+'\n\n'+chart('More chart'));const reopened=new ConversationRepository(storage,()=>String(++seq),()=>now);await reopened.load();return{repo:reopened,a,b,writes:()=>writes};}
const flat=(v:ReturnType<typeof galleryDisplayLayout>)=>v.days.flatMap(g=>g.rows.flatMap(r=>r.entries));
test('actual reopened repository groups by current conversation updatedAt, not old turn date; identities and exact H1 source remain unchanged',async()=>{
 const f=await fixture(),before=f.writes(),doc=f.repo.snapshot(),catalog=localArtifactCatalog(doc),dates=galleryConversationDates(doc),original=JSON.stringify(catalog);
 assert.equal(catalog.entries.length,4);const old=catalog.entries.find(e=>e.reference.turnId==='old-table')!;assert.equal(old.time,jan(1));assert.equal(doc.conversations.find(c=>c.id===f.a)?.updatedAt,jan(3));
 const layout=galleryDisplayLayout(catalog,dates,'',null,1,632,'');assert.deepEqual(layout.days.map(g=>g.key),['2026-1-3','2026-1-2']);assert.equal(layout.days[0].time,jan(3));assert.equal(layout.days[0].rows.flatMap(r=>r.entries).filter(e=>e.reference.conversationId===f.a).length,3);
 assert.ok(layout.days[0].rows.some(r=>r.entries.includes(old)));for(const entry of flat(layout))assert.strictEqual(entry,catalog.entries.find(e=>e.id===entry.id));
 assert.equal(openSelectedCsvArtifact(f.repo.get(f.a)!,old)?.body,csv);assert.equal(localGallerySourceId(doc,old),f.a);assert.equal(JSON.stringify(catalog),original);assert.equal(f.writes(),before);
});
test('same current entries and source order at responsive breakpoints; selected chart/table spans full row and row keys change only as actual memberships do',async()=>{
 const f=await fixture(),doc=f.repo.snapshot(),catalog=localArtifactCatalog(doc),dates=galleryConversationDates(doc);
 const layout=(width:number,selected='',query='',kind:CatalogEntry['reference']['kind']|null=null)=>galleryDisplayLayout(catalog,dates,query,kind,1,width,selected);
 const ids=flat(layout(632)).map(e=>e.id),selected=catalog.entries.find(e=>e.reference.turnId==='old-table')!.id;
 for(const [width,cols] of [[299,1],[300,2],[679,2],[680,3]]){
  const plain=layout(width);assert.deepEqual(flat(plain).map(e=>e.id),ids);for(const row of plain.days.flatMap(g=>g.rows)){assert.equal(row.columns,cols);assert.equal(row.selected,false);assert.ok(row.entries.length<=cols);}
  const expanded=layout(width,selected),spans=expanded.days.flatMap(g=>g.rows).filter(r=>r.selected);assert.equal(spans.length,1);assert.equal(spans[0].columns,cols);assert.deepEqual(spans[0].entries.map(e=>e.id),[selected]);assert.deepEqual(flat(expanded).map(e=>e.id),ids);
 }
 const chartId=catalog.entries.find(e=>e.reference.kind==='chart')!.id;const chartExpanded=layout(632,chartId);assert.equal(chartExpanded.days.flatMap(g=>g.rows).filter(row=>row.selected).length,1);assert.deepEqual(chartExpanded.days.flatMap(g=>g.rows).find(row=>row.selected)?.entries.map(e=>e.id),[chartId]);assert.equal(layout(632,'unknown-source').days.flatMap(g=>g.rows).some(row=>row.selected),false);
 const p=layout(632),repeat=layout(640);assert.equal(galleryDisplayDayKey(p.days[0]),galleryDisplayDayKey(repeat.days[0]));assert.notEqual(galleryDisplayDayKey(p.days[0]),galleryDisplayDayKey(layout(632,selected).days[0]));assert.notEqual(galleryDisplayDayKey(p.days[0]),galleryDisplayDayKey(layout(750).days[0]));assert.notEqual(galleryDisplayDayKey(p.days[0]),galleryDisplayDayKey(layout(632,'','','chart').days[0]));assert.equal(galleryDisplayRowKey(p.days[0].rows[0]),galleryDisplayRowKey(repeat.days[0].rows[0]));
 assert.equal(flat(layout(632,'','Synthetic older')).length,0);assert.equal(flat(layout(632,'','New chart')).length,1);assert.equal(flat(layout(632,'','','table')).length,1);
});
test('unknown and ambiguous current dates show no invented date and sort after known; original page size/partial flag preserved',async()=>{
 const f=await fixture(),doc=f.repo.snapshot(),entry=localArtifactCatalog(doc).entries[0];const entries=Array.from({length:82},(_,i):CatalogEntry=>({...entry,id:String(i),reference:{...entry.reference,conversationId:i<40?'newer':i<80?'older':i===80?'unknown':'ambiguous'}}));
 // The incoming catalog order is deliberately reversed relative to the actual conversation dates.
 const catalog={entries:entries.slice().reverse(),complete:false};const dates=[{id:'older',updatedAt:jan(1)},{id:'newer',updatedAt:jan(3)},{id:'unknown',updatedAt:NaN},{id:'ambiguous',updatedAt:jan(2)},{id:'ambiguous',updatedAt:jan(3)}];
 const one=galleryDisplayLayout(catalog,dates,'',null,1,632,'');assert.equal(one.total,82);assert.equal(flat(one).length,40);assert.ok(flat(one).every(e=>e.reference.conversationId==='newer'));assert.equal(one.more,true);assert.equal(one.complete,false);
 const all=galleryDisplayLayout(catalog,dates,'',null,3,632,'');assert.equal(all.more,false);assert.deepEqual(all.days.map(d=>d.key),['2026-1-3','2026-1-1','unknown']);assert.equal(all.days.at(-1)?.time,null);assert.equal(flat(all).length,82);assert.equal(new Set(flat(all).map(e=>e.id)).size,82);
 const missing=galleryDisplayLayout(catalog,[],'',null,3,632,'');assert.equal(missing.days.length,1);assert.equal(missing.days[0].time,null);
});
test('retained chart and CSV sample closes on missing, ambiguous, incomplete, or changed local source',async()=>{
 const f=await fixture(),before=f.writes(),doc=f.repo.snapshot(),entries=localArtifactCatalog(doc).entries;
 const table=entries.find(e=>e.reference.turnId==='old-table')!,chartEntry=entries.find(e=>e.title==='New chart')!;
 for(const entry of [table,chartEntry]){
   const sample=currentGallerySample(doc,entry);
   assert.ok(sample);
   assert.equal(sample.kind,entry.reference.kind);
   assert.equal(gallerySampleMatches(doc,entry,sample),true);
   assert.equal(gallerySampleMatches(null,entry,sample),false);
   assert.equal(gallerySampleMatches({...doc,conversations:doc.conversations.filter(c=>c.id!==entry.reference.conversationId)},entry,sample),false);
   const duplicate=structuredClone(doc);duplicate.conversations.push(duplicate.conversations.find(c=>c.id===entry.reference.conversationId)!);
   assert.equal(gallerySampleMatches(duplicate,entry,sample),false);
   const changed=structuredClone(doc),turn=changed.conversations.find(c=>c.id===entry.reference.conversationId)!.turns.find(t=>t.id===entry.reference.turnId)!;
   turn.reply=entry===table?turn.reply.replace('1,2,3,4','9,2,3,4'):turn.reply.replace('[["A",2]]','[["A",3]]');
   assert.equal(gallerySampleMatches(changed,entry,sample),false);
   turn.status='interrupted';
   assert.equal(gallerySampleMatches(changed,entry,sample),false);
   assert.equal(currentGallerySample(doc,{...entry,title:'forged label'}),null);
   assert.equal(currentGallerySample(doc,{...entry,id:'forged-id'}),null);
   const unrelated=structuredClone(doc);unrelated.conversations.find(c=>c.id===f.b)!.title='Unrelated title changed';
   assert.equal(gallerySampleMatches(unrelated,entry,sample),true);
 }
 assert.equal(f.writes(),before);
});
