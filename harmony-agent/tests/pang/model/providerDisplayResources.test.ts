import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const reference=JSON.parse(readFileSync(new URL('./provider-display-resources.reference',import.meta.url),'utf8'));
test('provider display templates are exact equivalent old plural resources in all three supported locales',()=>{
  for(const locale of ['base','en_US','zh_Hant']){
    const previous=JSON.parse(readFileSync(new URL('../../../entry/src/main/resources/'+locale+'/element/plural.json',import.meta.url),'utf8')).plural;
    const next=JSON.parse(readFileSync(new URL('../../../entry/src/main/resources/'+locale+'/element/pang_common_provider_display_string.json',import.meta.url),'utf8')).string;
    const row=Object.fromEntries(next.map((v:{name:string;value:string})=>[v.name,v.value]));
    assert.deepEqual(Object.keys(row),['pang_common_provider_configured_count','pang_common_provider_model_count_one','pang_common_provider_model_count_other']);
    for(const name of Object.keys(row)){
      const provenance=reference.locales[locale][name];
      assert.equal(provenance.path,'harmony-agent/entry/src/main/resources/'+locale+'/element/plural.json');
      assert.match(provenance.blob,/^[a-f0-9]{40}$/);
      const singular=previous.find((v:{name:string})=>v.name===provenance.plural).value.find((v:{quantity:string})=>v.quantity===provenance.quantity).value;
      assert.equal(row[name],singular);assert.equal(row[name],provenance.value);
      assert.equal((String(row[name]).match(/%d/g)||[]).length,1);
    }
    const plural=previous.find((v:{name:string})=>v.name==='provider_configured_count').value;
    assert.ok(plural.every((v:{value:string})=>v.value===row.pang_common_provider_configured_count));
  }
});
