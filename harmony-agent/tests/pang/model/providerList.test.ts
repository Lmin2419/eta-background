import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import type { ModelProfile } from '../../../entry/src/main/ets/core/profiles';
import { moveProviderOrder, providerCustomHost, providerSections, providerDragTarget, providerMembershipKey } from '../../../entry/src/main/ets/core/pang/model/providerList';

const profile = (id: string, isEnabled = true): ModelProfile => ({
  id, name: id, baseUrl: 'https://example.invalid/v1', model: '',
  screenshots: false, allowInsecureHttp: false, protocol: 'chat_completions', isEnabled
});
test('enabled and collapsed disabled groups retain exact original order; searching reveals disabled matches', () => {
  const profiles = [profile('one', false), profile('two'), {...profile('three',false), protocol:'anthropic' as const}, profile('four')];
  const initial = providerSections(profiles, '', false);
  assert.deepEqual(initial.enabled.map(p=>p.id),['two','four']);
  assert.deepEqual(initial.disabled.map(p=>p.id),['one','three']);
  assert.equal(initial.disabledExpanded,false);
  const searched=providerSections(profiles,' Messages ',false);
  assert.deepEqual(searched.enabled,[]);
  assert.deepEqual(searched.disabled.map(p=>p.id),['three']);
  assert.equal(searched.disabledExpanded,true);
  assert.equal(providerSections(profiles,'',true).disabledExpanded,true);
  assert.equal(providerSections(profiles,'unknown',false).disabled.length,0);
});
test('fixed Android moveListItem contract: stable unchanged list, move both directions, invalid and duplicate fail closed',() => {
  const order=['a','b','c','d'];
  assert.deepEqual(moveProviderOrder(order,0,2),['b','c','a','d']);
  assert.deepEqual(moveProviderOrder(order,3,1),['a','d','b','c']);
  for(const [from,to] of [[0,0],[-1,1],[0,4],[0,1.5]]) assert.deepEqual(moveProviderOrder(order,from,to),order);
  assert.deepEqual(moveProviderOrder(['a','a'],0,1),['a','a']);
  assert.deepEqual(order,['a','b','c','d']);
});
test('provider list only exposes custom hostname, not full address, built-in hostname or credential fields',() => {
  assert.equal(providerCustomHost({...profile('custom'),baseUrl:'https://example.invalid:4201/v1?fake-secret=1#private'}),'example.invalid');
  assert.equal(providerCustomHost({...profile('builtin'),isBuiltIn:true}),'');
  assert.equal(providerCustomHost({...profile('malformed'),baseUrl:'not a URL'}),'');
  assert.equal(providerCustomHost({...profile('other'),baseUrl:'ftp://example.invalid'}),'');
});
test('three locale reference resources exactly match fixed source manifest',()=>{
  const manifest=JSON.parse(readFileSync(new URL('./provider-list-resources.reference',import.meta.url),'utf8'));
  assert.equal(manifest.reference,'bc97071646536047e93e2c1f2ca8a19f68e89816');
  for(const locale of ['base','en_US','zh_Hant']){
    const resources=JSON.parse(readFileSync(new URL('../../../entry/src/main/resources/'+locale+'/element/pang_model_reference_string.json',import.meta.url),'utf8'));
    const expected=manifest.locales[locale];
    assert.deepEqual(Object.fromEntries(resources.string.map((entry:{name:string,value:string})=>[entry.name,entry.value])),Object.fromEntries(Object.entries(expected).map(([k,v])=>[k,(v as {value:string}).value])));
    assert.ok(Object.values(expected).every(v=>/^[a-f0-9]{40}$/.test((v as {blob:string}).blob)));
  }
});

test('drag crosses adjacent midpoint only and rejects unavailable geometry',()=>{
  assert.equal(providerDragTarget([60,80,100],0,40),0);
  assert.equal(providerDragTarget([60,80,100],0,41),1);
  assert.equal(providerDragTarget([60,80,100],0,131),2);
  assert.equal(providerDragTarget([60,80,100],2,-41),1);
  assert.equal(providerDragTarget([60,0,100],0,100),0);
});

test('enabled section identity changes exactly when ordered visible member IDs change',()=>{
  const a=profile('a'),b=profile('b'),c=profile('c');
  const original=providerMembershipKey([a,b,c]);
  assert.notEqual(providerMembershipKey([a,c]),original);
  assert.notEqual(providerMembershipKey([a,c,b]),original);
  assert.notEqual(providerMembershipKey([a,b,profile('replacement')]),original);
  assert.equal(providerMembershipKey([{...a,name:'not-in-key',baseUrl:'https://private.invalid/?fake=secret'},b,c]),original);
  assert.equal(original,'providers-enabled:["a","b","c"]');
});
