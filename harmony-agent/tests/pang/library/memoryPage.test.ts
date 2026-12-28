import test from 'node:test';import assert from 'node:assert/strict';import {createHash} from 'node:crypto';
import {AgentMemoryRepository,MemoryStorage,MAX_MEMORY_BYTES} from '../../../entry/src/main/ets/core/eta/memory/agentMemoryRepository';
import {AgentMemoryUiStore} from '../../../entry/src/main/ets/core/eta/memory/agentMemoryStore';
import {memoryDoneAction,memoryDoneSaved} from '../../../entry/src/main/ets/core/pang/library/memoryPage';
class Store implements MemoryStorage{raw='';fail=false;async read(){return this.raw;}async write(v:string){if(this.fail)throw Error('synthetic failure');this.raw=v;}}
const digest=async(s:string)=>createHash('sha256').update(s).digest('hex');
function fixture(){const data=new Store(),setting=new Store(),repo=new AgentMemoryRepository(data,digest,setting),ui=new AgentMemoryUiStore(repo,()=>{});return {data,repo,ui};}
test('Android Done clean edit previews without writing; dirty saves before preview and rereads exact text',async()=>{
 const f=fixture();assert.equal(memoryDoneAction(f.ui.snapshot()),'blocked');await f.ui.refresh(null);assert.equal(memoryDoneAction(f.ui.snapshot()),'preview');assert.equal(f.data.raw,'');
 f.ui.draft('Synthetic Mixed CASE');assert.equal(memoryDoneAction(f.ui.snapshot()),'save');await f.ui.save();assert.equal(memoryDoneSaved(f.ui.snapshot()),true);f.ui.mode('preview');assert.equal(memoryDoneAction(f.ui.snapshot()),'blocked');await f.ui.refresh(null);assert.equal(f.ui.snapshot().draft,'Synthetic Mixed CASE');assert.equal(f.ui.snapshot().mode,'preview');
});
test('Done never previews failed save, over-limit copy or a concurrent newer draft',async()=>{
 const f=fixture();await f.repo.replaceAll('original');await f.ui.refresh(null);f.ui.mode('edit');f.ui.draft('a'.repeat(MAX_MEMORY_BYTES+1));assert.equal(memoryDoneAction(f.ui.snapshot()),'blocked');assert.equal(f.data.raw,'original');
 f.ui.draft('new draft');f.data.fail=true;assert.equal(memoryDoneAction(f.ui.snapshot()),'save');await f.ui.save();assert.equal(memoryDoneSaved(f.ui.snapshot()),false);assert.equal(f.ui.snapshot().mode,'edit');assert.equal(f.data.raw,'original');
 f.data.fail=false;await f.ui.save();f.ui.draft('later edit');assert.equal(memoryDoneSaved(f.ui.snapshot()),false);assert.equal(memoryDoneAction(f.ui.snapshot()),'save');
});
test('Done does not replace discard, clear or existing local persistence paths',async()=>{
 const f=fixture();await f.repo.replaceAll('safe local');await f.ui.refresh(null);f.ui.mode('edit');f.ui.draft('discard me');f.ui.discard();assert.equal(f.ui.snapshot().draft,'safe local');assert.equal(memoryDoneAction(f.ui.snapshot()),'preview');assert.equal(f.data.raw,'safe local');
 // Caller only reaches clear after explicit actual confirmation; no Done or mode switch calls it.
 await f.ui.clear();assert.equal(f.data.raw,'');assert.equal(memoryDoneSaved(f.ui.snapshot()),false);assert.equal(f.ui.snapshot().notice,'cleared');
});
test('a memory that cannot be read tells local diagnostics why, without its content',async()=>{
 const seen:string[]=[],broken=async():Promise<string>=>{throw Object.assign(Error('Parameter error.'),{code:401});};
 const data=new Store();data.raw='PRIVATE NOTE';
 const ui=new AgentMemoryUiStore(new AgentMemoryRepository(data,broken,new Store()),()=>{},(stage,detail)=>seen.push(stage+'：'+detail));
 await ui.refresh(null);assert.equal(ui.snapshot().notice,'load_failed');assert.deepEqual(seen,['读取记忆失败：401 Parameter error.']);
});
