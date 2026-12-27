import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { previewController } from '../entry/src/main/ets/core/foundation/previewFixture';
import { moveProviderOrder } from '../entry/src/main/ets/core/pang/model/providerList';

test('existing preview fixture can create a second provider and save an explicit full stable-ID order',async()=>{
  const controller=previewController();
  await controller.initialize();
  assert.equal(controller.snapshot().providers.length,1);
  await controller.openProvider();
  controller.editor.text('name','Order Fixture');
  controller.editor.text('baseUrl','https://order.example/v1');
  await controller.saveProvider();
  assert.equal(controller.snapshot().editor.error,'');
  controller.back();
  const before=controller.snapshot();
  assert.deepEqual(before.providers.map(p=>p.name),['示例模型服务','Order Fixture']);
  const expected=before.providers.map(p=>p.id);
  assert.equal(await controller.reorderProviders(expected.slice().reverse(),expected),true);
  assert.deepEqual(controller.snapshot().providers.map(p=>p.name),['Order Fixture','示例模型服务']);
  assert.equal(controller.snapshot().selectedProviderId,before.selectedProviderId);
  controller.searchProviders('Order');
  const filtered=controller.snapshot().providers.map(p=>p.id);
  assert.equal(filtered.length,1);
  assert.equal(await controller.reorderProviders(filtered,filtered),false);
  controller.searchProviders('');
  assert.deepEqual(controller.snapshot().providers.map(p=>p.id),expected.slice().reverse());
});

test('provider-order view preserves normal list and sends full expected-order CAS without optimistic mutation',()=>{
  const path=new URL('../entry/src/main/ets/ui/pang/model/ModelProviderListScreen.ets',import.meta.url);
  const source=readFileSync(path,'utf8');
  assert.match(source,/state\.providerSearch\.trim\(\)/);
  assert.match(source,/state\.chat\.active/);
  assert.match(source,/paneGroups\.some\(group=>group\.items\.some\(item=>item\.isActiveRun\)\)/);
  assert.match(source,/expected=this\.state\.providers\.map\(p=>p\.id\)/);
  assert.match(source,/next=moveProviderOrder\(expected,from,from\+direction\)/);
  const expected=['a','b','c'];const next=moveProviderOrder(expected,1,0);
  assert.deepEqual(next,['b','a','c']);assert.deepEqual(expected,['a','b','c']);assert.notEqual(next,expected);
  assert.match(source,/reorderProviders\(next,expected\)/);
  assert.doesNotMatch(source,/state\.providers\s*=|state\.providers\.sort\(/);
  assert.match(source,/orderFailed=!\(await this\.controller\.reorderProviders/);
  assert.match(source,/this\.select\(p\)/);
  assert.match(source,/this\.remove\(p\)/);
});
