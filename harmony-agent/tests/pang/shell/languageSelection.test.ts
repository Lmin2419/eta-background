import test from 'node:test';
import assert from 'node:assert/strict';
import { preferredLanguageChoice, preferredLanguageIndex, languageChoiceAt } from '../../../entry/src/main/ets/core/pang/shell/languageSelection';
import { readFileSync } from 'node:fs';

test('Android preference matching keeps the language and script selected despite regional tags',()=>{
  for(const raw of ['en','en-US','en-GB','en-Latn-US'])assert.equal(preferredLanguageChoice(raw),'en',raw);
  for(const raw of ['zh','zh-Hans','zh-CN','zh-SG','zh-Hans-CN','zh-Hans-TW'])assert.equal(preferredLanguageChoice(raw),'zh-Hans',raw);
  for(const raw of ['zh-Hant','zh-TW','zh-HK','zh-MO','zh-Hant-HK','zh-Hant-CN'])assert.equal(preferredLanguageChoice(raw),'zh-Hant',raw);
  for(const raw of ['','default','fr-FR','zh-Latn','en-Cyrl'])assert.equal(preferredLanguageChoice(raw),'default',raw);
});
test('canonical choices round-trip and the menu never sends an invalid index to the system',()=>{
  for(const index of [0,1,2,3]){
    const value=languageChoiceAt(index);assert.ok(value);
    assert.equal(preferredLanguageIndex(value),index);
  }
  assert.equal(preferredLanguageIndex('zh-Hant-TW'),3);
  assert.equal(preferredLanguageIndex('en-US'),1);
  for(const index of [-1,4,1.5,NaN,Infinity])assert.equal(languageChoiceAt(index),null);
});
test('actual settings page uses the same selection in the root and dropdown and guards area updates',()=>{
  const source=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/shell/PangSettingsHome.ets',import.meta.url),'utf8');
  assert.match(source,/switch\(preferredLanguageChoice\(this\.state\.language\)\)/);
  assert.match(source,/selectedIndex:preferredLanguageIndex\(this\.state\.language\)/);
  assert.match(source,/const choice=languageChoiceAt\(index\);if\(choice!==null\)void this\.controller\?\.setLanguage\(choice\)/);
  assert.match(source,/Number\.isFinite\(next\)&&next>0&&next!==this\.contentWidth/);
});

import { createLanguagePreviewFixture } from '../../../entry/src/main/ets/core/pang/shell/languagePreviewFixture';
test('isolated settings fixture changes only its memory preference, retaining regional readback and rejecting service use',async()=>{
  const fixture=createLanguagePreviewFixture();
  await fixture.controller.initialize();
  assert.equal(fixture.controller.snapshot().ready,true);
  assert.equal(fixture.controller.snapshot().language,'zh-Hant-TW');
  assert.equal(fixture.writes(),0);
  await fixture.controller.setLanguage('en');
  assert.equal(fixture.requestedLanguage(),'en');
  assert.equal(fixture.controller.snapshot().language,'en-US');
  await fixture.controller.setLanguage('zh-Hans');
  assert.equal(fixture.controller.snapshot().language,'zh-Hans-CN');
  await fixture.controller.setLanguage('default');
  assert.equal(fixture.controller.snapshot().language,'default');
  assert.equal(fixture.writes(),3);
  assert.equal(fixture.transportAttempts(),0);
});

import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
test('home language selection survives navigation, reports a rejected write, then retries',async()=>{
  const controller=previewController();
  await controller.initialize();
  controller.navigate('settings');
  assert.equal(controller.snapshot().language,'default');
  await controller.setLanguage('en');
  controller.back();
  controller.navigate('settings');
  assert.equal(controller.snapshot().language,'en');
  const save=controller.ports.setLanguage;
  controller.ports.setLanguage=()=>{throw new Error('Language unavailable');};
  await controller.setLanguage('zh-Hant');
  assert.equal(controller.snapshot().language,'en');
  assert.equal(controller.snapshot().error,'Language unavailable');
  controller.ports.setLanguage=save;
  await controller.setLanguage('zh-Hant');
  assert.equal(controller.snapshot().language,'zh-Hant');
  assert.equal(controller.snapshot().error,'');
  await controller.setLanguage('default');
  assert.equal(controller.snapshot().language,'default');
});

test('explicit Chinese script and region survive a system that abbreviates both labels to 中文',()=>{
  const src=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/shell/PangSettingsHome.ets',import.meta.url),'utf8');
  const read=src.match(/private languageDisplay\(\):ResourceStr\{([\s\S]*?)\n  \}/);
  assert.ok(read);
  const label=new Function('preferredLanguageChoice','i18n','$r',read[1]);
  const system={System:{getSystemLanguage:()=> 'zh-Hans-CN',getDisplayLanguage:()=> '中文'}};
  for(const value of ['zh-Hant-TW','zh-Hant','zh-HK','zh-Hans-CN','zh-CN','en-GB']){
    const wanted=preferredLanguageChoice(value);
    const owner={state:{language:value},simulated:false,gallery:false,languageName:()=>wanted};
    assert.equal(label.call(owner,preferredLanguageChoice,system,(k:string)=>k),wanted,value);
  }
  const automatic={state:{language:'default'},simulated:false,gallery:false,languageName:()=> 'default'};
  assert.equal(label.call(automatic,preferredLanguageChoice,system,(k:string)=>k),'中文');
});
