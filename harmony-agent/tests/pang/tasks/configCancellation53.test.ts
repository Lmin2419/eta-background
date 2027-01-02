// RuntimeConfigRepository.kt and WebToolsSettingsRepository.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {RuntimePreferencesRepository} from '../../../entry/src/main/ets/core/eta/runtimePreferences';
import {ToolSettingsStore} from '../../../entry/src/main/ets/core/pang/tools/toolSettings';

function data(){
  return {failure:undefined as Error|undefined,raw:'',writes:0,
    async read(){if(this.failure)throw this.failure;return this.raw;},
    async write(value:string){this.raw=value;this.writes++;}};
}
test('interrupted web configuration read propagates without overwriting active settings; writes require a successful reread',async()=>{
  const store=data(),repo=new ToolSettingsStore(store,{get:async()=>'',put:async()=>{},remove:async()=>{}},()=>'id');
  await repo.load();const before=repo.snapshot();
  const stop=store.failure=Error('CANCELLED');await assert.rejects(repo.load(),error=>error===stop);
  assert.equal(repo.loadFailed,true);
  const blocked=['web_search','web_fetch','browser_use','time_now','system_status','calendar_draft',
    'set_reminder','list_reminders','cancel_reminder','generate_image','memory_get','memory_write',
    'character_memory_get','character_memory_write','file_list','file_read','file_write','file_edit','file_search','file_delete'];
  assert.deepEqual(repo.snapshot(),{...before,disabled:blocked});
  await assert.rejects(repo.save(before),/NOT_LOADED/);assert.equal(store.writes,0);
  const ordinary=store.failure=Error('unavailable');await assert.rejects(repo.load(),error=>error===ordinary);
  assert.equal(repo.loadFailed,true);store.failure=undefined;await repo.load();
  assert.equal(repo.loadFailed,false);assert.equal(store.writes,0);
  assert.deepEqual(repo.snapshot(),before);
});
test('runtime preference cancellation keeps the original cause and clears the deferred read so a retry can run',async()=>{
  const store=data(),repo=new RuntimePreferencesRepository(store);
  const stop=store.failure=Error('CANCELLED');
  await assert.rejects(repo.load(),error=>error===stop);
  await assert.rejects(repo.update({}),error=>error===stop);assert.equal(store.writes,0);
  store.failure=undefined;store.raw='broken';
  await assert.rejects(repo.load(),/运行偏好损坏/);assert.equal(store.writes,0);
  store.raw='';await repo.load();await repo.update({});assert.equal(store.writes,1);
});
