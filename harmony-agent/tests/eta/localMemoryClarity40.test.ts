import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {localMemoryPreviewController} from '../../entry/src/main/ets/core/foundation/localMemoryPreviewFixture';

test('isolated synthetic memory controller uses the actual editor repository and rejects all model transports',async()=>{
 const c=localMemoryPreviewController();await c.initialize();c.openMemory();
 await c.memory!.refresh(null);
 assert.equal(c.snapshot().memory.mode,'edit');
 c.memory!.draft('Synthetic local memory');await c.memory!.save();
 assert.equal(c.snapshot().memory.notice,'saved');
 c.back();c.openMemory();await c.memory!.refresh(null);
 assert.equal(c.snapshot().memory.savedContent,'Synthetic local memory');
 c.memory!.draft('Never persisted');c.memory!.discard();
 assert.equal(c.snapshot().memory.draft,'Synthetic local memory');
 const transport=c.ports.transport();
 await assert.rejects(transport.post('fixture',{},''),/disabled/);
 await assert.rejects(transport.get!('fixture',{}),/disabled/);
 await assert.rejects(transport.stream!('fixture',{},'',()=>{}),/disabled/);
 assert.equal(c.runtime.active(),false);
 assert.equal(c.snapshot().chat.rows.length,0);
});

test('new memory-only resource set covers all three locales and specifically states local-only unused state',()=>{
 const root=new URL('../../entry/src/main/resources/',import.meta.url);
 const expected={
 base:['仅在本机手动保存','不会读取','开启或关闭都不会发送','尚未用于模型请求'],
 en_US:['this device only','do not currently read','Neither enabling nor disabling sends','not used in model requests'],
 zh_Hant:['僅在本機手動儲存','不會讀取','開啟或關閉都不會傳送','尚未用於模型請求']
 };
 for(const [locale,parts] of Object.entries(expected)){
  const content=JSON.parse(readFileSync(new URL(locale+'/element/pang_memory_local_string.json',root),'utf8'));
  assert.equal(content.string.length,5);
  const values=content.string.map((entry:{value:string})=>entry.value).join('\n');
  for (const part of parts)assert.ok(values.includes(part),locale+': '+part);
  assert.equal((values.match(/%1\$s/g)||[]).length,1);
 }
 const screen=readFileSync(new URL('../../entry/src/main/ets/ui/eta/screens/AgentMemoryScreen.ets',import.meta.url),'utf8');
 for(const old of ['ui_enable_memory_4b69b7','ui_after_closing_no_memory_will_be_injected_and_the_mod_db3d23','ui_core_memory_injection_budget_48b5d5','memory_budget_summary'])
  assert.ok(!screen.includes(old));
 assert.ok(screen.includes('ui_the_entire_contents_of_memory_md_will_be_deleted_and_83a8ac'));
 assert.ok(screen.includes('secondaryButton:{value:$r(\'app.string.memory_clear\')'));
});

test('mixed-case memory text survives exact manual save and repository reread',async()=>{
 const controller=localMemoryPreviewController();await controller.initialize();controller.openMemory();await controller.memory!.refresh(null);
 const text='MiXeD Case\nUPPER and lower\nLine Two';
 controller.memory!.draft(text);await controller.memory!.save();
 assert.equal(controller.snapshot().memory.savedContent,text);
 controller.back();controller.openMemory();await controller.memory!.refresh(null);
 assert.equal(controller.snapshot().memory.draft,text);
 assert.equal(controller.snapshot().memory.savedContent,text);
});
