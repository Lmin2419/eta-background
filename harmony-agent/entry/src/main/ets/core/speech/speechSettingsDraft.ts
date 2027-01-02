// SpeechSettingsStore.kt, SpeechRecognitionScreen.kt and SpeechSynthesisScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {isDoubaoV3} from './doubaoTts';
import {needsDoubaoVoiceSelection} from './voiceCatalog';
import {CloudAccount,CloudSpeechStore,SpeechEngine,cloudReady} from './cloudSpeech';
import {AsrConnection,asrDefaults,connectionFor,changeConnection,isProviderEngine,speechRoot} from './providerAsr';
import {SpeechRenderer,TtsConnection,ttsDefaults,changeTts,ttsModel,ttsRoot,validTts} from './providerTts';
import {QwenAsrConfig,DoubaoAsrConfig,qwenDefaults,doubaoDefaults,copyQwen,copyDoubao} from './realtimeAsr';
import {SpeechBinding,sameBinding,copyBinding} from './boundSpeech';
import type {VoicePreferences} from './voicePreferences';

export interface SpeechFields {
  input:boolean;enabled:boolean;loaded:boolean;binding?:SpeechBinding;
  engine:SpeechEngine;refine:boolean;connection:AsrConnection;
  qwen:QwenAsrConfig;doubao:DoubaoAsrConfig;key:string;international:boolean;silenceMs:number;
  speaker:SpeechRenderer;output:TtsConnection;speed:number;
}
export interface SpeechInputResult {feedback:number;account?:CloudAccount}
type Commit=(patch:Partial<VoicePreferences>)=>Promise<void>;

/** Capture the edited fields before unmount clears them. Validation for a
 * preview and validation for a write must make the same routing decision. */
