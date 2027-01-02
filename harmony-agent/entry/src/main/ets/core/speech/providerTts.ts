// Adapted from SpeechTtsProviderFields.kt, SpeechSettings.kt, SpeechModelCatalog.kt,
// SpeechText.kt and agent/voice/{Gemini,MiniMax,Mimo,DeepSeek,OpenAiCompatible}SpeechSynthesis.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {doubaoModel,doubaoRoot,isDoubaoV3,doubaoV3Request,doubaoLegacyFailure} from './doubaoTts';
import {needsDoubaoVoiceSelection} from './voiceCatalog';
import type { ProfileRepository } from '../profiles';
import { deepSeekAsrKey, speechRoot } from './providerAsr';

export type TtsProvider='qwen'|'doubao'|'gemini'|'minimax'|'mimo'|'deepseek'|'openai';
export type TtsEngine='system'|TtsProvider;
export type SpeechRenderer=TtsEngine|'bound';
// The five profiles required by the first version of the encrypted TTS record.
export const ttsProviders:TtsProvider[]=['gemini','minimax','mimo','deepseek','openai'];
export const allTtsProviders:TtsProvider[]=['qwen','doubao',...ttsProviders];
export interface TtsConnection {
  international?:boolean;
  legacyAuth?:boolean;
  appId?:string;
  subModel?:string;
  streamModel?:string;
  baseUrl:string;
  key:string;
  model:string;
  voice:string;
  style:string;
  speed:number;
  filterMarkdown:boolean;
}
export type TtsConnections=Record<TtsProvider,TtsConnection>;
export function ttsDefaults():TtsConnections{
  const base=(baseUrl:string,model:string,voice:string):TtsConnection=>
    ({baseUrl,model,voice,key:'',style:'',speed:1,filterMarkdown:true});
  return {
    qwen:{...base('','qwen3-tts-flash','Cherry'),international:false,streamModel:''},
    doubao:{...base('https://openspeech.bytedance.com','seed-tts-2.0','zh_female_vv_uranus_bigtts'),legacyAuth:false,appId:'',subModel:''},
    gemini:base('https://generativelanguage.googleapis.com','gemini-3.8-flash-tts','Kore'),
    minimax:base('https://api.minimax.cn','speech-2.8-turbo','female-chengshu'),
    mimo:base('https://api.xiaomimimo.com/v1','mimo-v2.5-tts','mimo_default'),
    deepseek:base('https://api.deepseek.com','','stella'),
    openai:base('https://api.openai.com/v1','gpt-4o-mini-tts','alloy')
  };
}
export function ttsRoot(provider:TtsEngine,config:TtsConnection):string{
  if(provider==='qwen'&&typeof config.baseUrl==='string'&&!config.baseUrl.trim())
    return config.international?'https://dashscope-intl.aliyuncs.com':'https://dashscope.aliyuncs.com';
  if(provider==='doubao')return doubaoRoot(config.baseUrl,config.model);
  return speechRoot(config.baseUrl);
}
export function ttsModel(provider:TtsEngine,config:TtsConnection):string{
  return provider==='doubao'?doubaoModel(config.model):config.model.trim()||(provider==='qwen'?'qwen3-tts-flash':'');
}
export function ttsStyle(provider:TtsEngine,model:string):boolean{
  return provider==='gemini'||provider==='mimo'||provider==='openai'&&!['tts-1','tts-1-hd'].includes(model.trim());
}
export function ttsSpeed(provider:TtsEngine):boolean{
  return provider==='minimax'||provider==='openai';
}
export function validTts(provider:TtsProvider,value:TtsConnection,requireKey=true):boolean{
  if(!value||typeof value.baseUrl!=='string'||typeof value.model!=='string')return false;
  const clean=(field:string|undefined)=>field===undefined||typeof field==='string'&&!/[\r\n]/.test(field);
  if(provider==='qwen'&&(typeof value.international!=='boolean'||!clean(value.streamModel)))return false;
  if(provider==='doubao'&&(typeof value.legacyAuth!=='boolean'||!clean(value.appId)||!clean(value.subModel)||
    requireKey&&isDoubaoV3(value.model)&&(typeof value.voice!=='string'||needsDoubaoVoiceSelection(value.voice))||
    !isDoubaoV3(value.model)&&value.legacyAuth&&!/^[!-~]+$/.test((value.appId||'').trim())||!/^[!-~]+$/.test(ttsModel(provider,value))))return false;
  return !!ttsRoot(provider,value)&&typeof value.key==='string'&&(!requireKey&&!value.key||/^[!-~]+$/.test(value.key))&&
    (provider==='deepseek'||!!ttsModel(provider,value))&&typeof value.voice==='string'&&!!value.voice.trim()&&
    !/[\r\n]/.test(value.voice+value.model)&&typeof value.style==='string'&&typeof value.filterMarkdown==='boolean'&&
    value.style.length<=500&&Number.isFinite(value.speed)&&
    (provider==='openai'?value.speed>=0.25&&value.speed<=4:value.speed>=0.5&&value.speed<=2);
}
export async function activeTts(provider:TtsProvider,config:TtsConnection,profiles?:ProfileRepository):Promise<TtsConnection>{
  if(provider==='deepseek'&&!config.key&&speechRoot(config.baseUrl).toLowerCase()==='https://api.deepseek.com')
    return {...config,key:await deepSeekAsrKey(profiles)};
  return config;
}
export function ttsChunks(text:string):string[]{
  const result:string[]=[];
  let rest=text.trim();
  while(rest){
    let end=Math.min(rest.length,500);
    if(end<rest.length){
      let last=end-1;
      while(last>=end/2&&!('。！？.!?；;\n'.includes(rest.charAt(last))))last--;
      if(last>=end/2)end=last+1;
      if(/[\ud800-\udbff]/.test(rest.charAt(end-1)))end--;
    }
    result.push(rest.slice(0,end));rest=rest.slice(end).trimStart();
  }
  return result;
}
export interface TtsRequest {doubaoV3?:boolean;chatAudio?:boolean;url:string; headers:Record<string,string>; body:string; sse:boolean; ndjson?:boolean}
export function ttsRequest(provider:TtsProvider,config:TtsConnection,text:string,requestId='',connectId=''):TtsRequest{
  if(!validTts(provider,config)||!text.trim())throw Error('tts configuration');
  const base=ttsRoot(provider,config),key=config.key,model=ttsModel(provider,config),voice=config.voice.trim(),style=config.style.trim();
  const post=(path:string,body:object,sse:boolean):TtsRequest=>{
    const headers:Record<string,string>={'Content-Type':'application/json'};
    if(provider==='gemini')headers['x-goog-api-key']=key;
    else headers.Authorization='Bearer '+key;
    if(sse)headers.Accept='text/event-stream';
    return {url:base+path,headers,body:JSON.stringify(body),sse};
  };
  if(provider==='qwen'){
    const request=post('/api/v1/services/aigc/multimodal-generation/generation',{model,input:{text,voice,language_type:'Auto'}},true);
    request.headers['X-DashScope-SSE']='enable';
    return request;
  }
  if(provider==='doubao'){
    if(isDoubaoV3(model))return doubaoV3Request(config,text,requestId);
    if(!/^[a-zA-Z0-9-]+$/.test(requestId)||!/^[a-zA-Z0-9-]+$/.test(connectId)||requestId===connectId)throw Error('tts identifiers');
    const headers:Record<string,string>={'Content-Type':'application/json; charset=utf-8','X-Api-Resource-Id':model,
      'X-Api-Request-Id':requestId,'X-Api-Connect-Id':connectId};
    if(config.legacyAuth){
      headers['X-Api-App-Key']=config.appId!.trim();
      headers['X-Api-Access-Key']=key;
    }else headers['X-Api-Key']=key;
    const subModel=config.subModel?.trim();
    return {url:base+'/api/v3/tts/unidirectional',headers,sse:false,ndjson:true,
      body:JSON.stringify({req_params:{text,speaker:voice,audio_params:{format:'pcm',sample_rate:24000},...(subModel?{model:subModel}:{})}})};
  }
  if(provider==='gemini'){
    const content={type:'text',text,...(style?{annotations:[{type:'speech_metadata',style}]}:{})};
    return post('/v1beta/interactions',{model,input:[{type:'user_input',content:[content]}],
      response_format:{type:'audio',mime_type:'audio/l16',sample_rate:24000},generation_config:{speech_config:[{voice}]},
      stream:true,store:false},true);
  }
  if(provider==='minimax')return post('/v1/t2a_v2',{model,text,stream:true,stream_options:{exclude_aggregated_audio:true},
    voice_setting:{voice_id:voice,speed:config.speed,vol:1,pitch:0},audio_setting:{format:'pcm',sample_rate:24000,channel:1},
    text_normalization_mode:'basic'},true);
  if(provider==='mimo'){
    const messages=style?[{role:'user',content:style}]:[];
    messages.push({role:'assistant',content:text});
    return post('/chat/completions',{model,messages,stream:true,audio:{format:'pcm16',voice}},true);
  }
  if(provider==='deepseek')return post('/v1/tools/tts',{text,voice_id:voice,format:'pcm',filter_markdown:config.filterMarkdown},false);
  return post('/audio/speech',{model,input:text,voice,response_format:'pcm',...(config.speed!==1?{speed:config.speed}:{}),
    ...(ttsStyle(provider,model)&&style?{instructions:style}:{})},false);
}

