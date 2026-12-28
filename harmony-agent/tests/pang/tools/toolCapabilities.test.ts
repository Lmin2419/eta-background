import test from 'node:test';
import assert from 'node:assert/strict';
import {projectToolSections} from '../../../entry/src/main/ets/core/pang/tools/toolCapabilities';
import {ToolSettingsStore} from '../../../entry/src/main/ets/core/pang/tools/toolSettings';
import {productTools} from '../../../entry/src/main/ets/core/foundation/productTools';
import {chatToolNames} from '../../../entry/src/main/ets/core/foundation/chatTools';
import {tool} from '../../../entry/src/main/ets/core/model';
import {RunControl} from '../../../entry/src/main/ets/core/types';

test('device and all projections retain the Android section order and count real cards once',()=>{
  const device={reminders:true,images:true,memory:true,roles:true,workspace:true};
  const sections=projectToolSections(device,false);
  assert.deepEqual(sections.map(s=>[s.general,s.count,s.groups.map(g=>g.id)]),[
    [true,4,['web','app']],[false,16,['device_direct','file_vision','memory','terminal']]
  ]);
  assert.deepEqual(projectToolSections(device,true),sections);
  const entries=sections.flatMap(s=>s.groups.flatMap(g=>g.entries.map(e=>e.name)));
  assert.equal(new Set(entries).size,20);
  assert.deepEqual(entries,['web_search','web_fetch','browser_use','time_now','system_status','calendar_draft',
    'set_reminder','list_reminders','cancel_reminder','generate_image','memory_get','memory_write','character_memory_get',
    'character_memory_write','file_list','file_read','file_write','file_edit','file_search','file_delete']);
  for(let flags=0;flags<32;flags++){
    const device={reminders:!!(flags&1),images:!!(flags&2),memory:!!(flags&4),roles:!!(flags&8),workspace:!!(flags&16)};
    const current=projectToolSections(device,false),all=projectToolSections(device,true);
    const visible=all.flatMap(s=>s.groups.flatMap(g=>g.entries.filter(e=>e.available)));
    assert.deepEqual(current.flatMap(s=>s.groups.flatMap(g=>g.entries)),visible);
    assert.ok(current.every(s=>s.groups.every(g=>g.entries.length>0)&&s.groups.reduce((n,g)=>n+g.entries.length,0)===s.count));
    assert.deepEqual(all.map(s=>s.count),[4,16]);
    assert.equal(visible.length,6+Number(device.reminders)*3+Number(device.images)+Number(device.memory)*2+
      Number(device.roles&&device.memory)*2+Number(device.workspace)*6);
  }
});
test('reopening disabled image and browser cards excludes all operations, including batch, from dispatch and definitions',async()=>{
  const names=['browser_open','browser_snapshot','browser_read','browser_input','browser_click','browser_readable',
    'browser_scroll','browser_batch','generate_image'];
  let raw='',calls=0;
  const repo=()=>new ToolSettingsStore({read:async()=>raw,write:async value=>{raw=value;}},
    {put:async()=>{},get:async()=>'',remove:async()=>{}},()=> 'fixture');
  const create=async()=>{
    const reopened=repo();await reopened.load();
    return productTools({post:async()=>'',cancel(){}},
      {foreground:()=>true,calendar:async()=>1,status:async()=>'',contact:async()=>'',location:async()=>''},
      {list:async()=>[],read:async()=>'',write:async()=>{},remove:async()=>{}},async()=>true,
      [{definitions:[...names,'skills_list'].map(name=>tool(name,name,{},[])),
        device:{execute:async()=>{calls++;return {ok:true};},invalidate(){}}}],reopened.runtime());
  };
  const settings=repo(),config=settings.snapshot();
  config.disabled=['browser_use','generate_image'];await settings.save(config);
  const off=await create();
  for(const name of names){
    assert.ok(!chatToolNames(off.definitions).includes(name));
    assert.equal((await off.device.execute(name,{},new RunControl())).code,'UNKNOWN_TOOL');
  }
  assert.equal(calls,0);
  assert.ok(chatToolNames(off.definitions).includes('skills_list'));
  assert.ok(chatToolNames(off.definitions).includes('web_fetch'));
  config.disabled=[];await settings.save(config);
  const on=await create();
  for(const name of names){
    assert.ok(chatToolNames(on.definitions).includes(name));
    assert.equal((await on.device.execute(name,{},new RunControl())).ok,true);
  }
  assert.equal(calls,names.length);
});
