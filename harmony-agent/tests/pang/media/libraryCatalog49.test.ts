import test from 'node:test';
import assert from 'node:assert/strict';
import type { ChatTurn,ConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { toolSummary } from '../../../entry/src/main/ets/core/toolSummary';
import { currentLibraryAsset,scanLibraryCatalog,selectedLibraryVersion } from '../../../entry/src/main/ets/core/pang/data/libraryCatalog';
import { galleryDisplayLayout,galleryConversationDates,galleryDisplayRowKey } from '../../../entry/src/main/ets/core/pang/data/galleryDisplayLayout';
import { currentGallerySample } from '../../../entry/src/main/ets/core/pang/data/gallerySamplePreview';
import { openSelectedCsvArtifact } from '../../../entry/src/main/ets/core/pang/data/selectedCsvArtifact';
import { localGallerySourceId,localGalleryView } from '../../../entry/src/main/ets/core/eta/presentation/localGalleryView';
const otherRows='\nQ1,1\nQ2,2\nQ3,3\nQ4,4\nQ5,5\nQ6,6\nQ7,7';
const fence=(body:string)=>'```csv\n'+body+otherRows+'\n```';
const csv=fence('Name,Value\nA,2');
const item=(i:number,reply=csv,request='Original private prompt'):ChatTurn=>({
  id:'turn-'+i,mode:'chat',startedAt:i,endedAt:i+1,status:'completed',modelLabel:'fixture',notice:'',steps:[],request,reply
});
const doc=(turns:ChatTurn[]):ConversationDocument=>({version:1,selectedId:'chat',conversations:[
  {id:'chat',title:'fixture',profileId:'',mode:'chat',createdAt:1,updatedAt:2,turns}
]});
test('incremental production catalog traverses over 2,000 items, two million characters, and 50 display pages',async()=>{
  const reply='x'.repeat(1001)+'\n'+csv;
  const document=doc(Array.from({length:2101},(_,i)=>item(i,reply)));
  let pauses=0;
  const catalog=await scanLibraryCatalog(document,()=>true,undefined,async()=>{pauses++;});
  assert.equal(pauses,175);
  assert.equal(catalog?.complete,true);
  assert.equal(catalog?.entries.length,2101);
  const all=localGalleryView(catalog!,'','table',53);
  assert.equal(all.more,false);assert.equal(all.entries.length,2101);
  assert.equal(localGallerySourceId(document,all.entries.at(-1)!),'chat');
  assert.doesNotMatch(JSON.stringify(catalog),/private prompt|xxxxxxxxxx/);
});
test('oversized Android rows are ignored individually, not a reason to lose later sources',async()=>{
  const reply='a'.repeat(659999-csv.length)+'\n'+csv;
  const document=doc([item(1,reply+' '),item(2,reply),item(3)]);
  const catalog=await scanLibraryCatalog(document,()=>true);
  assert.deepEqual(catalog?.entries.map(row=>row.reference.turnId),['turn-3','turn-2']);
  const row=catalog!.entries[1];
  assert.equal(localGallerySourceId(document,row),'chat');
  assert.equal(currentGallerySample(document,row)?.kind,'table');
  assert.equal(openSelectedCsvArtifact(document.conversations[0],row)?.body,'Name,Value\nA,2'+otherRows+'\n');
  document.conversations[0].turns.splice(1,1);
  assert.equal(currentGallerySample(document,row),null);
  assert.equal(localGallerySourceId(document,row),null);
});
test('scan superseded while yielding can never restore an older result',async()=>{
  const document=doc(Array.from({length:48},(_,i)=>item(i)));
  let valid=true,pauses=0;
  const found=await scanLibraryCatalog(document,()=>valid,undefined,async()=>{valid=false;pauses++;});
  assert.equal(found,null);assert.equal(pauses,1);
});
test('revisions retain distinct original references only for a lone matching title and type',async()=>{
  const turn=item(2,fence('Name,Value\nB,3'),'revise the values');
  const one=await scanLibraryCatalog(doc([item(1)]),()=>true);
  const document=doc([item(1),turn,item(3,fence('Different,Title\nC,4'),'修改'),item(4,csv+'\n'+csv,'调整')]);
  const catalog=await scanLibraryCatalog(document,()=>true);
  assert.equal(catalog?.entries.length,4);
  const group=catalog!.entries.find(entry=>entry.versions)!;
  const previous=selectedLibraryVersion(group,group.id),last=selectedLibraryVersion(group,'');
  assert.equal(previous.reference.turnId,'turn-1');assert.equal(last.reference.turnId,'turn-2');
  assert.equal(openSelectedCsvArtifact(document.conversations[0],last)?.body,'Name,Value\nB,3'+otherRows+'\n');
  assert.equal(openSelectedCsvArtifact(document.conversations[0],previous)?.body,'Name,Value\nA,2'+otherRows+'\n');
  const oneEntries=one!.entries;
  const key=(entries:typeof oneEntries)=>galleryDisplayRowKey({entries,columns:2,selected:false});
  assert.notEqual(key([group]),key(one!.entries));
});
test('successful files and generated images respect ownership, private paths, Android batch sizes and source removal',async()=>{
  const turn=item(1,'');
  const file=(name:string,id:string,status:'completed'|'failed'='completed')=>({id,tool:'file_write',status,detail:name+'\nprivate content',argsLength:name.length,startedAt:1});
  turn.steps=[file('report.txt','a'),file('report.txt','b'),file('../not-a-name','c'),file('MEMORY.md','d'),
    file('failed.bin','e','failed'),{id:'image',tool:'generate_image',status:'completed',startedAt:1}];
  const images=(owner:string,id:string)=>owner==='chat'&&id===turn.id?
    Array.from({length:7},(_,i)=>({id:'image-'+i,batch:i<5?'first':'second',prompt:'hidden photo prompt',uri:'private image path'})):[];
  const document=doc([turn]),dates=galleryConversationDates(document);
  const catalog=(await scanLibraryCatalog(document,()=>true,images))!;
  assert.equal(catalog.entries.length,7);
  assert.doesNotMatch(JSON.stringify(catalog),/hidden|private|failed|MEMORY|not-a-name/);
  const photos=galleryDisplayLayout(catalog,dates,'','image',1,340,'');
  assert.equal(photos.total,6);assert.equal(photos.days[0].rows.length,3);
  assert.equal(galleryDisplayLayout(catalog,dates,'report','file',1,340,'').total,1);
  const fileEntry=catalog.entries.find(row=>row.reference.kind==='file')!;
  assert.equal(fileEntry.versions?.length,2);
  const picture=catalog.entries.find(row=>row.reference.kind==='image')!;
  assert.equal(currentLibraryAsset(document,picture,images)?.id,picture.id);
  assert.equal(currentLibraryAsset(document,picture,()=>[]),undefined);
  assert.equal(currentLibraryAsset(document,{...picture,asset:'different'},images),undefined);
  turn.steps=[];
  assert.equal(currentLibraryAsset(document,fileEntry,images),undefined);
  assert.equal(currentLibraryAsset(document,picture,images),undefined);
});

test('wide and long tables use the Android body budget and validated file names stay distinct',async()=>{
  const line=Array.from({length:132},()=>1).join(',');
  const body=Array.from({length:1150},()=>line).join('\n');
  const entries=(await scanLibraryCatalog(doc([item(1,fence(body)),item(2,fence(body+'\n'+body)),
    item(3,'```csv\nA,B\n1,2\n```')]),()=>true))!.entries;
  assert.deepEqual(entries.map(row=>row.reference.turnId),['turn-1']);
  for(const suffix of ['first','second']){
    const name='a'.repeat(146)+suffix+'.txt';
    assert.equal(toolSummary('file_write',JSON.stringify({name})),name);
    assert.equal(toolSummary('file_edit',JSON.stringify({name})),name);
  }
});