function hexAudio(value:string):Uint8Array{
  if(typeof value!=='string'||value.length%2||!/^[0-9a-f]+$/i.test(value))throw Error('tts encoding');
  const bytes=new Uint8Array(value.length/2);
  for(let i=0;i<bytes.length;i++)bytes[i]=parseInt(value.slice(i*2,i*2+2),16);
  return bytes;
}
interface AudioEvent {
  code?:number|string;status_code?:number;
  output?:{audio?:{data?:string};finish_reason?:string};
  error?:{status?:string};
  event_type?:string;
  interaction?:{status?:string};
  delta?:{type?:string;mime_type?:string;sample_rate?:number;channels?:number;data?:string};
  base_resp?:{status_code:number};
  data?:{status:number;audio?:string};
  choices?:Array<{finish_reason?:string|null;delta?:{audio?:{data?:string}}}>;
}

/** Never send an HTTP error body to the audio renderer. SSE providers also
 * require an explicit completion marker and a whole signed 16-bit last sample. */
export function ttsAudio(provider:TtsProvider,contentType:string,body:string|Uint8Array,decode:(value:string)=>Uint8Array):Uint8Array{
  if(provider==='deepseek'||provider==='openai'){
    if(typeof body==='string'||!body.length||body.length%2||/^(application\/.*json|text\/)/i.test(contentType.trim()))
      throw Error('tts audio');
    return body;
  }
  if(typeof body!=='string')throw Error('tts audio');
  let complete=false,size=0;
  const audio:Uint8Array[]=[];
  for(const frame of body.replace(/\r\n?/g,'\n').split(provider==='doubao'?/\n/:/\n\n+/)){
    if(complete)break;
    const lines=frame.split('\n');
    const event=lines.find(line=>line.startsWith('event:'))?.slice(6).trim();
    const data=provider==='doubao'?frame.trim():lines.filter(line=>line.startsWith('data:')).map(line=>line.slice(5).trimStart()).join('\n').trim();
    if(!data)continue;
    if(data==='[DONE]')break;
    let message:AudioEvent;
    try{message=JSON.parse(data) as AudioEvent;}catch(_){throw Error('tts event');}
    if(!message||message.error||event==='error')throw Error('tts service');
    let encoded='';
    if(provider==='qwen'){
      if(message.code!=null&&String(message.code).trim()||(message.status_code??200)!==200)throw Error('tts service');
      if(!message.output)throw Error('tts event');
      encoded=message.output.audio?.data??'';
      complete=message.output.finish_reason==='stop';
    }else if(provider==='doubao'){
      const code=message.code;
      if(code!==0&&code!==20000000)throw Error(doubaoLegacyFailure(Number(code)));
      complete=code===20000000;
      const value=(message as unknown as {data?:unknown}).data;
      if(value!=null&&typeof value!=='string')throw Error('tts encoding');
      encoded=typeof value==='string'?value:'';
    }else if(provider==='mimo'){
      if(!Array.isArray(message.choices))throw Error('tts event');
      if(!message.choices.length)continue;
      const first=message.choices[0];
      if(!first)throw Error('tts event');
      if(first.finish_reason!=null&&first.finish_reason!=='stop')throw Error(first.finish_reason==='content_filter'?'tts filter':'tts incomplete');
      complete=first.finish_reason==='stop';
      encoded=first.delta?.audio?.data??'';
    }else if(provider==='minimax'){
      if(message.base_resp?.status_code!==0)throw Error('tts service');
      if(message.data?.status===2){complete=true;continue;} // Final payload is an aggregate, don't replay it.
      if(message.data?.status!==1)throw Error('tts status');
      encoded=message.data.audio??'';
    }else{
      const kind=message.event_type||event;
      if(kind==='interaction.completed'){
        if(message.interaction?.status!=='completed')throw Error('tts incomplete');
        complete=true;
      }else if(kind==='step.delta'&&message.delta?.type==='audio'){
        const frame=message.delta;
        if((frame.mime_type??'audio/l16').split(';')[0]!=='audio/l16'||(frame.sample_rate??24000)!==24000||
          (frame.channels??1)!==1)throw Error('tts format');
        encoded=frame.data??'';
      }else if(kind==='error')throw Error('tts service');
    }
    if(typeof encoded!=='string')throw Error('tts encoding');
    if(encoded){
      let bytes:Uint8Array;
      try{bytes=provider==='minimax'?hexAudio(encoded):decode(encoded);}catch(_){throw Error('tts encoding');}
      if(!bytes.length)throw Error('tts encoding');
      audio.push(bytes);size+=bytes.length;
    }
  }
  if(!complete||!size||size%2)throw Error('tts incomplete');
  const joined=new Uint8Array(size);
  let offset=0;
  for(const bytes of audio){joined.set(bytes,offset);offset+=bytes.length;bytes.fill(0);}
  return joined;
}
export function changeTts(all:TtsConnections|undefined,provider:TtsProvider,value:TtsConnection):TtsConnections{
  return {...(all||ttsDefaults()),[provider]:{...value}};
}