export class SpeechSettingsDraft {
  private readonly fields:SpeechFields;
  constructor(fields:SpeechFields,private readonly store?:CloudSpeechStore){
    this.fields={...fields,connection:{...fields.connection},output:{...fields.output},
      qwen:copyQwen(fields.qwen,true),doubao:copyDoubao(fields.doubao,true),
      binding:fields.binding?copyBinding(fields.binding):undefined};
  }
  // Activation, account, region and endpoint changes need explicit consent.
  // Keep a first preview disposable even if it stays open for several seconds.
  async allowsAutomatic(current:VoicePreferences):Promise<boolean>{
    const f=this.fields;
    // Recognition off is a local opt-out. Keep it across the next launch
    // without writing any edited provider or credential in the background.
    if(!f.enabled)return f.input&&current.recognition&&current.engine===f.engine;
    if(f.input){
      if(!current.recognition||current.engine!==f.engine)return false;
      if(f.engine==='system')return true;
    }else{
      if(!current.synthesis||(current.tts||'system')!==f.speaker)return false;
      if(f.speaker==='system')return true;
    }
    if(!f.loaded||!this.store)return false;
    const saved=await this.store.read();
    if(f.input){
      if(f.engine==='bound')return !!f.binding&&sameBinding(f.binding,saved.asrBinding);
      if(isProviderEngine(f.engine)){
        const c=connectionFor(saved.asr||asrDefaults(),f.engine);
        return c.key===f.connection.key&&c.baseUrl===f.connection.baseUrl;
      }
      if(f.engine==='doubao'){
        const c=saved.doubaoAsr||doubaoDefaults();
        return c.key===f.doubao.key&&c.baseUrl===f.doubao.baseUrl&&
          c.appId===f.doubao.appId&&c.legacyAuth===f.doubao.legacyAuth;
      }
      return saved.key===f.key&&saved.international===f.international&&
        (saved.qwenAsr||qwenDefaults()).baseUrl===f.qwen.baseUrl;
    }
    if(f.speaker==='bound')return !!f.binding&&sameBinding(f.binding,saved.ttsBinding);
    if(f.speaker==='system')return false;
    const c=(saved.tts||ttsDefaults())[f.speaker];
    return c.key===f.output.key&&c.baseUrl===f.output.baseUrl&&c.appId===f.output.appId&&
      c.international===f.output.international&&c.legacyAuth===f.output.legacyAuth;
  }
  async input():Promise<SpeechInputResult>{
    const f=this.fields;
    if(!f.loaded||!this.store)return {feedback:-1};
    const saved=await this.store.read();
    if(f.engine==='bound'){
      if(!f.binding)return {feedback:-9};
      saved.asrBinding=f.binding;
      try{await this.store.boundInput(saved);}catch(_){return {feedback:-9};}
      return {feedback:1,account:saved};
    }
    if(isProviderEngine(f.engine)){
      if(!speechRoot(f.connection.baseUrl))return {feedback:-4};
      if(f.engine==='openai'&&!f.connection.model.trim())return {feedback:-5};
      saved.asr=changeConnection(saved.asr,f.engine,f.connection);
      const account=await this.store.effective(f.engine,saved);
      return cloudReady(f.engine,account)?{feedback:1,account}:{feedback:-2};
    }
    saved.silenceMs=f.silenceMs;
    if(f.engine==='doubao'){
      if(!speechRoot(f.doubao.baseUrl))return {feedback:-4};
      if(!f.doubao.key.trim())return {feedback:-2};
      if(f.doubao.legacyAuth&&!f.doubao.appId.trim())return {feedback:-8};
      saved.doubaoAsr=f.doubao;
    }else{
      if(f.qwen.baseUrl&&!speechRoot(f.qwen.baseUrl))return {feedback:-4};
      saved.qwenAsr=f.qwen;saved.key=f.key.trim();saved.international=f.international;
    }
    if(!cloudReady(f.engine,saved))return {feedback:f.engine!=='doubao'&&cloudReady('flash',saved)?-3:-2};
    return {feedback:1,account:saved};
  }
  async output():Promise<number>{
    const f=this.fields,c=f.output;
    if(f.speaker==='system')return 1;
    if(!f.loaded||!this.store)return -1;
    if(f.speaker==='bound'){
      if(!f.binding)return -9;
      try{await this.store.boundSpeaker(f.binding);return 1;}catch(_){return -9;}
    }
    if(!ttsRoot(f.speaker,c))return -4;
    if(f.speaker==='doubao'){
      if(isDoubaoV3(c.model)){
        if(needsDoubaoVoiceSelection(c.voice))return -10;
      }else if(c.legacyAuth&&!c.appId?.trim())return -8;
    }
    if(!ttsModel(f.speaker,c)&&f.speaker!=='deepseek')return -6;
    if(!c.voice.trim())return -7;
    return validTts(f.speaker,await this.store.effectiveTts(f.speaker,c))?1:-2;
  }
  async persist(commit:Commit):Promise<number>{
    const f=this.fields;
    if(f.input){
      if(f.enabled&&f.engine!=='system'){
        const result=await this.input(),account=result.account;
        if(!account||!this.store)return result.feedback;
        if(f.engine==='bound')await this.store.save({asrBinding:account.asrBinding});
        else if(isProviderEngine(f.engine)){
          // An inherited provider credential is for the request only.
          await this.store.save({asr:changeConnection(account.asr,f.engine,f.connection)});
        }else if(f.engine==='doubao')await this.store.save({doubaoAsr:account.doubaoAsr,silenceMs:f.silenceMs});
        else await this.store.save({key:account.key,international:f.international,qwenAsr:account.qwenAsr,silenceMs:f.silenceMs});
      }
      await commit({recognition:f.enabled,engine:f.engine,refineTranscript:f.refine});
    }else{
      if(f.enabled&&f.speaker!=='system'){
        const status=await this.output();
        if(status<0||!this.store)return status;
        if(f.speaker==='bound')await this.store.save({ttsBinding:f.binding});
        else await this.store.save({tts:changeTts((await this.store.read()).tts,f.speaker,f.output)});
      }
      await commit({synthesis:f.enabled,tts:f.speaker,speed:f.speed});
    }
    return 1;
  }
}

type Write=()=>Promise<void>;
type Capture=()=>Write;
export class SpeechSaveQueue {
  private pending?:Capture;
  private timer?:ReturnType<typeof setTimeout>;
  private tail:Promise<void>=Promise.resolve();
  schedule(capture:Capture):void{
    this.pending=capture;
    clearTimeout(this.timer);
    this.timer=setTimeout(()=>{void this.flush();},600);
  }
  flush(capture?:Capture):Promise<void>{
    clearTimeout(this.timer);this.timer=undefined;
    const next=capture||this.pending;
    this.pending=undefined;
    if(!next)return this.tail;
    // Capture now, even if an earlier asset write has not finished.
    const write=next();
    this.tail=this.tail.then(write,write);
    return this.tail;
  }
}

// EtaFormField.kt and SpeechOssScreen.kt @ 263f2bc56.
export function stackSpeechLabel(controlId:string,fontScale:number):boolean{
  return controlId==='speech-oss-endpoint'||fontScale>1.3;
}

// Android's 17sp body grows to about 20sp in SpeechOssLayoutTest at 130%.
// Keep the same type hierarchy at 200% as the other Android settings pages.
export function speechFormLength(base:number,style:number,scale:number):string{
  if(!Number.isFinite(scale)||scale<=1)return base+'fp';
  const medium=style===30?30:20;
  const large=style===30?36.25:29;
  const size=scale<=1.3?style+(scale-1)*(medium-style)/0.3:
    scale<2?medium+(scale-1.3)*(large-medium)/0.7:large*scale/2;
  return base*size/style+'vp';
}
