// Ported from ui/pages/providers/CommunityCatalogScreens.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseCommunityCatalog } from '../../../entry/src/main/ets/core/eta/communityCatalog';
import { catalogRows53,catalogKey53 } from '../../../entry/src/main/ets/core/pang/model/catalogRows53';

test('filtering retains model cards that move while refreshing their corners and changed labels',()=>{
  const file='entry/src/main/resources/rawfile/catalog/models-dev-api.json';
  const catalog=parseCommunityCatalog(readFileSync(file,'utf8'),'snapshot');
  const models=catalog.providers.find(provider=>provider.name==='302.AI')!.models;
  const all=catalogRows53(models);
  const filtered=catalogRows53(models.filter(model=>model.modelId.toLowerCase().includes('deepseek')));
  assert.ok(filtered.length>2&&filtered.length<all.length);
  for(const [index,row] of filtered.entries()){
    const original=all.find(item=>item.model.modelId===row.model.modelId)!;
    assert.equal(row.first,index===0);
    assert.equal(row.last,index===filtered.length-1);
    assert.equal(catalogKey53(row)===catalogKey53(original),row.first===original.first&&row.last===original.last);
    assert.notEqual(catalogKey53(row),catalogKey53({...row,model:{...row.model,displayName:'updated label'}}));
  }
  const only=catalogRows53([models[1]])[0];
  assert.ok(only.first&&only.last);
  assert.notEqual(catalogKey53(only),catalogKey53(all[1]));
  assert.deepEqual(catalogRows53([]),[]);
});
