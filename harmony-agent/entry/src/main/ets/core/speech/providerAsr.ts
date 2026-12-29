// Adapted from SpeechAsrProviderFields.kt, SpeechSettings.kt, SpeechProtocol.kt, MimoSpeechRecognition.kt,
// DeepSeekSpeechRecognition.kt and OpenAiCompatibleSpeechRecognition.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ProfileRepository } from '../profiles';
import type { SpeechCrypto, SpeechEngine, SpeechHttp } from './cloudSpeech';

export type AsrProvider='mimo'|'deepseek'|'openai';
export interface AsrConnection { baseUrl:string; key:string; model:string; language:string }
export interface AsrConnections { mimo:AsrConnection; deepseek:AsrConnection; openai:AsrConnection }
export function isProviderEngine(engine:SpeechEngine):engine is AsrProvider{
  return engine==='mimo'||engine==='deepseek'||engine==='openai';
}
export function asrDefaults():AsrConnections{
  return {
    mimo:{baseUrl:'https://api.xiaomimimo.com/v1',key:'',model:'mimo-v2.5-asr',language:'auto'},
    deepseek:{baseUrl:'https://api.deepseek.com',key:'',model:'',language:''},
    openai:{baseUrl:'https://api.openai.com/v1',key:'',model:'gpt-transcribe',language:''}
  };
}
export function speechRoot(value:string):string{
  if(typeof value!=='string')return '';
  const base=value.trim().replace(/\/+$/,'');
  const parts=/^https:\/\/(\[[a-f0-9:]+\]|[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?)(?::([0-9]{1,5}))?(?:\/[^\\\s?#]*)?$/i.exec(base);
  if(!parts||parts[1].includes('..')||(parts[2]&&(+parts[2]===0||+parts[2]>65535)))return '';
  return base;
}
export function validConnection(type:AsrProvider,value:AsrConnection,requireKey=true):boolean{
  return !!value&&!!speechRoot(value.baseUrl)&&typeof value.key==='string'&&
    ((!value.key&&!requireKey)||/^[!-~]+$/.test(value.key))&&typeof value.model==='string'&&typeof value.language==='string'&&
    !/[\r\n]/.test(value.model+value.language)&&(type!=='openai'||!!value.model.trim())&&
    (type!=='mimo'||['auto','zh','en'].includes(value.language));
}
/** A saved model key can only be reused at its own origin. Never include
 * inherited keys in a credential rotation or in the settings form. */
export async function deepSeekAsrKey(profiles?:ProfileRepository):Promise<string>{
  if(!profiles)return '';
  const profile=profiles.document.profiles.find(p=>p.id==='builtin-deepseek'&&p.isBuiltIn&&
    /^https:\/\/api\.deepseek\.com(\/|$)/i.test(speechRoot(p.baseUrl))&&p.hasApiKey);
  return profile?await profiles.key(profile):'';
}
export async function activeConnection(engine:AsrProvider,config:AsrConnection,profiles?:ProfileRepository):Promise<AsrConnection>{
  if(engine==='deepseek'&&!config.key&&speechRoot(config.baseUrl).toLowerCase()==='https://api.deepseek.com')
    return {...config,key:await deepSeekAsrKey(profiles)};
  return config;
}
function multipart(config:AsrConnection,openai:boolean,wav:Uint8Array,crypto:SpeechCrypto,boundary:string):Uint8Array{
  const header=crypto.encode('--'+boundary+'\r\nContent-Disposition: form-data; name="file"; filename="speech.wav"\r\nContent-Type: audio/wav\r\n\r\n');
  const field=(name:string,value:string)=>'\r\n--'+boundary+'\r\nContent-Disposition: form-data; name="'+name+'"\r\n\r\n'+value;
  let form='';
  if(openai){
    form=field('model',config.model.trim())+field('response_format','json');
    if(config.language.trim())form+=field('language',config.language.trim());
  }
  const end=crypto.encode(form+'\r\n--'+boundary+'--\r\n'),body=new Uint8Array(header.length+wav.length+end.length);
  body.set(header);body.set(wav,header.length);body.set(end,header.length+wav.length);
  return body;
}
export async function providerTranscript(engine:AsrProvider,config:AsrConnection,wav:Uint8Array,
  crypto:SpeechCrypto,http:SpeechHttp,uuid:()=>string):Promise<string>{
  if(!validConnection(engine,config))throw Error('speech configuration');
  const headers:Record<string,string>={Authorization:'Bearer '+config.key};
  const root=speechRoot(config.baseUrl);
  let raw:string;
  if(engine==='mimo'){
    if(Math.ceil(wav.length/3)*4>10000000)throw Error('audio length');
    headers['Content-Type']='application/json; charset=utf-8';
    const audio={type:'input_audio',input_audio:{data:'data:audio/wav;base64,'+crypto.base64(wav)}};
    raw=await http.send('POST',root+'/chat/completions',headers,JSON.stringify({
      model:config.model.trim()||'mimo-v2.5-asr',stream:false,messages:[{role:'user',content:[audio]}],asr_options:{language:config.language}}));
  }else{
    const openai=engine==='openai',boundary='pang-'+uuid();
    if(wav.length>(openai?25:8)*1024*1024)throw Error('audio length');
    headers['Content-Type']='multipart/form-data; boundary='+boundary;
    const body=multipart(config,openai,wav,crypto,boundary);
    try{raw=await http.send('POST',root+(openai?'/audio/transcriptions':'/v1/tools/asr'),headers,body);}
    finally{body.fill(0);}
  }
  let result;
  try{result=JSON.parse(raw);}catch(_){throw Error('speech result');}
  if(result?.error!=null)throw Error('speech provider');
  if(engine!=='mimo'){
    if(typeof result?.text!=='string')throw Error('speech result');
    return result.text.trim();
  }
  const choice=result?.choices?.[0];
  if(!choice)throw Error('speech missing');
  if(choice.finish_reason==='length')throw Error('speech incomplete');
  if(choice.finish_reason==='content_filter')throw Error('speech filtered');
  if(choice.finish_reason!=='stop')throw Error('speech abnormal');
  if(typeof choice.message?.content!=='string')throw Error('speech result');
  return choice.message.content.trim();
}
export function connectionFor(all:AsrConnections,engine:SpeechEngine):AsrConnection{
  return isProviderEngine(engine)?all[engine]:all.mimo;
}
export function changeConnection(all:AsrConnections|undefined,engine:SpeechEngine,value:AsrConnection):AsrConnections{
  const source=all||asrDefaults();
  return isProviderEngine(engine)?{...source,[engine]:{...value}}:source;
}
