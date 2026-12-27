import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {projectSkillDirectory,SkillDirectoryEntry} from '../../../entry/src/main/ets/core/pang/tools/skillDirectory';
import {renderKey} from '../../../entry/src/main/ets/core/eta/renderKey';
const item=(id:string,source:string,installed:boolean):SkillDirectoryEntry=>({id,source,installed,name:id,description:'Fixed synthetic description'});
test('Android group order and explicit installed/removed status are preserved; data is only metadata',()=>{
  const input=[{...item('user-a','user',true),rootPath:'/not-used',files:[{content:'opaque'}],enabled:true},item('removed-a','builtin',false),item('builtin-a','builtin',true),item('builtin-b','builtin',true)];
  assert.deepEqual(projectSkillDirectory(input),{builtin:[{id:'builtin-a',name:'builtin-a',description:'Fixed synthetic description'},{id:'builtin-b',name:'builtin-b',description:'Fixed synthetic description'}],user:[{id:'user-a',name:'user-a',description:'Fixed synthetic description'}],removed:[{id:'removed-a',name:'removed-a',description:'Fixed synthetic description'}]});
});
test('unknown/malformed metadata cannot present false installed or empty state',()=>{
  assert.equal(projectSkillDirectory(null),null);assert.deepEqual(projectSkillDirectory([]),{builtin:[],user:[],removed:[]});
  for(const invalid of [item('not/a/path','builtin',true),item('unknown-source','unknown',true),{...item('invalid','user',true),installed:undefined},{...item('invalid','user',true),name:' '},{...item('invalid','user',true),description:'x'.repeat(4097)}])assert.equal(projectSkillDirectory([invalid as SkillDirectoryEntry]),null);
  assert.equal(projectSkillDirectory([item('same','builtin',true),item('same','user',true)]),null);
});

test('description-only component uses existing three-language Android resource keys, no operation controls',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url),view=readFileSync(new URL('ets/ui/pang/tools/SkillDirectory.ets',root),'utf8');
  const keys=['skills_no_description','ui_view_description','skills_more_named','ui_built_in_skills_1ceedf','ui_user_skills_748e7f','ui_removed_4e5c49'];
  for(const locale of ['base','en_US','zh_Hant']){
    const rows=JSON.parse(readFileSync(new URL('resources/'+locale+'/element/string.json',root),'utf8')).string as {name:string;value:string}[];
    for(const key of keys){assert.equal(rows.filter(r=>r.name===key).length,1);assert.ok(rows.find(r=>r.name===key)?.value);assert.ok(view.includes('app.string.'+key));}
  }
  assert.doesNotMatch(view,/Switch\(|openZip|ReinstallBuiltin|ImportZip|ToggleSkill|onShare|onDelete|skill_transfer_share|skill_transfer_paste|ui_click_to_reinstall/);
});

test('same-id metadata changes produce distinct read-only row keys and groups use reactive builder arguments',()=>{
  const before=projectSkillDirectory([item('builtin-a','builtin',true),item('removed-a','builtin',false)])!;
  const after=projectSkillDirectory([{...item('builtin-a','builtin',true),description:'Updated metadata'},{...item('removed-a','builtin',false),name:'Updated name'}])!;
  assert.equal(before.builtin[0].id,after.builtin[0].id);
  assert.notEqual(renderKey(before.builtin[0].id,before.builtin[0]),renderKey(after.builtin[0].id,after.builtin[0]));
  assert.notEqual(renderKey(before.removed[0].id,before.removed[0].name),renderKey(after.removed[0].id,after.removed[0].name));
  assert.equal(renderKey(before.builtin[0].id,before.builtin[0]),renderKey(before.builtin[0].id,{...before.builtin[0]}));
  const view=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/tools/SkillDirectory.ets',import.meta.url),'utf8');
  assert.match(view,/renderKey\(item.id,item\)\+String\(index>0\)/);
  assert.match(view,/renderKey\(item.id,item.name\)\+String\(index>0\)/);
  assert.match(view,/this\.installed\(\{title:.*items:this\.groups\.builtin\}\)/);
  assert.match(view,/this\.installed\(\{title:.*items:this\.groups\.user\}\)/);
  assert.match(view,/this\.removed\(\{title:.*items:this\.groups\.removed\}\)/);
});
