// ContextCompactionSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { RuntimePreferencesRepository } from '../../../entry/src/main/ets/core/eta/runtimePreferences';
import { modelPickerPreviewFixture } from '../../../entry/src/main/ets/core/pang/model/modelPickerPreviewFixture';
import type { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';

class Option {constructor(public id:string,public label:string){}}
interface View {
  controller:FoundationController;
  selectThreshold(index:number,keep:boolean):void;
  thresholds():Option[];turns():Option[];selected(options:number[],current:number):number;
}
function mount(controller:FoundationController):View{
  const source=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/chat/PangContextCompactionSettings.ets',import.meta.url),'utf8');
  const methods=source.slice(source.indexOf('  private readonly startOptions:'),source.indexOf('  @Builder private switches()'));
  const js=transpileModule('export class Page{'+methods+'}',{compilerOptions:{
    target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const result={} as {Page:new()=>View};
  new Function('exports','EtaDropdownItem','$r',js)(result,Option,(_key:string,count:number)=>count+' 轮');
  return Object.assign(new result.Page(),{controller});
}
const tick=()=>new Promise<void>(resolve=>setImmediate(resolve));
test('threshold and recent turns commit from active settings only, retry a denied save and reopen without any model request',async()=>{
  const {controller:c,requestCount}=modelPickerPreviewFixture(true);
  await c.initialize();
  let raw='',writes=0,denied=false;
  const store={read:async()=>raw,write:async(value:string)=>{if(denied)throw Error('write refused');raw=value;writes++;}};
  c.ports.runtimePreferences=new RuntimePreferencesRepository(store);
  await c.ports.runtimePreferences.load();
  const page=mount(c);
  assert.deepEqual(page.thresholds().map(o=>o.label),['50%','60%','70%']);
  assert.deepEqual(page.turns().map(o=>o.label),['2 轮','4 轮','6 轮']);
  assert.equal(page.selected([50,60,70],35),1);assert.equal(page.selected([2,4,6],9),1);
  page.selectThreshold(1,true);assert.equal(writes,0);
  c.navigate('settings');c.openSettingsCategory('Conversation');
  assert.equal(c.openLinePage('ContextCompactionSettings'),true);
  for(const index of [-1,0.5,3])page.selectThreshold(index,false);
  await tick();assert.equal(writes,0);
  page.selectThreshold(2,false);page.selectThreshold(0,false);await tick();
  assert.equal(c.snapshot().runtimePreferences.startPercent,70);assert.equal(writes,1);
  denied=true;const before=raw;
  page.selectThreshold(2,true);await tick();
  assert.equal(c.snapshot().error,'write refused');assert.equal(raw,before);
  assert.equal(c.snapshot().runtimePreferences.keepRecentTurns,undefined);
  denied=false;page.selectThreshold(2,true);await tick();assert.equal(c.snapshot().error,'');
  assert.equal(writes,2);
  await c.updateRuntimePreferences({backgroundCompaction:false});
  page.selectThreshold(0,true);page.selectThreshold(0,false);await tick();assert.equal(writes,3);
  await c.updateRuntimePreferences({backgroundCompaction:true});
  c.back();page.selectThreshold(0,true);await tick();assert.equal(writes,4);
  const reopened=new RuntimePreferencesRepository(store);await reopened.load();
  assert.equal(reopened.snapshot().startPercent,70);assert.equal(reopened.snapshot().keepRecentTurns,6);
  assert.equal(requestCount(),0);
});
