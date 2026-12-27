import test from 'node:test';
import assert from 'node:assert/strict';
import type { ModelProfile } from '../../../entry/src/main/ets/core/profiles';
import { providerCustomHost,providerVisibleRowKey,providerVisibleListKey } from '../../../entry/src/main/ets/core/pang/model/providerListDisplay';
const profile=(id:string,baseUrl:string,extra:Partial<ModelProfile>={}):ModelProfile=>({
  id,name:'Fixture '+id,baseUrl,model:'fixture',screenshots:false,allowInsecureHttp:false,isEnabled:false,...extra
});
test('common list only displays the custom host, never built-in address, path, credentials or query',()=>{
  assert.equal(providerCustomHost(profile('a','https://Example.invalid:8443/v1?fixture=private#part')),'example.invalid');
  assert.equal(providerCustomHost(profile('b','https://[2001:db8::1]:443/v1')),'[2001:db8::1]');
  assert.equal(providerCustomHost(profile('c','https://example.invalid/v1',{isBuiltIn:true})),'');
  for(const raw of ['https://fixture-user:fixture-key@example.invalid/v1','https://fixture-user@example.invalid','https://example.invalid@other.invalid','file:///fixture','https://','https://example.invalid:invalid/v1','https://example.invalid\\other.invalid/v1']){
    assert.equal(providerCustomHost(profile('d',raw)),'');
  }
});
test('common section identity changes on ordered membership, same-ID displayed change and selection',()=>{
  const a=profile('fixture-a','https://one.invalid/v1'), b=profile('fixture-b','https://two.invalid/v1');
  const list=(rows:ModelProfile[],selected='fixture-a',searching=false)=>providerVisibleListKey(rows,selected,searching);
  assert.notEqual(list([a,b]),list([a]));assert.notEqual(list([a,b]),list([b,a]));
  assert.notEqual(list([a]),list([]));assert.notEqual(list([]),list([],'fixture-a',true));
  assert.notEqual(list([a,b]),list([a,b],'fixture-b'));
  for(const change of [{name:'Fixture renamed'},{baseUrl:'https://other.invalid/v1'},{models:['new']},{protocol:'anthropic' as const},{isBuiltIn:true},{isEnabled:true}]){
    assert.notEqual(providerVisibleRowKey(a,'fixture-a'),providerVisibleRowKey({...a,...change},'fixture-a'));
    assert.notEqual(list([a,b]),list([{...a,...change},b]));
  }
  // A built-in brand change can alter the rendered brand without publishing an address.
  const branded=profile('built-in-fixture','https://api.openai.com/v1',{isBuiltIn:true});
  assert.notEqual(providerVisibleRowKey(branded,''),providerVisibleRowKey({...branded,baseUrl:'https://api.deepseek.com/v1'},''));
});
test('common row and group identity do not include hidden address fields, secrets, or other profile data',()=>{
  const a=profile('fixture-a','https://one.invalid/v1',{models:['first']});
  const hidden={...a,baseUrl:'https://one.invalid:443/private-fixture?q=fixture-token#fragment',secretRef:'model-key-fixture',extraHeaders:{'X-Fake':'fixture-key'},models:['other'],systemPrompt:'hidden-fixture'};
  const row=providerVisibleRowKey(hidden,'fixture-a');
  const list=providerVisibleListKey([hidden],'fixture-a',false);
  assert.equal(row,providerVisibleRowKey(a,'fixture-a'));
  assert.equal(list,providerVisibleListKey([a],'fixture-a',false));
  for(const text of ['https:','private-fixture','fixture-token','fragment','model-key-fixture','fixture-key','hidden-fixture','other']){
    assert.equal(row.includes(text),false);assert.equal(list.includes(text),false);
  }
});
