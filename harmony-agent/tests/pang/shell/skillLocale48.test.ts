import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {bundledSkillCatalog} from '../../../entry/src/main/ets/core/pang/tools/bundledSkillCatalog';

test('only packaged skill summaries are translated and the full dialog uses the same description',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const view=readFileSync(new URL('ets/ui/pang/tools/SkillDirectory.ets',root),'utf8');
  assert.match(view,/SkillDescriptionRow\(\{item:item,isBundled:this.bundled!==null\}\)/);
  assert.match(view,/ItemDescriptionDialog\(\{title:this.item.name,description:this.description\(\)/);
  assert.match(view,/Text\(this.description\(\)\)/);
  const section=view.slice(view.indexOf('if(this.isBundled){'),view.indexOf('return this.item.description.trim()'));
  const items=bundledSkillCatalog()!;
  assert.equal(items.length,3);
  for(const locale of ['base','zh_Hant','en_US']){
    const file=new URL('resources/'+locale+'/element/pang_skill_descriptions.json',root);
    const copy=JSON.parse(readFileSync(file,'utf8')).string as {name:string;value:string}[];
    assert.equal(copy.length,items.length);
    for(const item of items){
      const row=section.split('\n').find(line=>line.includes("this.item.id==='"+item.id+"'"))!;
      const text=copy.find(entry=>row.includes('app.string.'+entry.name))!.value;
      assert.ok(text.trim());
      if(locale==='en_US')assert.doesNotMatch(text,/\p{Script=Han}/u);
      else assert.match(text,/\p{Script=Han}/u);
      if(item.id==='skill-installer')assert.ok(text.includes('$skill-installer'));
    }
  }
});
