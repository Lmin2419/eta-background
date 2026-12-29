import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {ConversationRepository,Conversation} from '../../../entry/src/main/ets/core/conversations';
import {localArtifactCatalog,CatalogEntry,previewLocalArtifact} from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import {openSelectedCsvArtifact} from '../../../entry/src/main/ets/core/pang/data/selectedCsvArtifact';
class Store{raw='';async read(){return this.raw;}async write(value:string){this.raw=value;}}
const csv='Header A,Header B,Header C,Header D\r\n"quoted, comma",2,3,4\r\n"a ""double"" quote",5,6,7\r\n"multi\r\nline",8,9,10\r\nD,11,12,13\r\nE,14,15,16\r\nF,17,18,19\r\nG,20,21,22\r\nH,23,24,25\r\nI,26,27,"full last cell: '+ 'x'.repeat(200)+'"\r\n';
const tsv='\tB\tC\t\n1\t2\t3\t4\n2\t3\t4\t5\n3\t4\t5\t6\n4\t5\t6\t7\n5\t6\t7\t8\n6\t7\t8\t9\n7\t8\t9\t10\n8\t9\t10\t\n';
async function fixture(){
  const storage=new Store();let seq=0;const id=()=>`local-${++seq}`;
  const repo=new ConversationRepository(storage,id,()=>1000);await repo.load();const c=await repo.create('fixed-profile','chat');
  const turn=await repo.begin(c,'synthetic own question','fixed-model','fixed-profile','chat','fixed-run');
  const reply='Before table\r\n```csv\r\n'+csv+'```\r\n~~~tsv\n'+tsv+'~~~\nAfter table';
  await repo.finish(c,turn.turnId,'completed',reply);
  const reopened=new ConversationRepository(storage,id,()=>2000);await reopened.load();const actual=reopened.get(c)!;
  const doc=reopened.snapshot();const entries=localArtifactCatalog(doc).entries.filter(e=>e.reference.kind==='table');assert.equal(entries.length,2);
  return{actual,doc,entries};
}
test('explicit persisted source selected by exact ref returns every original CSV/TSV character rather than preview sample',async()=>{
  const {actual,doc,entries}=await fixture();const results=entries.map(e=>openSelectedCsvArtifact(actual,e));
  const fullCsv=results.find(x=>x?.format==='csv'),fullTsv=results.find(x=>x?.format==='tsv');
  assert.ok(fullCsv&&fullTsv);assert.equal(fullCsv.body,csv);assert.equal(fullTsv.body,tsv);assert.equal(fullCsv.title,'Header A,Header B,Header C,Header D');assert.equal(fullTsv.title,'\tB\tC\t');
  assert.ok(fullCsv.body.includes('full last cell'));assert.ok(fullTsv.body.endsWith('8\t9\t10\t\n'));
  for(const e of entries){const old=previewLocalArtifact(doc,e.reference);assert.equal(old.kind,'table');if(old.kind==='table'){assert.equal(old.rows.length,4);assert.equal(old.rows[0].length,3);assert.equal(old.hasMore,true);}}
});
test('stale, forged, unknown, unclosed, or no-longer-completed selected table never opens',async()=>{
  const {actual,entries}=await fixture(),e=entries.find(x=>openSelectedCsvArtifact(actual,x)?.format==='csv')!;
  const reply=actual.turns[0].reply;const withReply=(text:string):Conversation=>({...actual,turns:actual.turns.map(t=>({...t,reply:text}))});
  const forged=(reference:CatalogEntry['reference']):CatalogEntry=>({...e,reference,id:JSON.stringify([reference.conversationId,reference.turnId,reference.offset,reference.kind])});
  assert.equal(openSelectedCsvArtifact(null,e),null);assert.equal(openSelectedCsvArtifact({...actual,id:'other'},e),null);
  for(const candidate of [{...e,id:'forged'},{...e,title:'old'},{...e,time:0},forged({...e.reference,offset:e.reference.offset+1}),forged({...e.reference,turnId:'different'}),forged({...e.reference,kind:'page'})])assert.equal(openSelectedCsvArtifact(actual,candidate),null);
  assert.equal(openSelectedCsvArtifact({...actual,turns:[]},e),null);assert.equal(openSelectedCsvArtifact({...actual,turns:actual.turns.map(t=>({...t,status:'failed'}))},e),null);
  assert.equal(openSelectedCsvArtifact(withReply(reply.replace('```\r\n~~~tsv','~~~tsv')),e),null);
  assert.equal(openSelectedCsvArtifact(withReply(reply.replace('Header A','Different')),e),null);
  assert.equal(openSelectedCsvArtifact(withReply('```html\n'+csv+'```'),e),null);
});
test('dedicated Android strings match manifest and viewer contains only inert native text',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url),manifest=JSON.parse(readFileSync(new URL('RESOURCE_REFERENCES.source',import.meta.url),'utf8')) as {keys:string[];sources:{locale:string;values:string[]}[]};
  for(const s of manifest.sources){const rows=JSON.parse(readFileSync(new URL('resources/'+s.locale+'/element/pang41_data_string.json',root),'utf8')).string;assert.deepEqual(rows,manifest.keys.map((name,i)=>({name,value:s.values[i]})));}
  const view=readFileSync(new URL('ets/ui/pang/data/SelectedCsvArtifactViewer.ets',root),'utf8');assert.match(view,/Text\(this\.artifact\.body\)/);assert.match(view,/ScrollDirection\.Horizontal/);assert.doesNotMatch(view,/WebView|Web\(|loadUrl|loadData|eval\(|copyOption|exportFile|\.maxLines\([^)]*\).*pang-local-artifact-full-body/);
});

test('explicit preview-only fixture resolves both exact persisted artifact refs with full raw content; production page registration unchanged',async()=>{
  const f=await import('../../../entry/src/main/ets/pages/PangSelectedCsvFixture');
  const storage=new Store();let seq=0;const id=()=>`preview-fixture-${++seq}`;
  const repo=new ConversationRepository(storage,id,()=>1000);await repo.load();const c=await repo.create('fixture-profile','chat');
  const turn=await repo.begin(c,'Synthetic table fixture','fixed-model','fixture-profile','chat','fixture-run');await repo.finish(c,turn.turnId,'completed',f.selectedCsvFixtureReply());
  const reopened=new ConversationRepository(storage,id,()=>2000);await reopened.load();const entries=localArtifactCatalog(reopened.snapshot()).entries.sort((a,b)=>a.reference.offset-b.reference.offset);
  assert.equal(entries.length,2);const first=openSelectedCsvArtifact(reopened.get(c)!,entries[0])!,second=openSelectedCsvArtifact(reopened.get(c)!,entries[1])!;
  assert.equal(first.body,f.selectedCsvFixture());assert.equal(second.body,f.selectedTsvFixture());assert.ok(first.body.includes('TEN-CSV,20,30,"long-cell-start'));assert.ok(first.body.includes('long-cell-end'));assert.ok(first.body.includes('LAST-CSV'));assert.ok(second.body.includes('TEN-TSV\t20\t30\t40'));assert.ok(second.body.endsWith('LAST-TSV\t72\t108\t\n'));assert.ok(first.body.includes('LATE-CSV,84,126,"late-cell-start'));assert.ok(first.body.includes('late-cell-end'));assert.ok(first.body.split('\r\n').length>64);assert.ok(second.body.split('\n').length>64);
  const root=new URL('../../../entry/src/main/',import.meta.url),pages=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')).src as string[];assert.equal(pages.includes('pages/PangSelectedCsvArtifactPreview'),false);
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
});
