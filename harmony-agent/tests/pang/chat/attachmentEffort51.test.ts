// AgentChatFileAttachments.kt and EtaEffortSlider.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { modelPickerPreviewFixture } from '../../../entry/src/main/ets/core/pang/model/modelPickerPreviewFixture';
import * as tokens from '../../../entry/src/main/ets/core/eta/pangTokens';
import * as picker from '../../../entry/src/main/ets/core/pang/model/modelPickerPresentation';
import type { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';

type Label=(choice:picker.SliderChoice)=>string;
interface Slider {
  controller:FoundationController;owner:string;levelIndex:number;levels:picker.SliderChoice[];
  saveFailed:boolean;saving:boolean;
  getUIContext:()=>{px2vp:(v:number)=>number;fp2px:(v:number)=>number};textSize(base:number):string;
  aboutToAppear():void;select(index:number):Promise<void>;
}
function source(path:string):string{
  return readFileSync(new URL('../../../entry/src/main/ets/ui/pang/'+path+'.ets',import.meta.url),'utf8');
}
function load<T>(body:string):T{
  const js=transpileModule(body,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const exports={} as T;
  new Function('exports','require','$r',js)(exports,(module:string)=>{
    if(module==='../chat/ConversationSize')return load<object>(source('chat/ConversationSize'));
    if(module==='../../../core/eta/pangTokens')return tokens;
    assert.equal(module,'../../../core/pang/model/modelPickerPresentation');
    return picker;
  },(id:string)=>id.replace('app.string.',''));
  return exports;
}
function mounted(c:FoundationController):Slider{
  const file=source('media/SelectedTextAttachmentButton');
  const logic=file.slice(0,file.indexOf('  build()')).replace('struct AttachmentEffortSlider','export class AttachmentEffortSlider')
    .replace(/@(Component|Prop|State)/g,'')+'\n}';
  const {AttachmentEffortSlider}=load<{AttachmentEffortSlider:new()=>Slider}>(logic);
  const slider=new AttachmentEffortSlider();
  slider.controller=c;slider.owner=c.snapshot().chat.id;slider.aboutToAppear();
  return slider;
}

test('the attachment and picker sliders distinguish all levels, preset summaries group them by Android effort',()=>{
  const {reasoningEffortName,reasoningEffortLevel}=load<{reasoningEffortName:Label;reasoningEffortLevel:Label}>(source('model/ReasoningLabels'));
  const levels:picker.SliderChoice[]=[null,'off','default','minimal','low','medium','high','xhigh','max'];
  assert.deepEqual(levels.map(reasoningEffortName),['pang_reasoning_inherit','eta_effort_off','eta_effort_auto','eta_effort_minimal',
    'eta_effort_low','eta_effort_medium','eta_effort_high','eta_effort_xhigh','eta_effort_max']);
  assert.deepEqual(levels.map(reasoningEffortLevel),['pang_reasoning_inherit','eta_effort_off','eta_effort_standard','eta_effort_quick',
    'eta_effort_quick','eta_effort_standard','eta_effort_deep','eta_effort_deep','eta_effort_deep']);
});

test('failed attachment effort resets the thumb, retries, remounts and never writes a stale or unchanged choice',async()=>{
  const f=modelPickerPreviewFixture(true),c=f.controller;
  await c.initialize();
  const slider=mounted(c),chats=c.ports.chats,write=chats.setReasoningOverride.bind(chats);
  slider.getUIContext=()=>({px2vp:value=>value/2,fp2px:value=>value*4});
  assert.equal(slider.textSize(tokens.PangTypography.RowTitle),'29vp');
  let writes=0;
  chats.setReasoningOverride=async(...args)=>{
    writes++;
    if(writes===1)throw Error('storage unavailable');
    await write(...args);
  };
  assert.deepEqual([null,...c.reasoningChoices().efforts],[null,'default','off','low','medium','high']);
  assert.deepEqual(slider.levels,[null,'off','default','low','medium','high']);
  await slider.select(0);assert.equal(writes,0);
  slider.levelIndex=4;
  await slider.select(4);
  assert.equal(slider.saveFailed,true);assert.equal(slider.saving,false);
  assert.equal(slider.levelIndex,0);assert.equal(c.reasoningChoices().override,null);
  await slider.select(4);
  assert.equal(slider.saveFailed,false);assert.equal(writes,2);
  const reopened=mounted(c);
  assert.equal(reopened.levelIndex,4);assert.equal(c.reasoningChoices().override,'medium');
  await reopened.select(4);
  assert.equal(writes,2);
  c.ports.drafts.setMessage(slider.owner,'keep the first conversation');
  await c.newConversation();
  assert.notEqual(c.snapshot().chat.id,slider.owner);
  await reopened.select(5);
  assert.equal(writes,2);assert.equal(c.reasoningChoices().override,null);
  assert.equal(c.reasoningChoices(slider.owner).override,'medium');
  assert.equal(f.requestCount(),0);
  await c.flush();
});

test('Reasoning.kt keeps OFF before DEFAULT and the exact order is used for commits on both sliders',()=>{
  const opened:picker.EffortSnapshot={chatId:'c',profileId:'p',modelId:'m',locked:false,
    efforts:['default','off','medium','low','high','low']};
  const levels:picker.SliderChoice[]=[null,'off','default','low','medium','high'];
  assert.deepEqual(picker.pickerEffortLevels(opened.efforts),levels);
  for(const [index,expected] of levels.entries()){
    assert.equal(picker.commitPickerEffort(opened,opened,index),expected);
  }
});
