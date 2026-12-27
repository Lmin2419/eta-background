import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { PANG_ROUTE_DECLARATIONS } from '../../../entry/src/main/ets/core/pang/base/routeRegistry';
import { PangLinePageStack, linePageDeclaration, linePageForSettingRow, linePageFromIdentity, linePageIdentity, linePageSettingRows } from '../../../entry/src/main/ets/core/pang/base/linePages';
import { PANG_SETTINGS_CATEGORIES, availableSettingsCategories, availableShellSettingRows, localSettingEntryCategory } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';
import { EtaShellNavigation } from '../../../entry/src/main/ets/core/eta/etaShellNavigation';

test('only finished pages open, one layer at a time, and back returns to where the user was',()=>{
  const navigation=new EtaShellNavigation();
  navigation.push('settings');navigation.openSettingsCategory('Models');
  assert.equal(navigation.linePages.open('DesktopSessions'),PANG_ROUTE_DECLARATIONS.some(item=>item.name==='DesktopSessions'&&item.linePage===true));
  navigation.linePages.clear();
  assert.equal(navigation.linePages.open('Nope'),false);assert.equal(navigation.linePages.open('ModelPresets','x'),false);
  assert.equal(navigation.linePages.open('ModelPresets'),true);assert.equal(navigation.linePages.open('ModelPresets'),false);
  assert.deepEqual(navigation.linePages.snapshot(),[{name:'ModelPresets',argument:''}]);
  assert.equal(navigation.back(),true);assert.equal(navigation.linePages.size,0);
  assert.deepEqual(navigation.localPanel,{kind:'settingsCategory',category:'Models'});
});
test('a page can keep back for its own unsaved work, and leaving clears it',()=>{
  const stack=new PangLinePageStack();stack.open('ModelPresets');let held=0;
  stack.onBack(()=>{held++;return held===1;});
  assert.equal(stack.back(),true);assert.equal(stack.size,1);assert.equal(stack.back(),true);assert.equal(stack.size,0);assert.equal(stack.back(),false);
  const navigation=new EtaShellNavigation();navigation.linePages.open('ModelPresets');navigation.push('chat');assert.equal(navigation.linePages.size,0);
});
test('navigation identity keeps depth and argument so a leaving page never goes blank',()=>{
  assert.deepEqual(linePageFromIdentity(linePageIdentity({name:'ModelPresets',argument:'a:b'},2)),{name:'ModelPresets',argument:'a:b'});
  assert.equal(linePageFromIdentity('PangProbe'),null);assert.equal(linePageFromIdentity('PangPage:0:Nope:'),null);
});
test('every settings row a line claims is a real Android row, has text, and appears exactly when its page opens',()=>{
  const rows=PANG_SETTINGS_CATEGORIES.flatMap(category=>category.sections.flatMap(group=>group.rows));
  const folder='entry/src/main/resources/base/element/';
  const names=new Set(readdirSync(folder).filter(file=>file.endsWith('.json')).flatMap(file=>(JSON.parse(readFileSync(folder+file,'utf8')).string||[]).map((item:{name:string})=>item.name)));
  const home=readFileSync('entry/src/main/ets/ui/pang/shell/PangSettingsHome.ets','utf8');
  for(const item of PANG_ROUTE_DECLARATIONS)if(item.settingsRow){
    assert.ok(rows.includes(item.settingsRow),item.name);
    assert.ok(names.has(item.settingsRow),item.settingsRow+' 缺文案，写进 scripts/eta-port/pang-keys/ 再生成');
    assert.ok(home.includes("case '"+item.settingsRow+"':return $r('app.string."),item.settingsRow+' 设置页里没有标题');
    if(!linePageDeclaration(item.name))assert.equal(linePageForSettingRow(item.settingsRow),null);
  }
  const base={memory:false,appearance:false,language:false};
  assert.ok(!availableShellSettingRows(base).includes('model_presets_title'));
  const shown=availableSettingsCategories(availableShellSettingRows({...base,linePages:true}));
  assert.ok(shown.find(category=>category.key==='Models')?.sections[0].rows.includes('model_presets_title'));
  assert.ok(linePageSettingRows().includes('model_presets_title'));assert.equal(localSettingEntryCategory('model_presets_title'),'Models');
});

test('local character entry appears only when a local role repository is available',()=>{
  const base={memory:false,appearance:false,language:false,linePages:true};
  assert.ok(!availableShellSettingRows(base).includes('eta_characters'));
  const rows=availableShellSettingRows({...base,localRoles:true});
  assert.ok(rows.includes('eta_characters'));assert.ok(!rows.includes('pang_role_title'));
  assert.equal(linePageForSettingRow('eta_characters'),'Characters');
  assert.equal(localSettingEntryCategory('eta_characters'),'Tools');
});
test('line page back registration belongs to its actual owner',()=>{
  const stack=new PangLinePageStack();assert.equal(stack.open('Characters'),true);
  let calls=0;const releaseFirst=stack.attachBack(()=>true);
  const releaseSecond=stack.attachBack(()=>{calls++;return true;});
  releaseFirst();assert.equal(stack.back(),true);assert.equal(calls,1);assert.equal(stack.size,1);
  releaseSecond();assert.equal(stack.back(),true);assert.equal(stack.size,0);
});
test('read-only Usage opens as a model-line page, rejects arguments and duplicate pushes, returns to exact settings root',()=>{
  const navigation=new EtaShellNavigation();
  navigation.push('settings');
  const previous=navigation.eta.saveStack();
  assert.equal(navigation.linePages.open('Usage','unexpected'),false);
  assert.equal(navigation.linePages.open('Usage'),true);
  assert.equal(navigation.linePages.open('Usage'),false);
  assert.deepEqual(navigation.linePages.snapshot(),[{name:'Usage',argument:''}]);
  assert.equal(navigation.eta.saveStack(),previous);
  assert.equal(navigation.back(),true);
  assert.equal(navigation.linePages.size,0);
  assert.equal(navigation.screen,'settings');
  assert.equal(navigation.localPanel,null);
  assert.equal(navigation.eta.saveStack(),previous);
});
