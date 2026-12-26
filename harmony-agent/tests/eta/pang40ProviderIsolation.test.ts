import test from 'node:test';
import assert from 'node:assert/strict';
import { ProfileRepository } from '../../entry/src/main/ets/core/profiles';

class Storage { raw = ''; fail = false; async read() { return this.raw; } async write(value:string) { if(this.fail)throw Error('fixture storage failure'); this.raw=value; } }
async function fixture() {
  let seq=0;const metadata=new Storage(),secure=new Map<string,string>(),removed:string[]=[];
  const repo=new ProfileRepository(metadata,{async put(ref,value){secure.set(ref,value);},async get(ref){return secure.get(ref)||'';},async remove(ref){removed.push(ref);secure.delete(ref);}},()=> 'fake-' + ++seq);
  await repo.load();await repo.ensureBuiltInsMerged();
  const original=repo.document.profiles[0];
  assert.ok(original.isBuiltIn);
  return {repo,metadata,secure,removed,original};
}
test('reset to a different built-in address drops its old secure key only after durable metadata commit', async()=>{
  const f=await fixture();
  const saved=await f.repo.save({...f.original,baseUrl:'https://alternate.invalid/v1'},'synthetic-key',true);
  const ref=saved.secretRef!;
  assert.equal(await f.repo.key(saved),'synthetic-key');
  assert.ok(!f.metadata.raw.includes('synthetic-key'));
  f.metadata.fail=true;
  await assert.rejects(f.repo.resetBuiltIn(saved.id),/fixture storage failure/);
  assert.equal(f.repo.document.profiles[0].baseUrl,saved.baseUrl);
  assert.equal(await f.repo.key(f.repo.document.profiles[0]),'synthetic-key');
  assert.equal(f.secure.get(ref),'synthetic-key');
  assert.deepEqual(f.removed,[]);
  f.metadata.fail=false;
  const reset=await f.repo.resetBuiltIn(saved.id);
  assert.equal(reset.id,saved.id);
  assert.equal(reset.baseUrl,f.original.baseUrl);
  assert.equal(reset.secretRef,undefined);
  assert.equal(reset.hasApiKey,false);
  assert.equal(await f.repo.key(reset),'');
  assert.equal(f.secure.has(ref),false);
  assert.deepEqual(f.removed,[ref]);
  const raw=JSON.parse(f.metadata.raw);
  assert.equal(raw.profiles[0].secretRef,undefined);
  assert.equal(raw.selectedId,saved.id);
});
test('reset never rebinds an unsaved session-only key to a different built-in endpoint', async()=>{
  const f=await fixture();
  const saved=await f.repo.save({...f.original,baseUrl:'https://alternate.invalid/v1'},'synthetic-session-key',false);
  assert.equal(saved.secretRef,undefined);
  assert.equal(await f.repo.key(saved),'synthetic-session-key');
  const reset=await f.repo.resetBuiltIn(saved.id);
  assert.equal(reset.baseUrl,f.original.baseUrl);
  assert.equal(reset.hasApiKey,false);
  assert.equal(await f.repo.key(reset),'');
  assert.ok(!f.metadata.raw.includes('synthetic-session-key'));
  assert.equal(f.secure.size,0);
});
test('reset at the existing exact address keeps same-address session-only credentials', async()=>{
  const f=await fixture();
  const saved=await f.repo.save({...f.original,name:'Synthetic name'},'synthetic-session-key',false);
  assert.equal(saved.baseUrl,f.original.baseUrl);
  const reset=await f.repo.resetBuiltIn(saved.id);
  assert.equal(reset.baseUrl,f.original.baseUrl);
  assert.equal(await f.repo.key(reset),'synthetic-session-key');
  assert.equal(reset.hasApiKey,true);
  assert.ok(!f.metadata.raw.includes('synthetic-session-key'));
});
