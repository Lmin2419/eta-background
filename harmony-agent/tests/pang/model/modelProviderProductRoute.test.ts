import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { AppRouteName } from '../../../entry/src/main/ets/core/eta/routes';
import { modelProviderPreviewFixture } from '../../../entry/src/main/ets/core/pang/model/modelProviderPreviewFixture';

test('product provider destinations use the single current model-line screen family',()=>{
  const shell=readFileSync(new URL('../../../entry/src/main/ets/ui/eta/navigation/AgentAppShell.ets',import.meta.url),'utf8');
  const pages=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/model/ModelPages.ets',import.meta.url),'utf8');
  assert.match(shell,/name === AppRouteName\.ModelProviders \|\| name === AppRouteName\.ModelProviderDetail \|\| name === AppRouteName\.ModelProviderNew\) \{ ModelPages\(\{state:this\.state,controller:this\.controller,name:name\}\)/);
  assert.doesNotMatch(shell,/import \{ ModelProvider(?:List|Detail)Screen \} from/);
  assert.match(pages,/import \{ ModelProviderListScreen \} from '\.\/ModelProviderListScreen'/);
  assert.match(pages,/import \{ ModelProviderDetailScreen \} from '\.\/ModelProviderDetailScreen'/);
  assert.match(pages,/if\(this\.name==='ModelProviders'\)[\s\S]*ModelProviderListScreen\(\{state:this\.state,controller:this\.controller,onBack:/);
  assert.match(pages,/else if\(this\.name==='ModelProviderDetail'\|\|this\.name==='ModelProviderNew'\)[\s\S]*ModelProviderDetailScreen\(\{state:this\.state,controller:this\.controller\}\)/);
  assert.match(pages,/else if\(this\.name==='ModelPresets'\)/);
  assert.match(pages,/else if\(this\.name==='Usage'\)/);
});

test('actual controller preserves typed provider navigation and local storage from settings through create, committed detail, reopen, return',async()=>{
  const fixture=modelProviderPreviewFixture(),c=fixture.controller;await c.initialize();
  c.navigate('settings');assert.equal(c.openSettingsCategory('Models'),true);
  c.navigate('providers');
  const route=()=>c.snapshot().routes[c.snapshot().routes.length-1].name;
  assert.equal(route(),AppRouteName.ModelProviders);
  await c.openProvider('','chat_completions');assert.equal(route(),AppRouteName.ModelProviderNew);
  assert.equal(c.snapshot().editor.draft.protocol,'chat_completions');
  c.editor.text('name','Route Fixture');c.editor.text('baseUrl','https://route.invalid/v1');
  await c.saveProvider();
  assert.equal(route(),AppRouteName.ModelProviderDetail);
  const id=c.snapshot().editor.draft.id;assert.ok(id);
  assert.equal(c.snapshot().editor.persistedName,'Route Fixture');
  c.editor.text('name','Route Fixture Edited');
  assert.equal(c.snapshot().editor.persistedName,'Route Fixture');
  await c.saveProvider();
  assert.equal(c.snapshot().editor.persistedName,'Route Fixture Edited');
  assert.equal(c.back(),true);
  assert.equal(route(),AppRouteName.ModelProviders);
  assert.equal(c.snapshot().providers.find(p=>p.id===id)?.name,'Route Fixture Edited');
  await c.openProvider(id);
  assert.equal(route(),AppRouteName.ModelProviderDetail);
  assert.equal(c.snapshot().editor.draft.name,'Route Fixture Edited');
  assert.equal(c.snapshot().editor.draft.baseUrl,'https://route.invalid/v1');
  assert.equal(c.back(),true);assert.equal(route(),AppRouteName.ModelProviders);
  assert.equal(c.back(),true);assert.equal(route(),AppRouteName.Settings);
  assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'Models'});
  assert.equal(c.snapshot().chat.rows.length,0);assert.equal(fixture.requestCount(),0);
  await c.flush();
});
