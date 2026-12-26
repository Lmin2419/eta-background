import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository, ConversationDocument, ChatTurn } from '../../entry/src/main/ets/core/conversations';
import { filterLocalArtifacts, localArtifactCatalog, parseLocalChart, previewLocalArtifact } from '../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
const fence=(language:string,body:string):string=>'\x60\x60\x60'+language+'\n'+body+'\n\x60\x60\x60';
const chart=fence('chart',JSON.stringify({kind:'bar',title:'Weekly fixture',data:[['A',20],['B',9]]}));
const html=fence('html','<!doctype html><html><head><title>Local fixture</title></head><body><script>throw new Error("Never evaluated")</script><a href="https://example.invalid/">link</a></body></html>');
const svg=fence('svg','<svg xmlns="http://www.w3.org/2000/svg"><text>Local fixture</text></svg>');
const csv=fence('csv','"Name, fixture",Value\nA,1\nB,2\nC,3\nD,4\nE,5\nF,6\nG,7\nH,8');

test('actual app repository committed snapshot, reopen and delete without extra writes',async()=>{
  let raw=''; let writes=0; let sequence=0;
  const storage={read:async()=>raw,write:async(value:string)=>{raw=value;writes++;}};
  const repo=new ConversationRepository(storage,()=>String(++sequence),()=>sequence+1);
  await repo.load(); const id=await repo.create();
  const current=await repo.begin(id,'synthetic prompt','fixture','', 'chat');
  await repo.progress(id,current.turnId,chart);
  assert.equal(localArtifactCatalog(repo.snapshot()).entries.length,0);
  await repo.finish(id,current.turnId,'completed',[chart,html,svg,csv].join('\n\n'));
  const before=raw, beforeWrites=writes;
  const catalog=localArtifactCatalog(repo.snapshot());
  assert.equal(catalog.complete,true);
  assert.deepEqual(new Set(catalog.entries.map(e=>e.reference.kind)),new Set(['chart','page','graphic','table']));
  assert.equal(new Set(catalog.entries.map(e=>e.id)).size,4);
  assert.ok(!JSON.stringify(catalog).includes('example.invalid'));
  assert.ok(!JSON.stringify(catalog).includes('synthetic prompt'));
  const hit=filterLocalArtifacts(catalog.entries,'WEEKLY','chart');
  assert.equal(hit.length,1);
  assert.deepEqual(previewLocalArtifact(repo.snapshot(),hit[0].reference),{kind:'chart',chart:{kind:'bar',title:'Weekly fixture',points:[{label:'A',value:20},{label:'B',value:9}]}});
  const table=catalog.entries.find(e=>e.reference.kind==='table')!;
  assert.deepEqual(previewLocalArtifact(repo.snapshot(),table.reference),{kind:'table',rows:[['Name, fixture','Value'],['A','1'],['B','2'],['C','3']],hasMore:true});
  assert.deepEqual(previewLocalArtifact(repo.snapshot(),catalog.entries.find(e=>e.reference.kind==='page')!.reference),{kind:'openOriginal'});
  assert.deepEqual(previewLocalArtifact(repo.snapshot(),catalog.entries.find(e=>e.reference.kind==='graphic')!.reference),{kind:'openOriginal'});
  assert.equal(raw,before); assert.equal(writes,beforeWrites);
  const reopened=new ConversationRepository(storage,()=>String(++sequence));await reopened.load();
  assert.deepEqual(localArtifactCatalog(reopened.snapshot()),catalog);
  await reopened.remove(id);
  assert.deepEqual(previewLocalArtifact(reopened.snapshot(),hit[0].reference),{kind:'missing'});
  assert.equal(localArtifactCatalog(reopened.snapshot()).entries.length,0);
});
function snapshot(reply:string,status:ChatTurn['status']='completed'):ConversationDocument {
  return {version:1,selectedId:'c',conversations:[{id:'c',title:'fixture',createdAt:1,updatedAt:2,profileId:'',mode:'chat',
    turns:[{id:'t',request:chart,reply,status,mode:'chat',modelLabel:'fixture',startedAt:1,endedAt:2,steps:[],notice:'',reasoning:html,attachments:['synthetic-file-ref']}] }]};
}
test('only complete explicit unindented fences, never other languages, requests, reasoning or attachments',()=>{
  const nested='\x60\x60\x60\x60text\n'+chart+'\n\x60\x60\x60\x60';
  const quoted=chart.split('\n').map(line=>'> '+line).join('\n');
  const indented=chart.split('\n').map(line=>'  '+line).join('\n');
  const unclosed=chart.slice(0,-3);
  const invalid=fence('html','<html><title>not closed');
  assert.equal(localArtifactCatalog(snapshot([nested,quoted,indented,invalid,unclosed].join('\n\n'))).entries.length,0);
  for (const status of ['running','stopped','failed','interrupted'] as const)
    assert.equal(localArtifactCatalog(snapshot(chart,status)).entries.length,0);
  assert.equal(localArtifactCatalog(snapshot('https://example.invalid/a.csv')).entries.length,0);
});
test('structured chart validates shape, bounds, finite values and distinct kinds',()=>{
  assert.equal(parseLocalChart('{"kind":"bar","data":[["A",1]],"extra":true}'),null);
  assert.equal(parseLocalChart('{"kind":"share","data":[["A",-1]]}'),null);
  assert.equal(parseLocalChart('{"kind":"share","data":[["A",0]]}'),null);
  assert.equal(parseLocalChart('{"kind":"number","data":[["A",1],["B",2]]}'),null);
  assert.equal(parseLocalChart('{"kind":"line","data":[["A",1e999]]}'),null);
  assert.equal(parseLocalChart('{"kind":"area","data":[["A","1"]]}'),null);
  assert.equal(parseLocalChart('{"kind":"chart","data":[["A",1]]}'),null);
  assert.equal(parseLocalChart('{"kind":"bar","data":[["A",1e16]]}'),null);
  assert.ok(parseLocalChart('{"kind":"number","data":[["A",1]]}'));
  assert.equal(parseLocalChart('['.repeat(7)+']'.repeat(7)),null);
});
test('catalog title/type search does not scan content, stale missing sources not fabricated',()=>{
  const doc=snapshot([chart,html].join('\n\n'));
  const catalog=localArtifactCatalog(doc);
  assert.equal(filterLocalArtifacts(catalog.entries,'Never evaluated',null).length,0);
  assert.equal(filterLocalArtifacts(catalog.entries,'local','page').length,1);
  assert.equal(filterLocalArtifacts(catalog.entries,'local','graphic').length,0);
  const entry=catalog.entries[0];
  assert.deepEqual(previewLocalArtifact(snapshot('ordinary reply'),entry.reference),{kind:'missing'});
});
test('large or ambiguous tables and bounded catalog are reported conservatively',()=>{
  assert.equal(localArtifactCatalog(snapshot(fence('csv','a,b\n1,2'))).entries.length,0);
  assert.equal(localArtifactCatalog(snapshot(fence('csv','"unclosed,b\n1,2\n'.repeat(10)))).entries.length,0);
  assert.deepEqual(localArtifactCatalog(snapshot('x'.repeat(32001))),{entries:[],complete:false});
  const doc=snapshot(fence('tsv','Title\tValue\nA\t1\nB\t2\nC\t3\nD\t4\nE\t5\nF\t6\nG\t7\nH\t8'));
  const row=localArtifactCatalog(doc).entries[0];
  assert.equal(row.reference.kind,'table');
  assert.deepEqual(previewLocalArtifact(doc,row.reference),{kind:'table',rows:[['Title','Value'],['A','1'],['B','2'],['C','3']],hasMore:true});
});

test('catalog caps entries without claiming completeness and keeps distinct references',()=>{
  const many = Array.from({length:10},()=>Array.from({length:250},()=>chart).join('\n')).map((reply,index)=>({...snapshot(reply).conversations[0].turns[0],id:'t'+index}));
  const doc=snapshot('');
  doc.conversations[0].turns=many;
  const result=localArtifactCatalog(doc);
  assert.equal(result.complete,false);
  assert.equal(result.entries.length,2000);
  assert.equal(new Set(result.entries.map(e=>e.id)).size,2000);
});

test('CSV quoted multiline cells and formula-like text remain inert plain data',()=>{
  const body='Label,Value\n"A\nB","=synthetic()"\nB,2\nC,3\nD,4\nE,5\nF,6\nG,7\nH,8';
  const doc=snapshot(fence('csv',body));
  const row=localArtifactCatalog(doc).entries[0];
  const preview=previewLocalArtifact(doc,row.reference);
  assert.deepEqual(preview,{kind:'table',rows:[['Label','Value'],['A\nB','=synthetic()'],['B','2'],['C','3']],hasMore:true});
});
