// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/CommunityCatalogStore.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { CATALOG_JSON_BYTES, CatalogFailure, catalogNetworkFailure, CommunityCatalogPort,
  CommunityCatalogRepository, CommunityCatalogStore } from '../../../entry/src/main/ets/core/eta/communityCatalog';

const data=JSON.stringify({demo:{name:'Sample',npm:'@ai-sdk/openai-compatible',api:'https://example.org/v1',
  models:{id:{name:'One',tool_call:true,limit:{context:128000},modalities:{input:['text'],output:['text']}}}}});
function port():CommunityCatalogPort{
  return {async readCache(){return null;},async readSnapshot(){return data;},async fetch(){return data;},
    async writeCache(){},cancel(){}};
}
test('Catalog failures distinguish server, transport, format and cache errors without logging raw content',async()=>{
  const p=port(),reports:string[]=[];
  const store=new CommunityCatalogStore(new CommunityCatalogRepository(p,()=>1,(stage,detail)=>reports.push(stage+' '+detail)),
    async()=>'ok',()=>{});
  p.readSnapshot=async()=>'{';
  await store.ensureLoaded();
  assert.equal(store.state.loadFailure,'format');
  p.fetch=async()=>{throw new CatalogFailure('http',503);};
  await store.refresh();
  assert.equal(store.state.failureKind,'http');
  assert.equal(store.state.httpStatus,503);
  for(const [code,kind] of [[2300028,'timeout'],[2300006,'host'],[2300035,'ssl'],[2300063,'size'],[2300056,'io'],[27,'generic']] as const){
    p.fetch=async()=>{throw catalogNetworkFailure(code);};
    await store.refresh();
    assert.equal(store.state.failureKind,kind);
  }
  p.fetch=async()=>'not a document';
  await store.refresh();assert.equal(store.state.failureKind,'format');
  p.fetch=async()=>data;
  p.writeCache=async()=>{throw new Error('private sandbox path');};
  await store.refresh();assert.equal(store.state.failureKind,'io');
  assert.equal(store.state.catalog,null);
  assert.ok(reports.includes('catalog.online.fetch http 503'));
  assert.doesNotMatch(reports.join(' '),/sandbox|not a document/);
  p.writeCache=async()=>{};
  await store.refresh();assert.equal(store.state.loadError,false);
  assert.equal(store.state.failureKind,undefined);
  assert.equal(store.snapshot().info?.source,'online');
});
test('Catalog enforces Android byte budget before parsing cache, snapshot and online response',async()=>{
  const p=port(),repo=new CommunityCatalogRepository(p);
  const large='汉'.repeat(Math.ceil(CATALOG_JSON_BYTES/3));
  p.readCache=async()=>({raw:large,fetchedAt:123});
  assert.equal((await repo.loadLocal()).source,'snapshot');
  p.readSnapshot=async()=>large;
  await assert.rejects(repo.loadLocal(),{kind:'size'});
  p.fetch=async()=>large;
  await assert.rejects(repo.refresh(),{kind:'size'});
  p.fetch=async()=>data.padEnd(CATALOG_JSON_BYTES);
  assert.equal((await repo.refresh()).providers[0].id,'demo');
});
test('A late local result cannot hide an online refresh and overlapping opens share the local read',async()=>{
  const p=port();let reads=0,release:(raw:string)=>void=()=>{};
  p.readSnapshot=()=>new Promise<string>(resolve=>{reads++;release=resolve;});
  const store=new CommunityCatalogStore(new CommunityCatalogRepository(p),async()=>'ok',()=>{});
  const pending=[store.ensureLoaded(),store.ensureLoaded()];
  await store.refresh();release(data);await Promise.all(pending);
  assert.equal(reads,1);assert.equal(store.snapshot().info?.source,'online');
  store.search('chat');assert.equal(store.providers()[0].id,'demo');
});
test('Expired, duplicate, failed and retried imports cannot accidentally add two providers',async()=>{
  const p=port();let saves=0,reject:(reason:Error)=>void=()=>{};
  const store=new CommunityCatalogStore(new CommunityCatalogRepository(p),async()=>{
    if(++saves===1)return new Promise<string>((_,fail)=>{reject=fail;});
    return 'created';
  },()=>{});
  await store.ensureLoaded();store.choose('demo');store.toggle('unknown');
  assert.equal(await store.importProvider(),null);assert.equal(store.state.importIssue,'expired');
  store.clear();store.selectVisible();
  const pending=store.importProvider();
  assert.equal(await store.importProvider(),null);assert.equal(store.state.importIssue,'busy');
  assert.equal(saves,1);reject(Error('retry'));
  assert.equal(await pending,null);assert.equal(store.state.importIssue,'write');
  assert.deepEqual(store.state.selectedIds,['id']);
  assert.equal(await store.importProvider(),'created');assert.equal(store.state.importIssue,undefined);
  assert.equal(saves,2);
});
test('Leaving a catalog and opening it again starts with no query or active provider',async()=>{
  const store=new CommunityCatalogStore(new CommunityCatalogRepository(port()),async()=>'ok',()=>{});
  await store.openCatalog();
  store.search('Sample');store.choose('demo');store.searchModels('One');store.toggle('id');
  assert.equal(store.state.query,'Sample');
  await store.openCatalog();
  assert.equal(store.state.query,'Sample');assert.deepEqual(store.state.selectedIds,['id']);
  store.beginVisit();
  await store.openCatalog();
  assert.equal(store.state.query,'');assert.equal(store.state.modelQuery,'');
  assert.equal(store.state.selection,null);assert.deepEqual(store.state.selectedIds,[]);
  assert.equal(store.providers()[0].id,'demo');
});
test('Completion of an old import must not redirect a new visit to the same provider',async()=>{
  let finish:(id:string)=>void=()=>{};let saves=0;
  const store=new CommunityCatalogStore(new CommunityCatalogRepository(port()),async()=>{
    saves++;
    return new Promise<string>(resolve=>{finish=resolve;});
  },()=>{});
  await store.ensureLoaded();store.choose('demo');store.toggle('id');
  const pending=store.importProvider();
  store.choose('demo');store.searchModels('again');
  finish('saved');
  assert.equal(await pending,null);assert.equal(saves,1);
  assert.equal(store.state.modelQuery,'again');assert.deepEqual(store.state.selectedIds,[]);
  assert.equal(store.state.importing,false);assert.equal(store.state.importError,'');
});
