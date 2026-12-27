// Android AgentMemoryToolCatalog and CharacterMemoryTools behavior at bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { AgentMemoryRepository } from '../../../entry/src/main/ets/core/eta/memory/agentMemoryRepository';
import { memoryTools,prepareMemory } from '../../../entry/src/main/ets/core/eta/memory/memoryChat';
import { chatToolNames } from '../../../entry/src/main/ets/core/foundation/chatTools';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { RunControl } from '../../../entry/src/main/ets/core/types';

function store(initial=''){
  let raw=initial;
  return {read:async()=>raw,write:async(value:string)=>{raw=value;}};
}
const digest=async(text:string)=>createHash('sha256').update(text).digest('hex');
const seeded='# 核心记忆\nlikes tea\n# Notes\nonly details\nlast entry';
const repository=(content=store(seeded),toggle=store())=>new AgentMemoryRepository(content,digest,toggle);

test('only core and headings go to the system message, reads are bounded and writes ask for the exact edit',async()=>{
  const content=store(seeded),repo=repository(content),prompts:unknown[]=[];
  const prepared=await prepareMemory(repo,null,true,'',undefined,async(title,args)=>{prompts.push([title,args]);return true;},()=>true);
  assert.ok(prepared?.tools);
  assert.match(prepared.guidance,/likes tea/);assert.match(prepared.guidance,/# Notes/);
  assert.doesNotMatch(prepared.guidance,/only details/);
  assert.deepEqual(chatToolNames(prepared.tools.definitions),['memory_get','memory_write']);
  const tool=prepared.tools.device,control=new RunControl();
  const found=await tool.execute('memory_get',{query:'DETAILS'},control);
  assert.equal(found.data?.matched_lines,1);assert.match(String(found.data?.content),/4: only details/);
  assert.equal(prompts.length,0);
  const page=await tool.execute('memory_get',{start_line:3,max_chars:8},control);
  assert.equal(page.data?.content,'3: # Not');assert.equal(page.data?.has_more,true);
  const revision=found.data?.revision;
  const updated=await tool.execute('memory_write',{mode:'replace_range',start_line:2,end_line:2,content:'prefers coffee',revision},control);
  assert.equal(updated.ok,true);
  assert.deepEqual(prompts,[['修改用户的跨对话记忆',{起始行:2,结束行:2,替换内容:'prefers coffee'}]]);
  assert.equal((await repository(content).snapshot()).content,seeded.replace('likes tea','prefers coffee'));
  assert.equal((await tool.execute('memory_write',{mode:'clear',revision},control)).code,'MEMORY_CONFLICT');
  assert.equal(prompts.length,1);
  const appended=await tool.execute('memory_write',{mode:'append',revision:updated.data?.revision,content:'more'},control);
  assert.equal((await content.read()).split('\n').pop(),'more');
  assert.equal((await tool.execute('memory_write',{mode:'clear',revision:appended.data?.revision},control)).ok,true);
  assert.equal(await content.read(),'');assert.equal(prompts.length,3);
});

test('invalid parameters, disabled settings, cancellation, navigation, refusal and concurrent edits never allow a stale write',async()=>{
  const repo=repository(),revision=await digest(seeded),control=new RunControl();
  const append={mode:'append',revision,content:'pending'};
  let prompts=0;
  const tool=memoryTools(repo,false,true,async()=>{prompts++;return false;},()=>true).device;
  for(const args of [{},{...append,content:'x'.repeat(3501)},{...append,characterId:'other'},{...append,mode:'clear'},
    {...append,mode:'replace_range',start_line:1,end_line:200},{...append,revision:'fresh'}])
    assert.equal((await tool.execute('memory_write',args,control)).code,'INVALID_TOOL_ARGUMENTS');
  for(const args of [{character_id:'other'},{start_line:-1},{query:'x'.repeat(501)},{max_chars:32001}])
    assert.equal((await tool.execute('memory_get',args,control)).code,'INVALID_TOOL_ARGUMENTS');
  assert.equal(prompts,0);assert.equal((await tool.execute('memory_write',append,control)).code,'DENIED');assert.equal(prompts,1);
  let visible=true;
  const left=memoryTools(repo,false,true,async()=>{visible=false;return true;},()=>visible);
  assert.equal((await left.device.execute('memory_write',append,control)).code,'DENIED');
  const toggle=memoryTools(repo,false,true,async()=>{await repo.setEnabled(false);return true;},()=>true);
  assert.equal((await toggle.device.execute('memory_write',append,control)).code,'MEMORY_DISABLED');
  assert.equal((await tool.execute('memory_get',{},control)).code,'MEMORY_DISABLED');
  assert.equal(await prepareMemory(repo,null,true,'',undefined,async()=>true,()=>true),undefined);
  await repo.setEnabled(true);
  const cancelled=new RunControl();
  const stop=memoryTools(repo,false,true,async()=>{cancelled.stop();return true;},()=>true);
  await assert.rejects(stop.device.execute('memory_write',append,cancelled),/CANCELLED/);
  assert.equal((await repo.snapshot()).content,seeded);
  const stale=memoryTools(repo,false,true,async()=>{await repo.replaceAll('newer edit');return true;},()=>true);
  assert.equal((await stale.device.execute('memory_write',append,control)).code,'MEMORY_CONFLICT');
  assert.equal((await repo.snapshot()).content,'newer edit');
});

test('role sessions can read personal memory and may only update their own shared fictional notebook',async()=>{
  const memory=repository(),disk=store();let seq=0;
  const roles=new PangLocalRoleRepository(disk,()=>String(++seq));
  const first=(await roles.save({name:'Fixture A',description:'fiction'},null)).record;
  const second=(await roles.save({name:'Fixture B',description:'other'},null)).record;
  await roles.saveMemory(second.id,'never shared','');
  const setup=await prepareMemory(memory,8000,true,first.id,roles,async()=>true,()=>true);
  assert.ok(setup?.tools);
  assert.deepEqual(chatToolNames(setup.tools.definitions),['memory_get','character_memory_get','character_memory_write']);
  const control=new RunControl(),tool=setup.tools.device;
  assert.equal((await tool.execute('memory_write',{mode:'clear',revision:await digest(seeded)},control)).code,'UNKNOWN_TOOL');
  const revision=await digest('');
  assert.equal((await tool.execute('character_memory_write',{mode:'append',content:'next chapter',revision,character_id:second.id},control)).code,'INVALID_TOOL_ARGUMENTS');
  assert.equal((await tool.execute('character_memory_write',{mode:'append',content:'next chapter',revision},control)).ok,true);
  const notes=await new PangLocalRoleRepository(disk,()=>'-').notes();
  assert.equal(notes.memories.find(m=>m.characterId===first.id)?.memoryMd,'next chapter');
  assert.equal(notes.memories.find(m=>m.characterId===second.id)?.memoryMd,'never shared');
  assert.equal((await memory.snapshot()).content,seeded);
});

test('home → chat → approved memory tool → settings sees the same saved file, step history omits raw memory and disabling it hides prompt and both tools',async()=>{
  const data=store(seeded),settings=store(),memory=repository(data,settings);
  const preview=previewController();
  const replies:string[]=[],requests:string[]=[];
  const model=(msg:object,reason='stop')=>JSON.stringify({choices:[{message:{role:'assistant',content:null,...msg},finish_reason:reason}]});
  const call=(id:string,name:string,args:object)=>model({tool_calls:[{id,type:'function',function:{name,arguments:JSON.stringify(args)}}]},'tool_calls');
  replies.push(call('r','memory_get',{query:'details'}),call('w','memory_write',{mode:'replace_range',revision:await digest(seeded),
    start_line:2,end_line:2,content:'prefers coffee'}),model({content:'saved'}),model({content:'reopened'}),model({content:'off'}));
  let approval='';
  const c=new FoundationController({...preview.ports,memory,
    approveMemory:async(_id,title,args)=>{approval=title+JSON.stringify(args);return true;},
    transport:()=>({cancel(){},async post(_url,_headers,body){requests.push(body);return replies.shift()!;}})});
  await c.initialize();
  c.ports.profiles.document.profiles[0].streaming=false;
  const run=async()=>{c.runtime.start(c.snapshot().chat.id,'remember','preview','示例模型');await c.runtime.idle();};
  await run();
  assert.equal(requests.length,3);
  assert.match(requests[0],/likes tea/);assert.doesNotMatch(requests[0],/only details/);
  assert.match(requests[1],/only details/);assert.match(approval,/prefers coffee/);
  const doc=parseConversationDocument(JSON.stringify(c.ports.chats.snapshot()));
  assert.deepEqual(doc.conversations[0].turns[0].steps.map(s=>s.tool),['memory_get','memory_write']);
  assert.doesNotMatch(JSON.stringify(doc),/likes tea|only details|prefers coffee/);
  assert.match((await repository(data,settings).snapshot()).content,/prefers coffee/);
  await run();assert.match(requests[3],/prefers coffee/);
  c.navigate('settings');c.openMemory();
  await c.memory!.refresh(null);
  assert.match(c.snapshot().memory.draft,/prefers coffee/);
  await c.memory!.toggle(false);c.back();c.back();
  await run();assert.doesNotMatch(requests[4],/prefers coffee|memory_get|memory_write/);
});

test('an open manual editor cannot overwrite a new memory tool edit or clear it using a stale screen',async()=>{
  const memory=repository(),preview=previewController();
  const c=new FoundationController({...preview.ports,memory,approveMemory:async()=>true});
  await c.initialize();c.openMemory();await c.memory!.refresh(null);
  c.memory!.draft('editor draft');
  const tool=memoryTools(memory,false,true,async()=>true,()=>true);
  const updated=await tool.device.execute('memory_write',{mode:'append',revision:await digest(seeded),content:'chat update'},new RunControl());
  assert.equal(updated.ok,true);
  await c.memory!.save();assert.equal(c.snapshot().memory.notice,'save_failed');assert.equal(c.snapshot().memory.draft,'editor draft');
  await c.memory!.clear();assert.equal(c.snapshot().memory.notice,'clear_failed');
  assert.equal((await memory.snapshot()).content,seeded+'\nchat update');
});
test('models without tool support receive the bounded memory context but no instructions to invoke unavailable tools',async()=>{
  const memory=repository();
  const prepared=await prepareMemory(memory,64000,false,'',undefined,async()=>true,()=>true);
  assert.equal(prepared?.tools,undefined);
  assert.match(prepared!.guidance,/likes tea/);
  assert.doesNotMatch(prepared!.guidance,/memory_get|memory_write|only details/);
});
test('the tools list hides disabled memory calls and rechecks access during an open confirmation dialog',async()=>{
  const memory=repository(),off=new Set(['memory_get']);
  const prepared=await prepareMemory(memory,null,true,'',undefined,async()=>{off.add('memory_write');return true;},()=>true,name=>off.has(name));
  assert.ok(prepared?.tools);assert.deepEqual(chatToolNames(prepared.tools.definitions),['memory_write']);
  assert.doesNotMatch(prepared.guidance,/memory_get/);
  const tool=prepared.tools.device;
  assert.equal((await tool.execute('memory_get',{},new RunControl())).code,'UNKNOWN_TOOL');
  assert.equal((await tool.execute('memory_write',{mode:'clear',revision:await digest(seeded)},new RunControl())).code,'MEMORY_DISABLED');
  assert.equal((await memory.snapshot()).content,seeded);
});
test('a failed local memory read still allows ordinary chat, omitting memory tool declarations and personal context',async()=>{
  const preview=previewController(),bad=new AgentMemoryRepository({async read(){throw Error('private local detail');},async write(){assert.fail();}},digest,store());
  let body='';
  const c=new FoundationController({...preview.ports,memory:bad,approveMemory:async()=>true,
    transport:()=>({cancel(){},async post(_url,_headers,json){body=json;return JSON.stringify({choices:[{message:{role:'assistant',content:'ordinary'},finish_reason:'stop'}]});}})});
  await c.initialize();c.ports.profiles.document.profiles[0].streaming=false;
  const id=c.snapshot().chat.id;c.runtime.start(id,'hello','preview','示例模型');await c.runtime.idle();
  assert.equal(c.ports.chats.get(id)?.turns[0].reply,'ordinary');
  assert.doesNotMatch(body,/memory_get|memory_write|private local detail/);
});
test('the native shell binds the settings editor and memory confirmation to one repository, using the Android budget and switch labels',async()=>{
  const {readFileSync}=await import('node:fs');
  const src=new URL('../../../entry/src/main/ets/',import.meta.url);
  const read=(file:string)=>readFileSync(new URL(file,src),'utf8');
  const host=read('platform/FoundationHost.ets');
  assert.match(host,/approveMemory:approveFor/);
  assert.match(host,/memory:createEtaMemoryRepository\(db\)/);
  assert.match(host,/prompt\.showDialog\(\{title:label,message:JSON\.stringify\(args,null,2\)/);
  assert.match(host,/return result\.index===1 && visible\(\)/);
  const editor=read('ui/pang/library/PangMemoryScreen.ets');
  assert.match(editor,/if\(this\.controller\?\.ports\.approveMemory\)\{\s*ChatMemoryPreferences\(/);
  const prefs=read('ui/pang/library/ChatMemoryPreferences.ets');
  for(const label of ['ui_enable_memory_4b69b7','layout_memory_off','layout_memory_per_turn','layout_memory_budget_summary'])
    assert.ok(prefs.includes('app.string.'+label));
  const tools=read('ui/pang/tools/ToolPreferences.ets');
  for(const name of ['memory_get','memory_write','character_memory_get','character_memory_write'])
    assert.ok(tools.includes("this.option('"+name+"'"));
});
