import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../entry/src/main/ets/core/conversations';
import { localArtifactCatalog, previewLocalArtifact, parseLocalChart } from '../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { localChartView, canPreviewLocalArtifact, previewChartMarkKey,previewTableRowKey,previewTableCellKey } from '../../entry/src/main/ets/core/eta/presentation/localArtifactPreview';

test('signed bar preview preserves source values and scales against entire source domain',()=>{
  const data:[string,number][]=[['Loss',-25],['Zero',0],['Gain',50],...Array.from({length:13},(_,i):[string,number]=>['Sample '+i,1]),['Last',100]];
  const chart=parseLocalChart(JSON.stringify({kind:'bar',title:'Fixture',data}));
  assert.ok(chart);
  const view=localChartView(chart);
  assert.equal(view.bar,true);
  assert.equal(view.omitted,1);
  assert.equal(view.marks.length,16);
  assert.deepEqual(view.marks.slice(0,3),[
    {label:'Loss',value:'-25',negative:true,magnitudePercent:25},
    {label:'Zero',value:'0',negative:false,magnitudePercent:0},
    {label:'Gain',value:'50',negative:false,magnitudePercent:50}
  ]);
  const zero=parseLocalChart('{"kind":"bar","data":[["No change",0]]}')!;
  assert.equal(localChartView(zero).marks[0].magnitudePercent,0);
});

test('non-bar charts list data without substitute chart geometry; number remains one exact value',()=>{
  for(const kind of ['line','area','share','number']){
    const chart=parseLocalChart(JSON.stringify({kind,data:[['<script>inert</script>',0.00001]]}));
    assert.ok(chart);
    const view=localChartView(chart);
    assert.equal(view.bar,false);
    assert.equal(view.kind,kind);
    assert.equal(view.marks[0].value,'0.00001');
    assert.equal(view.marks[0].label,'<script>inert</script>');
  }
});

test('explicit local preview resolves current completed repository item, no write or executable page projection',async()=>{
  let raw=''; let writes=0; let n=0;
  const repo=new ConversationRepository({read:async()=>raw,write:async(value:string)=>{raw=value;writes++;}},()=>String(++n));
  await repo.load();
  const id=await repo.create();
  const turn=await repo.begin(id,'fixture','fixture','','chat');
  const reply='\x60\x60\x60chart\n{"kind":"number","data":[["Count",42]]}\n\x60\x60\x60\n\n\x60\x60\x60html\n<html><script>inert</script></html>\n\x60\x60\x60';
  await repo.progress(id,turn.turnId,reply);
  assert.equal(localArtifactCatalog(repo.snapshot()).entries.length,0);
  await repo.finish(id,turn.turnId,'completed',reply);
  const before=writes;
  const entries=localArtifactCatalog(repo.snapshot()).entries;
  const chart=previewLocalArtifact(repo.snapshot(),entries.find(entry=>entry.reference.kind==='chart')!.reference);
  const page=previewLocalArtifact(repo.snapshot(),entries.find(entry=>entry.reference.kind==='page')!.reference);
  assert.equal(canPreviewLocalArtifact(chart),true);
  assert.equal(canPreviewLocalArtifact(page),false);
  assert.equal(writes,before);
  const reference=entries[0].reference;
  await repo.remove(id);
  assert.equal(canPreviewLocalArtifact(previewLocalArtifact(repo.snapshot(),reference)),false);
});

test('same-index stateless mark and table render keys follow the actual displayed content', ()=>{
  const a=localChartView(parseLocalChart('{"kind":"bar","data":[["A",2],["B",4]]}')!);
  const b=localChartView(parseLocalChart('{"kind":"bar","data":[["A",2],["B",8]]}')!);
  // A remains the same value while the source domain changes its bar length.
  assert.equal(a.marks[0].value,b.marks[0].value);
  assert.notEqual(previewChartMarkKey(a,a.marks[0],0),previewChartMarkKey(b,b.marks[0],0));
  assert.equal(previewChartMarkKey(a,a.marks[0],0),previewChartMarkKey({...a},{...a.marks[0]},0));
  assert.notEqual(previewChartMarkKey(a,a.marks[0],0),previewChartMarkKey({...a,bar:false,kind:'number'},a.marks[0],0));
  assert.notEqual(previewChartMarkKey(a,a.marks[0],0),previewChartMarkKey(a,{...a.marks[0],label:'changed'},0));
  assert.notEqual(previewTableRowKey(['one','two'],0),previewTableRowKey(['one','three'],0));
  assert.notEqual(previewTableCellKey('two',1),previewTableCellKey('three',1));
  assert.notEqual(previewTableRowKey(['one','two'],0),previewTableRowKey(['one','two'],1));
  assert.equal(previewTableRowKey(['one','two'],0),previewTableRowKey(['one','two'],0));
});
