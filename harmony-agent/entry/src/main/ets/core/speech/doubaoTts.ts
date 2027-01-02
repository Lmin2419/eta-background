// Ported from agent/voice/DoubaoV3SpeechSynthesis.kt, data/model/SpeechSettings.kt
// and data/provider/SpeechModelCatalog.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { speechRoot } from './providerAsr';
import type { TtsConnection,TtsRequest } from './providerTts';
import type { SpeechOutput } from './realtimeTts';
import { normalizeDoubaoVoice,needsDoubaoVoiceSelection } from './voiceCatalog';
import { utf8Size } from '../eta/searchSuggestionsBudget';

export const DOUBAO_TTS_3='doubao-seed-tts-3.0';
const OLD_HOST='https://openspeech.bytedance.com',NEW_HOST='https://voice.cn-beijing.volces.com';
export function doubaoModel(model:string):string{
  const id=model.trim();
  return id.toLowerCase()==='seed-tts-3.0'?DOUBAO_TTS_3:id||'seed-tts-2.0';
}
export function isDoubaoV3(model:string):boolean{return /^(?:doubao|dola)-seed-tts-3/i.test(doubaoModel(model));}
export function doubaoRoot(base:string,model:string):string{
  const raw=base.trim().replace(/\/+$/,'');
  if(!raw||raw.toLowerCase()===OLD_HOST||raw.toLowerCase()===NEW_HOST)return isDoubaoV3(model)?NEW_HOST:OLD_HOST;
  return speechRoot(raw);
}
export function normalizeDoubao(config:TtsConnection):TtsConnection{
  const model=config.model.trim()?doubaoModel(config.model):'';
  const baseUrl=doubaoRoot(config.baseUrl,model)||config.baseUrl;
  if(!isDoubaoV3(model))return {...config,baseUrl,model};
  return {...config,baseUrl,model,subModel:'',voice:normalizeDoubaoVoice(config.voice)};
}

function address(config:TtsConnection,id:string,stream:boolean):{url:string;headers:Record<string,string>}{
  const base=doubaoRoot(config.baseUrl,config.model),voice=normalizeDoubaoVoice(config.voice);
  if(!base||!isDoubaoV3(config.model)||!id||!/^[a-zA-Z0-9-]+$/.test(id)||!/^[!-~]+$/.test(config.key)||
    !/^[!-~]+$/.test(doubaoModel(config.model))||/[\u0000-\u001f\u007f]/.test(voice)||voice==='.'||voice==='..')throw Error('tts configuration');
  if(needsDoubaoVoiceSelection(voice))throw Error('tts doubao voice_not_found');
  const url=(stream?base.replace(/^https:/i,'wss:'):base)+'/api/v3/text-to-speech/'+encodeURIComponent(voice)+'/streaming'+(stream?'-input':'');
  return {url,headers:{'X-Api-Key':config.key,'X-Request-Id':id}};
}
function format(config:TtsConnection):object{
  return {model_id:doubaoModel(config.model),output_format:{format:'pcm',sample_rate:24000},enable_subtitle:false};
}
export function doubaoV3Request(config:TtsConnection,text:string,id:string):TtsRequest{
  const {url,headers}=address(config,id,false);
  headers['Content-Type']='application/json; charset=utf-8';
  return {url,headers,body:JSON.stringify({text,...format(config)}),sse:false,ndjson:true,doubaoV3:true};
}
export function doubaoV3Socket(config:TtsConnection,id:string):{url:string;headers:Record<string,string>}{
  return address(config,id,true);
}

