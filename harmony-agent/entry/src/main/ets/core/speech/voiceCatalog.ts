// SpeechVoiceCatalog.kt, SpeechModelCatalog.kt and SpeechVoiceFields.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { TtsEngine } from './providerTts';

export type VoiceGroup=Exclude<TtsEngine,'doubao'>|'doubaoV2'|'doubaoV3'|'doubaoICL';
export function voiceGroup(provider:TtsEngine,model:string):VoiceGroup{
  if(provider!=='doubao')return provider;
  return /icl/i.test(model)?'doubaoICL':/3\.0|v3/i.test(model)?'doubaoV3':'doubaoV2';
}
// MiMo's protocol IDs are fixed across locales. Their visible labels
// and descriptions come from the localized resource tables.
export const mimoBingtang='冰糖';
export const mimoMoli='茉莉';
export const mimoSuda='苏打';
export const mimoBaihua='白桦';
const groups:Record<VoiceGroup,string[]>={
  system:[],
  doubaoICL:[],
  qwen:[
    'Cherry','Serena','Ethan',
    'Chelsie','Momo','Vivian',
    'Moon','Maia','Kai',
    'Nofish','Bella','Katerina',
    'Vincent','Neil','Dylan',
    'Jada',
  ],
  doubaoV2:[
    'zh_female_vv_uranus_bigtts','zh_female_xiaohe_uranus_bigtts','zh_male_m191_uranus_bigtts',
    'zh_male_taocheng_uranus_bigtts','zh_male_liufei_uranus_bigtts','zh_female_qingxinnvsheng_uranus_bigtts',
    'zh_female_cancan_uranus_bigtts','zh_female_tianmeixiaoyuan_uranus_bigtts','zh_female_tianmeitaozi_uranus_bigtts',
    'zh_female_shuangkuaisisi_uranus_bigtts','zh_female_linjianvhai_uranus_bigtts','zh_male_shaonianzixin_uranus_bigtts',
    'zh_male_wennuanahu_uranus_bigtts','zh_male_ruyayichen_uranus_bigtts','zh_male_jieshuoxiaoming_uranus_bigtts',
    'zh_male_shenyeboke_uranus_bigtts',
  ],
  doubaoV3:[
    'multi_female_tuanzi_v3_uranus_bigtts',
    'multi_female_xiaohe_taiwan_v3_uranus_bigtts',
    'multi_male_m191_v3_uranus_bigtts',
    'multi_male_taocheng_v3_uranus_bigtts',
    'multi_female_wenroushunv_v3_uranus_bigtts',
    'multi_female_wenrouxiaoya_v3_uranus_bigtts',
    'multi_female_zhixingnv_v3_uranus_bigtts',
    'multi_male_youyoujunzi_v3_uranus_bigtts',
    'multi_male_yangguangqingnian_v3_uranus_bigtts',
    'multi_male_ruyayichen_v3_uranus_bigtts',
    'multi_male_shenyeboke_v3_uranus_bigtts',
    'multi_female_dacey_v3_uranus_bigtts',
    'multi_male_jamie_v3_uranus_bigtts',
  ],
  gemini:[
    'Kore','Puck','Charon',
    'Aoede','Zephyr','Leda',
    'Sulafat','Achernar',
  ],
  minimax:[
    'female-chengshu','female-tianmei','female-shaonv',
    'female-yujie','male-qn-qingse','male-qn-jingying',
    'Chinese (Mandarin)_Reliable_Executive','Chinese (Mandarin)_News_Anchor',
  ],
  mimo:[
    'mimo_default',mimoBingtang,mimoMoli,
    mimoSuda,mimoBaihua,'Mia',
    'Chloe','Milo','Dean',
  ],
  deepseek:[
    'stella','tide',
  ],
  openai:[
    'alloy','ash','ballad',
    'coral','echo','fable',
    'nova','onyx','sage',
    'shimmer','verse',
  ],
};
export function voicePresets(group:VoiceGroup):string[]{return groups[group].slice();}
export function reconcileVoice(voice:string,previous:VoiceGroup,next:VoiceGroup):string{
  if(previous===next)return voice;
  const current=previous==='doubaoV3'?normalizeDoubaoVoice(voice):voice.trim(),presets=groups[next];
  if(current&&presets.includes(current))return current;
  if(current&&!groups[previous].includes(current))return voice;
  if(previous==='doubaoV2'&&next==='doubaoV3'||previous==='doubaoV3'&&next==='doubaoV2'){
    const index=previous==='doubaoV2'?0:1;
    const related=DOUBAO_PAIRS.find(pair=>pair[index]===current);
    return related?related[1-index]:current;
  }
  return presets[0]||'';
}

// SpeechVoiceCatalog.kt @ 263f2bc56. Never infer a replacement for a discontinued voice.
const DOUBAO_PAIRS=[
  ['zh_female_xiaohe_uranus_bigtts','multi_female_xiaohe_taiwan_v3_uranus_bigtts'],
  ['zh_male_m191_uranus_bigtts','multi_male_m191_v3_uranus_bigtts'],
  ['zh_male_taocheng_uranus_bigtts','multi_male_taocheng_v3_uranus_bigtts'],
  ['zh_male_ruyayichen_uranus_bigtts','multi_male_ruyayichen_v3_uranus_bigtts'],
  ['zh_male_shenyeboke_uranus_bigtts','multi_male_shenyeboke_v3_uranus_bigtts'],
];
export function normalizeDoubaoVoice(voice:string):string{
  const id=voice.trim();
  return id==='multi_female_xiaohe_v3_uranus_bigtts'?'multi_female_xiaohe_taiwan_v3_uranus_bigtts':id;
}
export function needsDoubaoVoiceSelection(voice:string):boolean{
  const id=normalizeDoubaoVoice(voice);
  return !id||groups.doubaoV2.includes(id)||id.endsWith('_v3_uranus_bigtts')&&!groups.doubaoV3.includes(id);
}
