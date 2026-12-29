import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { localArtifactCatalog, CatalogEntry } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { libraryColumns, projectLocalLibrary, resolveLibrarySelection, libraryDayRenderKey, libraryRowRenderKey } from '../../../entry/src/main/ets/core/pang/data/localLibraryGallery';
import { selectedCsvFixtureReply } from '../../../entry/src/main/ets/pages/PangSelectedCsvFixture';
async function fixture(){let raw='';let writes=0;let i=0;let now=new Date(2026,0,1,12).getTime();const store={read:async()=>raw,write:async(v:string)=>{raw=v;writes++;}};
 const repo=new ConversationRepository(store,()=>String(++i),()=>now);await repo.load();const a=await repo.create();let t=await repo.begin(a,'Synthetic own prompt','fake','','chat');await repo.finish(a,t.turnId,'completed','```html\n<html><title>Web local</title><script>throw 1</script></html>\n```\n```svg\n<svg><text>Own graphics</text></svg>\n```\n```chart\n{"kind":"bar","title":"Local chart","data":[["A",2]]}\n```');
 now=new Date(2026,0,2,12).getTime();const b=await repo.create();t=await repo.begin(b,'Synthetic own table','fake','','chat');await repo.finish(b,t.turnId,'completed',selectedCsvFixtureReply());const reopened=new ConversationRepository(store,()=>String(++i),()=>now);await reopened.load();return{repo:reopened,a,b,writes:()=>writes};}
const flat=(v:ReturnType<typeof projectLocalLibrary>)=>v.groups.flatMap(g=>g.rows.flat());
test('actual reopened repository: title-only search, original Web merges graphics, type filters and local descending dates',async()=>{
 const {repo,writes}=await fixture();const before=writes(),catalog=localArtifactCatalog(repo.snapshot());assert.equal(catalog.entries.length,5);
 const all=projectLocalLibrary(catalog,'','all',1,360);assert.equal(all.groups.length,2);assert.equal(all.groups[0].rows[0].length,2);assert.equal(flat(all).length,5);
 assert.deepEqual(new Set(flat(projectLocalLibrary(catalog,'','web',1,720)).map(e=>e.reference.kind)),new Set(['page','graphic']));assert.equal(flat(projectLocalLibrary(catalog,' LOCAL ','web',1,360)).length,1);assert.equal(flat(projectLocalLibrary(catalog,'throw 1','all',1,360)).length,0);
 assert.equal(flat(projectLocalLibrary(catalog,'','image',1,360)).length,0);assert.equal(flat(projectLocalLibrary(catalog,'','file',1,360)).length,0);assert.equal(flat(projectLocalLibrary(catalog,'','chart',1,360)).length,1);assert.equal(flat(projectLocalLibrary(catalog,'','table',1,360)).length,2);assert.equal(writes(),before);
 assert.deepEqual([299,300,679,680].map(libraryColumns),[1,2,2,3]);assert.equal(libraryColumns(NaN),1);
 assert.ok(all.groups[0].time!>all.groups[1].time!);
});
test('explicit selected entry is freshly verified against exact stored identity; web is inert; deleted/forged/obsolete rows fail',async()=>{
 const {repo,a,b}=await fixture();const doc=repo.snapshot(),entries=localArtifactCatalog(doc).entries;
 for(const entry of entries){const selected=resolveLibrarySelection(doc,entry);assert.ok(selected);assert.equal(selected.entry.id,entry.id);if(entry.reference.kind==='table'){assert.ok(selected.fullTable?.body.includes('LAST-'));assert.equal(selected.entry.reference.conversationId,b);}if(entry.reference.kind==='page'||entry.reference.kind==='graphic'){assert.deepEqual(selected.preview,{kind:'openOriginal'});assert.equal(selected.fullTable,null);assert.equal(selected.entry.reference.conversationId,a);}}
 const entry=entries[0];for(const invalid of [{...entry,id:'bad'},{...entry,title:'changed'},{...entry,time:1},{...entry,reference:{...entry.reference,offset:entry.reference.offset+1}}])assert.equal(resolveLibrarySelection(doc,invalid),null);
 assert.equal(resolveLibrarySelection(null,entry),null);await repo.remove(entry.reference.conversationId);assert.equal(resolveLibrarySelection(repo.snapshot(),entry),null);
});
test('grouping keeps partial flag, unknown clock last and no dropped rows across pagination',async()=>{
 const {repo}=await fixture();const first=localArtifactCatalog(repo.snapshot()).entries[0];const entries:CatalogEntry[]=Array.from({length:81},(_,i)=>({...first,id:String(i),time:i===80?NaN:first.time+i}));const cat={entries,complete:false};const one=projectLocalLibrary(cat,'','all',1,720);assert.equal(flat(one).length,40);assert.equal(one.more,true);assert.equal(one.complete,false);
 const all=projectLocalLibrary(cat,'','all',3,720);assert.equal(flat(all).length,81);assert.equal(all.more,false);assert.equal(all.groups.at(-1)?.time,null);assert.equal(flat(all).at(-1)?.id,'80');assert.equal(new Set(flat(all).map(e=>e.id)).size,81);
});
test('gallery references existing exact Android three-language keys and only native inert local actions',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url);const source=readFileSync(new URL('ets/ui/pang/data/LocalLibraryGallery.ets',root),'utf8');const keys=[...source.matchAll(/app\.string\.([a-zA-Z0-9_]+)/g)].map(m=>m[1]).filter(k=>k.startsWith('library39_'));
 for(const locale of ['base','en_US','zh_Hant']){const rows=JSON.parse(readFileSync(new URL('resources/'+locale+'/element/pang_string.json',root),'utf8')).string;for(const key of keys)assert.ok(rows.some((r:{name:string})=>r.name===key));}
 assert.match(source,/resolveLibrarySelection\(this\.readSnapshot\(\),entry\)/);assert.match(source,/PangLocalArtifactPreview/);assert.match(source,/SelectedCsvArtifactViewer/);assert.doesNotMatch(source,/WebView|Web\(|loadUrl|loadData|eval\(|http:|https:/);
});