// Classify only known codes. No body, service message, URL or key enters an exception.
interface ProviderFailure {code?:string|number;type?:string}
interface Event {event?:string;audio?:string;is_final?:boolean;reason?:string;error?:ProviderFailure;code?:number;header?:{code?:number}}
function failure(error?:ProviderFailure,status=0):string{
  const code=typeof error?.code==='string'?error.code.trim():'',type=error?.type;
  if(['invalid_api_key','missing_api_key','invalid_authorization_header','unauthorized'].includes(code))return 'invalid_api_key';
  if(['voice_access_denied','model_access_denied','insufficient_credits','voice_not_found','model_not_found'].includes(code))return code;
  if(code==='forbidden'||code==='insufficient_permissions')return 'permission_denied '+code;
  if(code==='invalid_voice_id')return 'voice_not_found';
  if(code==='unsupported_model')return 'model_not_found';
  if(code==='rate_limit_exceeded'||code==='concurrent_limit_exceeded')return 'rate_limited';
  if(['invalid_parameters','missing_required_field','invalid_voice_settings','invalid_output_format','text_too_long',
    'empty_text','invalid_text','bad_request','malformed_json','invalid_content_type','request_too_large'].includes(code))return 'invalid_params_code '+code;
  if(type==='authentication_error'||type==='authorization_error'||status===401||status===403)return 'auth';
  if(type==='payment_required'||status===402)return 'insufficient_credits';
  if(type==='rate_limit_error'||status===429)return 'rate_limited';
  return 'server';
}
export function doubaoLegacyFailure(code:number):string{
  if(code===45000030)return 'tts doubao resource_not_granted';
  if(code===45000000)return 'tts doubao voice_permission_denied';
  if(code===55000000)return 'tts doubao speaker_mismatch';
  return 'tts service';
}
export function doubaoHttpFailure(status:number,body:string,v3:boolean):string{
  let parsed:Event|undefined;
  const snippet=body.slice(0,8192);
  if(utf8Size(snippet)<=8192)try{parsed=JSON.parse(snippet) as Event;}catch(_){}
  if(v3&&(parsed?.error||parsed?.event==='error'))return 'tts doubao '+failure(parsed.error,status);
  const numeric=Number(parsed?.header?.code||parsed?.code);
  if(numeric&&Number.isSafeInteger(numeric))return doubaoLegacyFailure(numeric);
  return 'tts doubao '+failure(undefined,status);
}
export function allowTtsFallback(produced:boolean,code:string):boolean{
  return !produced&&code!=='tts configuration'&&code!=='tts cancelled'&&
    !/^tts http (?:401|402|403|429)$/.test(code)&&
    !/^tts doubao (?!server$|speaker_mismatch$)/.test(code);
}
const FINAL='TTS_STREAM_FINAL_REASON_CLOSED';
const MAX_JSON=2*1024*1024;
export class DoubaoV3Decoder {
  private bytes=0;
  private complete=false;
  private sent=false;
  private remainder=-1;
  constructor(private decode:(raw:string)=>Uint8Array,private stream=false){}
  open(config:TtsConnection,sessionId:string):string{
    return JSON.stringify({event:'init',session_id:sessionId,...format(config)});
  }
  get finished():boolean{return this.complete;}
  receive(line:string,chunks:string[]=[]):SpeechOutput{
    if(this.complete||!line.trim())return {};
    if(utf8Size(line)>MAX_JSON)throw Error('tts audio');
    let event:Event;
    try{event=JSON.parse(line) as Event;}catch(_){throw Error('tts event');}
    if(!event||typeof event!=='object'||Array.isArray(event))throw Error('tts event');
    if(event.event==='error')throw Error('tts doubao '+failure(event.error));
    if(event.event==='ready'&&this.stream&&!this.sent){
      const texts=chunks.filter(part=>part.trim());
      if(!texts.length)throw Error('tts empty');
      this.sent=true;
      return {write:[...texts.map(content=>JSON.stringify({event:'text',content})),JSON.stringify({event:'close'})]};
    }
    if(event.event==='audio'&&event.audio){
      if(this.stream&&!this.sent||typeof event.audio!=='string'||!/^[A-Za-z0-9+/]+={0,2}$/.test(event.audio)||
          event.audio.length%4===1)throw Error('tts encoding');
      let pcm:Uint8Array;
      try{pcm=this.decode(event.audio);}catch(_){throw Error('tts encoding');}
      this.bytes+=pcm.length;
      if(!pcm.length||this.bytes>24000*2*(this.stream?1200:180))throw Error('tts audio');
      if(this.remainder>=0){
        const join=new Uint8Array(pcm.length+1);
        join[0]=this.remainder;join.set(pcm,1);pcm.fill(0);pcm=join;this.remainder=-1;
      }
      if(pcm.length%2){this.remainder=pcm[pcm.length-1];pcm=pcm.subarray(0,pcm.length-1);}
      return pcm.length?{audio:pcm}:{};
    }
    if(event.event==='final'&&event.is_final===true&&event.reason===FINAL){
      if(!this.bytes||this.remainder>=0)throw Error('tts incomplete');
      this.complete=true;return {complete:true};
    }
    return {};
  }
}
export function doubaoV3Audio(raw:string,decode:(data:string)=>Uint8Array):Uint8Array{
  const decoder=new DoubaoV3Decoder(decode),frames:Uint8Array[]=[];
  let size=0;
  try{
    for(const line of raw.split(/\r?\n/)){
      const update=decoder.receive(line);
      if(update.audio){frames.push(update.audio);size+=update.audio.length;}
      if(update.complete)break;
    }
    if(!decoder.finished)throw Error('tts incomplete');
    const pcm=new Uint8Array(size);
    let offset=0;
    for(const frame of frames){pcm.set(frame,offset);offset+=frame.length;}
    return pcm;
  }finally{for(const frame of frames)frame.fill(0);}
}
