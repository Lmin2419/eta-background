import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { bundledSkillCatalog, projectBundledSkillCatalog } from '../../../entry/src/main/ets/core/pang/tools/bundledSkillCatalog';
import { BUILTIN_SKILLS } from '../../../entry/src/main/ets/core/eta/skills/builtinSkills';
import { linePageForSettingRow, PangLinePageStack } from '../../../entry/src/main/ets/core/pang/base/linePages';
import { availableShellSettingRows, localSettingEntryCategory } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

test('read-only catalog matches actual packaged Android metadata, not inferred installation state',()=>{
  const expected=BUILTIN_SKILLS.map(({id,name,description})=>({id,name,description}));
  assert.ok(expected.length>0);assert.deepEqual(bundledSkillCatalog(),expected);
  for(const item of bundledSkillCatalog()!)assert.deepEqual(Object.keys(item).sort(),['description','id','name']);
  const original=bundledSkillCatalog()!;
  original[0].description='edited copy';
  assert.deepEqual(bundledSkillCatalog(),expected);
});
test('malformed or duplicate metadata not silently accepted; supplied bodies/status are excluded',()=>{
  const item={id:'example-skill',name:'Example',description:'A description'};
  const supplied={...item,enabled:true,installed:true,files:[{content:'never projected'}]};
  assert.deepEqual(projectBundledSkillCatalog([supplied]),[item]);
  assert.equal(projectBundledSkillCatalog([item,item]),null);
  assert.equal(projectBundledSkillCatalog([{...item,id:'../bad'}]),null);
  assert.equal(projectBundledSkillCatalog([{...item,name:''}]),null);
  assert.equal(projectBundledSkillCatalog([{...item,description:'x'.repeat(4097)}]),null);
});
test('one real settings route opens read-only packaged catalog and uses no operation port',()=>{
  assert.equal(localSettingEntryCategory('route_skills'),'Tools');
  assert.equal(linePageForSettingRow('route_skills'),'Skills');
  assert.ok(availableShellSettingRows({memory:false,appearance:false,language:false,linePages:true}).includes('route_skills'));
  const nav=new PangLinePageStack();
  assert.equal(nav.open('Skills','invalid'),false);
  assert.equal(nav.open('Skills'),true);
  assert.deepEqual(nav.snapshot(),[{name:'Skills',argument:''}]);
  assert.equal(nav.back(),true);assert.equal(nav.size,0);
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const screen=readFileSync(new URL('ets/ui/pang/tools/BundledSkillCatalogScreen.ets',root),'utf8');
  const pages=readFileSync(new URL('ets/ui/pang/tools/ToolsPages.ets',root),'utf8');
  assert.match(pages,/this\.name==='Skills'.*BundledSkillCatalogScreen/);
  assert.match(screen,/SkillDirectory\(\{bundled:this.catalog\}\)/);
  assert.match(screen,/pang_bundled_skill_catalog_note/);
  const source=readFileSync(new URL('ets/core/pang/tools/bundledSkillCatalog.ts',root),'utf8');
  assert.doesNotMatch(source,/import[^\n]*(builtinSkills|skillIndex|skillInstaller|skillFiles)/);
  assert.doesNotMatch(source,/\b(files|content|installed|enabled):/);
  for(const locale of ['base','en_US','zh_Hant']){
    const strings=JSON.parse(readFileSync(new URL('resources/'+locale+'/element/pang_skill_catalog_string.json',root),'utf8')).string as {name:string;value:string}[];
    assert.equal(strings.length,1);assert.equal(strings[0].name,'pang_bundled_skill_catalog_note');assert.ok(strings[0].value);
  }
});
