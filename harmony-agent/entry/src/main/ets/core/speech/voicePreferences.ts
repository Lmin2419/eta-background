import { SpeechRenderer,allTtsProviders } from './providerTts';
import { SpeechEngine } from './cloudSpeech';
// Adapted from data/model/SpeechSettings.kt and data/repository/SpeechSettingsRepository.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationStorage } from '../conversations';

export interface VoicePreferences {
  recognition:boolean;
  refineTranscript?:boolean;
  engine:SpeechEngine;
  synthesis:boolean;
  tts?:SpeechRenderer;
  speed:number;
  autoSpeak:boolean;
  // Independent from autoSpeak, which applies only to spoken questions.
  // Preserve the earlier silent behavior for typed chat on upgrade.
  chatAutoSpeak?:boolean;
  continuous:boolean;
}
export function voiceDefaults():VoicePreferences {
  return {engine:'system',recognition:true,synthesis:false,speed:1,autoSpeak:false,continuous:true};
}
function validated(value:VoicePreferences):VoicePreferences {
  if(!value||value.engine!==undefined&&!['system','bound','file','flash','qwenRealtime','doubao','deepseek','mimo','openai'].includes(value.engine)||typeof value.recognition!=='boolean'||typeof value.synthesis!=='boolean'||typeof value.autoSpeak!=='boolean'||
    typeof value.continuous!=='boolean'||!Number.isFinite(value.speed)||value.speed<0.5||value.speed>2)throw Error('speech preferences');
  if(value.chatAutoSpeak!==undefined&&typeof value.chatAutoSpeak!=='boolean')throw Error('speech preferences');
  if(value.refineTranscript!==undefined&&typeof value.refineTranscript!=='boolean')throw Error('speech preferences');
  if(value.tts!==undefined&&value.tts!=='system'&&value.tts!=='bound'&&!allTtsProviders.includes(value.tts))throw Error('speech preferences');
  return {...(value.chatAutoSpeak?{chatAutoSpeak:true}:{}),...(value.refineTranscript?{refineTranscript:true}:{}),...(value.tts&&value.tts!=='system'?{tts:value.tts}:{}),engine:value.engine||'system',recognition:value.recognition,synthesis:value.synthesis,speed:value.speed,autoSpeak:value.autoSpeak,continuous:value.continuous};
}
export class VoicePreferencesRepository {
  private settings=voiceDefaults();
  private loaded=false;
  private loading:Promise<void>|null=null;
  private pending:Promise<void>=Promise.resolve();
  // SpeechSettingsStore.leaving @ 263f2bc56. A write can still be waiting for
  // the credential store and may not have reached save() at the time we leave.
  private leaving:Promise<void>=Promise.resolve();
  trackPageWrite(write:Promise<void>):void{
    this.leaving=Promise.all([this.leaving,write.catch(()=>{})]).then(()=>{});
  }
  async afterPageWrites():Promise<void>{
    let latest:Promise<void>;
    do{latest=this.leaving;await latest;}while(latest!==this.leaving);
    await this.pending;
  }
  constructor(private storage:ConversationStorage){}
  snapshot():VoicePreferences {return {...this.settings};}
  get ready():boolean{return this.loaded;}
  async load():Promise<void>{
    if(!this.loading)this.loading=(async()=>{
      const raw=await this.storage.read();
      if(raw)this.settings=validated(JSON.parse(raw));
      this.loaded=true;
    })().catch(()=>{this.loading=null;throw Error('speech preferences');});
    await this.loading;
  }
  save(changes:Partial<VoicePreferences>):Promise<void>{
    const patch={...changes};
    const operation=this.pending.then(async()=>{
      if(!this.loaded)throw Error('speech preferences');
      const next=validated({...this.settings,...patch});
      await this.storage.write(JSON.stringify(next));
      this.settings=next;
    });
    this.pending=operation.catch(()=>{});
    return operation;
  }
}

// ui/voice/SpeechTtsProviderFields.kt @ bc97071. Preserve a previously
// saved non-preset value, including speeds written by the old slider.
export function speechSpeedChoices(current:number):number[]{
  const rates=[0.5,0.75,1,1.25,1.5,2];
  if(Number.isFinite(current)&&current>=0.5&&current<=2&&!rates.includes(current)){
    rates.push(current);
    rates.sort((left:number,right:number)=>left-right);
  }
  return rates;
}

export function speechSpeedLabel(speed:number):string{
  return (Number.isInteger(speed)?speed.toFixed(1):String(speed))+'×';
}
