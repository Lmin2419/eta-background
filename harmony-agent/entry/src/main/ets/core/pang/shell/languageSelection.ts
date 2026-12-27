// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/LanguagePreference.kt
// and data/repository/LanguageSettingsRepository.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type PangSupportedLanguage='default'|'en'|'zh-Hans'|'zh-Hant';

// Android matches language and script, not the exact locale's region tag.
// This app offers only these three languages plus the system preference.
export function preferredLanguageChoice(raw:string):PangSupportedLanguage {
  const tag=raw.trim().toLowerCase();
  const parts=tag.split('-');
  if(parts[0]==='en'){
    const script=parts.find(part=>/^[a-z]{4}$/.test(part));
    return !script||script==='latn'?'en':'default';
  }
  if(parts[0]!=='zh')return 'default';
  const script=parts.find(part=>/^[a-z]{4}$/.test(part));
  if(script)return script==='hant'?'zh-Hant':script==='hans'?'zh-Hans':'default';
  const region=parts[1];
  return region==='tw'||region==='hk'||region==='mo'?'zh-Hant':'zh-Hans';
}

export function preferredLanguageIndex(raw:string):number {
  switch(preferredLanguageChoice(raw)){
    case 'en':return 1;
    case 'zh-Hans':return 2;
    case 'zh-Hant':return 3;
    default:return 0;
  }
}

export function languageChoiceAt(index:number):PangSupportedLanguage|null {
  switch(index){
    case 0:return 'default';
    case 1:return 'en';
    case 2:return 'zh-Hans';
    case 3:return 'zh-Hant';
    default:return null;
  }
}