test('Previewer fixture uses actual committed dates, retains archived source per Android, excludes removed/unclosed/interrupted and persists selected identity without simulating a chat',async()=>{
 const {createLocalLibraryFixture,selectFixtureSource}=await import('../../../entry/src/main/ets/pages/PangLocalLibraryFixture');const f=await createLocalLibraryFixture();
 const catalog=localArtifactCatalog(f.repository.snapshot());assert.equal(catalog.complete,true);assert.equal(catalog.entries.length,5);assert.equal(f.repository.get(f.archiveId)?.archived,true);assert.equal(f.repository.selectedId,f.webId);
 const dates=projectLocalLibrary(catalog,'','all',1,360).groups.map(g=>g.key);assert.deepEqual(dates,['2026-1-2','2026-1-1']);
 assert.equal(projectLocalLibrary(catalog,'','web',1,360).total,2);assert.equal(projectLocalLibrary(catalog,'','image',1,360).total,0);assert.equal(projectLocalLibrary(catalog,'CSV A','table',1,360).total,1);assert.equal(projectLocalLibrary(catalog,'forbidden','all',1,360).total,0);
 const csv=catalog.entries.find(e=>e.title==='CSV A · CSV B · CSV C')!;assert.equal(csv.id,'["gallery-own-2","table-run",23,"table"]');assert.ok(resolveLibrarySelection(f.repository.snapshot(),csv)?.fullTable?.body.includes('late-cell-end'));
 assert.equal(await selectFixtureSource(f,'absent'),false);assert.equal(f.repository.selectedId,f.webId);assert.equal(await selectFixtureSource(f,csv.reference.conversationId),true);assert.equal(f.repository.selectedId,f.tableId);assert.deepEqual(localArtifactCatalog(f.repository.snapshot()),catalog);
 const root=new URL('../../../entry/src/main/',import.meta.url),pages=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')).src as string[];assert.equal(pages.includes('pages/PangLocalLibraryPreview'),false);
 const wrapper=readFileSync(new URL('ets/pages/PangLocalLibraryPreview.ets',root),'utf8');assert.match(wrapper,/Test-only persisted selected ID/);assert.match(wrapper,/LocalLibraryGallery/);assert.doesNotMatch(wrapper,/ChatPage|FoundationHost|WebView|loadUrl|fetch\(/);
 const manifest=JSON.parse(readFileSync(new URL('preview-manifest.json',import.meta.url),'utf8'));assert.deepEqual(manifest,[{file:'selected-csv-preview.json',page:'pages/PangSelectedCsvArtifactPreview'},{file:'local-library-gallery-preview.json',page:'pages/PangLocalLibraryPreview'},{file:'local-number-artifact-preview.json',page:'pages/PangLocalLibraryPreview'},{file:'local-import-flow-preview.json',page:'pages/PangLocalLibraryPreview'},{file:'markdown-export-flow-preview.json',page:'pages/PangLocalLibraryPreview'},{file:'markdown-export-confirmed-preview.json',page:'pages/PangLocalLibraryPreview'},{file:'actual-gallery-product-filter-preview.json',page:'pages/PangLocalLibraryPreview'},{file:'native-memory-long-image-preview.json',page:'pages/PangLocalLibraryPreview'},{file:'message-selection-in-app.json',page:'pages/FoundationPreview'},{file:'local-import-subset-preview.json',page:'pages/PangLocalLibraryPreview'},
    {file:'data48-backup-in-app.json',page:'pages/FoundationPreview'},
    {file:'data48-image-settings-in-app.json',page:'pages/FoundationPreview'},
    {file:'data48-attachment-in-app.json',page:'pages/FoundationPreview'},
    {file:'data48-gallery-in-app.json',page:'pages/FoundationPreview'},
    {file:'data48-long-image-in-app.json',page:'pages/FoundationPreview'},
    {file:'data48-import-check-in-app.json',page:'pages/FoundationPreview'},
    {file:'data48-web-reopen-in-app.json',page:'pages/FoundationPreview'},
    {file:'data48-svg-reopen-in-app.json',page:'pages/FoundationPreview'},
    {file:'data48-markdown-in-app.json',page:'pages/FoundationPreview'},
    {file:'data49-external-chat.json',page:'pages/FoundationPreview'},
    {file:'data49-diagnostics.json',page:'pages/FoundationPreview'},
    {file:'data49-usage.json',page:'pages/FoundationPreview'},
    {file:'data49-usage-gallery.json',page:'pages/PangUsageGallery49'},
    {file:'data49-render.json',page:'pages/FoundationPreview'},
    {file:'data49-chart.json',page:'pages/FoundationPreview'},
    {file:'data49-revisions.json',page:'pages/FoundationPreview'},
    {file:'data49-artifact-gallery.json',page:'pages/PangArtifactGallery49'},
    {file:'data49-album-save.json',page:'pages/FoundationPreview'},
    {file:'data49-image-omission.json',page:'pages/FoundationPreview'},
    {file:'chat49-share.json',page:'pages/PangLocalLibraryPreview'}]);
 const scenario=JSON.parse(readFileSync(new URL('local-library-gallery-preview.json',import.meta.url),'utf8'));assert.equal(scenario.page,'pages/PangLocalLibraryPreview');for(const entry of catalog.entries){assert.ok(scenario.steps.some((s:{expect?:{id?:string};waitFor?:{id?:string}})=>s.expect?.id==='pang-library-entry-'+entry.id||s.waitFor?.id==='pang-library-entry-'+entry.id));}
});


test('retained date identity changes renderer key only for actual visible members/layout, preventing stale ForEach rows',async()=>{
 const {repo}=await fixture();const catalog=localArtifactCatalog(repo.snapshot());const all=projectLocalLibrary(catalog,'','all',1,0),wide=projectLocalLibrary(catalog,'','all',1,360);
 assert.equal(all.groups[0].key,wide.groups[0].key);assert.notEqual(libraryDayRenderKey(all.groups[0]),libraryDayRenderKey(wide.groups[0]));
 const stable=projectLocalLibrary(catalog,'','all',1,360);assert.equal(libraryDayRenderKey(wide.groups[0]),libraryDayRenderKey(stable.groups[0]));
 const sameDate=projectLocalLibrary(catalog,'','web',1,360).groups[0],original=wide.groups.find(g=>g.key===sameDate.key)!;assert.equal(original.key,sameDate.key);assert.notEqual(libraryDayRenderKey(original),libraryDayRenderKey(sameDate));
 const search=projectLocalLibrary(catalog,'local','web',1,360).groups[0];assert.equal(search.key,sameDate.key);assert.notEqual(libraryDayRenderKey(search),libraryDayRenderKey(sameDate));
 const row=sameDate.rows[0];assert.equal(libraryRowRenderKey(row),libraryRowRenderKey(row.slice()));assert.notEqual(libraryRowRenderKey(row),libraryRowRenderKey(row.slice(0,1)));assert.notEqual(libraryRowRenderKey(row),libraryRowRenderKey(row.map(e=>({...e,title:e.title+' refreshed'}))));
 const ui=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/data/LocalLibraryGallery.ets',import.meta.url),'utf8');assert.match(ui,/libraryDayRenderKey\(group\)/);assert.match(ui,/libraryRowRenderKey\(row\)/);assert.match(ui,/pang-library-day-.*group\.key/);assert.match(ui,/pang-library-entry-.*entry\.id/);
});
