// SpeechVoiceCatalog.kt, SpeechModelCatalog.kt and SpeechVoiceFields.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TtsEngine } from './providerTts';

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
    'multi_female_vv_v3_uranus_bigtts','multi_female_xiaohe_v3_uranus_bigtts','multi_female_tuanzi_v3_uranus_bigtts',
    'multi_female_dacey_v3_uranus_bigtts','multi_male_alex_v3_uranus_bigtts',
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
  const current=voice.trim(),presets=groups[next];
  if(current&&presets.includes(current))return current;
  if(current&&!groups[previous].includes(current))return voice;
  // Only the two like-for-like presets are mapped by Android. A user-defined
  // voice must never be silently replaced on changing the selected generation.
  const related=[
    ['zh_female_vv_uranus_bigtts','multi_female_vv_v3_uranus_bigtts'],
    ['zh_female_xiaohe_uranus_bigtts','multi_female_xiaohe_v3_uranus_bigtts']
  ];
  for(const [v2,v3] of related){
    if(previous==='doubaoV2'&&next==='doubaoV3'&&current===v2)return v3;
    if(previous==='doubaoV3'&&next==='doubaoV2'&&current===v3)return v2;
  }
  return presets[0]||'';
}
