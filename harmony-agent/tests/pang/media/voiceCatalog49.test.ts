// Android SpeechVoiceCatalog.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { allTtsProviders,ttsDefaults } from '../../../entry/src/main/ets/core/speech/providerTts';
import { voiceGroup,voicePresets,reconcileVoice } from '../../../entry/src/main/ets/core/speech/voiceCatalog';

test('Every provider default belongs to its own catalog. ICL has no synthetic presets',()=>{
  const ids=voicePresets('doubaoV3');
  for(const provider of allTtsProviders){
    const config=ttsDefaults()[provider],group=voiceGroup(provider,config.model),names=voicePresets(group);
    ids.push(...names);assert.ok(names.includes(config.voice));
    names.length=0;assert.ok(voicePresets(group).includes(config.voice));
  }
  assert.equal(ids.length,83);assert.equal(new Set(ids).size,83);
  assert.deepEqual(voicePresets('doubaoICL'),[]);
  assert.equal(voiceGroup('doubao','seed-icl-2.0'),'doubaoICL');assert.equal(voiceGroup('doubao','custom-V3'),'doubaoV3');
  assert.equal(voiceGroup('doubao','custom-3.0'),'doubaoV3');assert.equal(voiceGroup('doubao',''),'doubaoV2');
});
test('Doubao generational migration maps voices both ways without overwriting a custom voice',()=>{
  for(const [v2,v3] of [
    ['zh_female_xiaohe_uranus_bigtts','multi_female_xiaohe_taiwan_v3_uranus_bigtts'],
    ['zh_male_m191_uranus_bigtts','multi_male_m191_v3_uranus_bigtts'],
    ['zh_male_taocheng_uranus_bigtts','multi_male_taocheng_v3_uranus_bigtts'],
    ['zh_male_ruyayichen_uranus_bigtts','multi_male_ruyayichen_v3_uranus_bigtts'],
    ['zh_male_shenyeboke_uranus_bigtts','multi_male_shenyeboke_v3_uranus_bigtts'],
  ]){
    assert.equal(reconcileVoice(v2,'doubaoV2','doubaoV3'),v3);
    assert.equal(reconcileVoice(v3,'doubaoV3','doubaoV2'),v2);
    assert.equal(reconcileVoice(v3,'doubaoV2','doubaoV3'),v3);
    assert.equal(reconcileVoice(v2,'doubaoV2','doubaoICL'),'');
  }
  assert.equal(reconcileVoice('user-voice','doubaoV3','doubaoICL'),'user-voice');
  assert.equal(reconcileVoice('custom','doubaoICL','doubaoV2'),'custom');
  assert.equal(reconcileVoice('','doubaoICL','doubaoV2'),ttsDefaults().doubao.voice);
  assert.equal(reconcileVoice(voicePresets('doubaoV3')[3],'doubaoV3','doubaoV2'),'zh_male_taocheng_uranus_bigtts');
  assert.equal(reconcileVoice(voicePresets('doubaoV3')[0],'doubaoV3','doubaoV2'),'multi_female_tuanzi_v3_uranus_bigtts');
  assert.equal(reconcileVoice(ttsDefaults().doubao.voice,'doubaoV2','doubaoV3'),ttsDefaults().doubao.voice);
});
