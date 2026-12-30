// ConversationTitleSettingsScreen.kt and ContextCompactionSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { auxiliaryModels } from '../../../entry/src/main/ets/core/pang/chat/conversationTitle';
import { modelPickerPreviewFixture } from '../../../entry/src/main/ets/core/pang/model/modelPickerPreviewFixture';
import { foundationReasoningChoices } from '../../../entry/src/main/ets/core/eta/foundationReasoningConfig';
import { REASONING_EFFORTS,type ReasoningEffort } from '../../../entry/src/main/ets/core/eta/protocol/providerTypes';
import type { ShellState } from '../../../entry/src/main/ets/core/foundation/controller';

class Item{constructor(public id:string,public label:string){}}
type Effort=ReasoningEffort|null;
interface Picker{
  isEnabled:boolean;customEffortOnly:boolean;state:ShellState;sheet:boolean;modelKey:string;effort:Effort;
  modelSummary():string;canSetEffort():boolean;effortIndex():number;effortItems():Item[];
  choose(key:string):void;setEffort(index:number):void;onChange:(key:string,effort:Effort)=>void;
}
function mount(state:ShellState,customEffortOnly=false):Picker{
  const src=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/chat/ConversationTitleSettings.ets',import.meta.url),'utf8');
  const logic=src.slice(src.indexOf('  private choices()'),src.indexOf('  @Builder private picker()'));
  const js=transpileModule('export class Picker{'+logic+'}',{compilerOptions:{
    target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const result={} as {Picker:new()=>Picker};
  new Function('exports','auxiliaryModels','foundationReasoningChoices','REASONING_EFFORTS','EtaDropdownItem','$r',js)(
    result,auxiliaryModels,foundationReasoningChoices,REASONING_EFFORTS,Item,(name:string)=>name);
  return Object.assign(new result.Picker(),{state,isEnabled:true,customEffortOnly,sheet:false,modelKey:'',effort:null});
}
test('title reasoning options retain the Android order, save, survive reopen, and reset only on unsupported model choice',async()=>{
  const {controller:c,requestCount}=modelPickerPreviewFixture(true);await c.initialize();
  c.navigate('settings');c.openSettingsCategory('Conversation');assert.equal(c.openLinePage('ConversationTitleSettings'),true);
  const picker=mount(c.snapshot()),updates:{key:string;effort:Effort}[]=[];
  let saved=Promise.resolve();
  picker.onChange=(key,effort)=>{
    updates.push({key,effort});picker.modelKey=key;picker.effort=effort;
    saved=c.updateRuntimePreferences({titleModel:key,titleEffort:effort});
  };
  assert.deepEqual(picker.effortItems().map(row=>row.id),['auto','off','default','low','medium','high']);
  assert.equal(picker.effortIndex(),0);assert.equal(picker.canSetEffort(),true);
  picker.setEffort(-1);picker.setEffort(6);picker.setEffort(1.5);assert.equal(updates.length,0);
  picker.setEffort(5);await saved;
  assert.equal(c.snapshot().runtimePreferences.titleEffort,'high');
  assert.equal(picker.effortIndex(),5);
  const supported='model41-preview:fixture-reasoning';
  picker.sheet=true;picker.choose(supported);picker.choose('');await saved;
  assert.equal(c.snapshot().runtimePreferences.titleModel,supported);
  assert.equal(picker.modelSummary(),'Fixture provider / Example Model');
  assert.equal(c.snapshot().runtimePreferences.titleEffort,'high');
  c.back();assert.equal(c.openLinePage('ConversationTitleSettings'),true);
  assert.equal(c.snapshot().runtimePreferences.titleEffort,'high');
  picker.isEnabled=false;picker.setEffort(0);picker.sheet=true;picker.choose('');
  picker.isEnabled=true;picker.sheet=true;picker.choose('gone');assert.equal(updates.length,2);
  picker.sheet=true;picker.choose('model41-preview:fixture-small');await saved;
  assert.equal(c.snapshot().runtimePreferences.titleEffort,null);
  assert.equal(picker.modelSummary(),'Fixture provider / Small Model');
  assert.equal(picker.canSetEffort(),false);picker.setEffort(1);assert.equal(updates.length,3);
  picker.sheet=true;picker.choose('');await saved;
  assert.equal(picker.canSetEffort(),true);assert.equal(picker.effortIndex(),0);
  assert.equal(requestCount(),0);
});
test('compaction only allows a supported custom model, always clears on model changes and ignores stale choices',async()=>{
  const {controller:c,requestCount}=modelPickerPreviewFixture(true);await c.initialize();
  const picker=mount(c.snapshot(),true);
  const changes:Effort[]=[];
  picker.onChange=(key,effort)=>{picker.modelKey=key;picker.effort=effort;changes.push(effort);};
  assert.equal(picker.canSetEffort(),false);
  picker.setEffort(1);
  picker.sheet=true;picker.choose('model41-preview:fixture-reasoning');
  assert.equal(picker.canSetEffort(),true);
  picker.setEffort(2);assert.equal(picker.effortIndex(),2);
  picker.sheet=true;picker.choose('');assert.equal(picker.effortIndex(),0);assert.equal(picker.canSetEffort(),false);
  picker.sheet=true;picker.choose('model41-preview:fixture-small');picker.setEffort(2);
  assert.deepEqual(changes,[null,'default',null,null]);
  assert.equal(requestCount(),0);
});
