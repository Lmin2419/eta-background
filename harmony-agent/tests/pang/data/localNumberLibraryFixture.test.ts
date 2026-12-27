import test from 'node:test';
import assert from 'node:assert/strict';
import { createLocalLibraryFixture,createNumberLibraryFixture } from '../../../entry/src/main/ets/pages/PangLocalLibraryFixture';
import { localArtifactCatalog } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { localChartView } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactPreview';
import { resolveLibrarySelection } from '../../../entry/src/main/ets/core/pang/data/localLibraryGallery';
test('number scene is a separate single local artifact, preserving the original five-item fixture',async()=>{
  const normal=await createLocalLibraryFixture(),number=await createNumberLibraryFixture();
  assert.notEqual(normal.store,number.store);assert.equal(localArtifactCatalog(normal.repository.snapshot()).entries.length,5);
  const doc=number.repository.snapshot(),catalog=localArtifactCatalog(doc);
  assert.equal(catalog.entries.length,1);const entry=catalog.entries[0];
  assert.equal(entry.id,'["number-own-1","number-run",0,"chart"]');assert.equal(entry.title,'Gallery number chart');
  const selected=resolveLibrarySelection(doc,entry)!;assert.equal(selected.preview.kind,'chart');
  if(selected.preview.kind!=='chart')throw Error('missing number chart');
  const view=localChartView(selected.preview.chart);
  assert.deepEqual(view,{kind:'number',marks:[{label:'Exact number label',value:'999999999999999',negative:false,magnitudePercent:100}],omitted:0,bar:false});
  assert.equal(localArtifactCatalog(normal.repository.snapshot()).entries.length,5);
});
