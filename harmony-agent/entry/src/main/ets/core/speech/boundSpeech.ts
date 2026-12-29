// BoundSpeechModels.kt, BoundSpeechAudio.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ModelProfile,ProfileRepository,modelCatalog } from '../profiles';
import type { CloudAccount,SpeechCrypto,SpeechHttp } from './cloudSpeech';
import { asrDefaults,providerTranscript,speechRoot } from './providerAsr';
import { TtsConnection,TtsProvider,TtsRequest,ttsDefaults,validTts } from './providerTts';

export type BoundApi='openai'|'chat'|'deepseek'|'mimo'|'qwen'|'gemini'|'minimax';
export interface SpeechBinding {providerId:string;modelId?:string}
export interface BoundChoice {binding:SpeechBinding;api:BoundApi;label:string;model:string}
export interface BoundConnection {choice:BoundChoice;base:string;key:string}
export interface BoundOutput {provider:TtsProvider;config:TtsConnection;chatAudio:boolean}
export function sameBinding(a:SpeechBinding|undefined,b:SpeechBinding|undefined):boolean{
  return !!a&&!!b&&a.providerId===b.providerId&&a.modelId===b.modelId;
}
export function copyBinding(a:SpeechBinding):SpeechBinding{
  return {providerId:a.providerId,...(a.modelId===undefined?{}:{modelId:a.modelId})};
}
export function validBinding(a?:SpeechBinding):boolean{
  const id=(s:unknown)=>typeof s==='string'&&s.trim()!==''&&!/[\r\n]/.test(s);
  return a===undefined||!!a&&id(a.providerId)&&(a.modelId===undefined||id(a.modelId));
}
export function validBindings(account:CloudAccount):boolean{
  return validBinding(account.asrBinding)&&validBinding(account.ttsBinding);
}

function profileApi(profile:ModelProfile,synthesis:boolean):BoundApi|undefined{
  if(!profile.isEnabled&&profile.isEnabled!==undefined||!profile.hasApiKey||!speechRoot(profile.baseUrl))return;
  const host=profile.baseUrl.trim().toLowerCase().split('/')[2].split(':')[0];
  if(profile.id==='builtin-deepseek'||host==='api.deepseek.com')return 'deepseek';
  if(profile.id==='builtin-mimo'||host==='api.xiaomimimo.com')return 'mimo';
  if(profile.id==='builtin-dashscope'||['dashscope.aliyuncs.com','dashscope-intl.aliyuncs.com'].includes(host))return 'qwen';
  if(profile.id==='builtin-minimax'||host==='api.minimax.io'||host==='api.minimaxi.com')return synthesis?'minimax':undefined;
  if(profile.protocol==='gemini')return /(?:^|\.)aiplatform\.googleapis\.com$/.test(host)||host.endsWith('-aiplatform.googleapis.com')?undefined:'gemini';
  if(profile.isBuiltIn&&profile.id!=='builtin-openai')return;
  if(!profile.protocol||['chat_completions','responses'].includes(profile.protocol))return 'openai';
  return;
}

export function speechChoices(profiles:ModelProfile[],synthesis:boolean):BoundChoice[]{
  const result:BoundChoice[]=[];
  for(const profile of profiles){
    const api=profileApi(profile,synthesis);
    if(!api)continue;
    const companion=api==='deepseek'?(synthesis?'TTS API':'ASR API'):
      api==='mimo'?(synthesis?'mimo-v2.5-tts':'mimo-v2.5-asr'):api==='qwen'?(synthesis?'qwen3-tts-flash':'qwen3-asr-flash'):
      api==='gemini'?(synthesis?'gemini-3.8-flash-tts':''):api==='minimax'?'speech-2.8-turbo':synthesis?'tts-1':'whisper-1';
    if(companion)result.push({api,model:companion,binding:{providerId:profile.id},label:profile.name+' · API · '+companion});
    for(const model of modelCatalog(profile.models,profile.model)){
      const info=profile.metadata?.find(item=>item.id===model);
      if(info?.enabled===false)continue;
      const audio=(synthesis?info?.outputModalities:info?.inputModalities)?.some(value=>value.toLowerCase()==='audio')===true;
      let route:BoundApi|undefined;
      if(api==='openai'){
        if(synthesis&&(model==='tts-1'||model==='tts-1-hd'||model.startsWith('gpt-4o-mini-tts'))||
          !synthesis&&(model==='whisper-1'||model==='gpt-transcribe'||model.startsWith('gpt-')&&model.includes('transcribe')&&!model.includes('diarize')))route=api;
        else if(audio&&(!profile.protocol||profile.protocol==='chat_completions'))route='chat';
      }else if(api==='gemini'){
        if(synthesis?['gemini-3.8-flash-tts','gemini-3.8-flash-lite-tts'].includes(model):audio)route=api;
      }else if(api==='minimax'){
        if(['speech-2.8-turbo','speech-2.8-hd','speech-2.6-turbo','speech-2.6-hd'].includes(model))route=api;
      }else if(model===companion&&api!=='deepseek')route=api;
      if(route)result.push({api:route,model,binding:{providerId:profile.id,modelId:model},
        label:profile.name+' · '+(info?.name.trim()||model)});
    }
  }
  return result;
}

export async function bindSpeech(profiles:ProfileRepository|undefined,binding:SpeechBinding|undefined,synthesis:boolean):Promise<BoundConnection>{
  if(!profiles||!binding||!validBinding(binding))throw Error('speech binding');
  const provider=profiles.document.profiles.find(item=>item.id===binding.providerId);
  if(!provider)throw Error('speech binding');
  const choice=speechChoices([provider],synthesis).find(item=>sameBinding(item.binding,binding));
  if(!choice)throw Error('speech binding');
  const base=speechRoot(provider.baseUrl),ref=provider.secretRef;
  const key=(await profiles.key(provider)).trim();
  // Do not combine an earlier key with a changed origin or a removed model.
  if(!/^[!-~]+$/.test(key)||!base||base!==speechRoot(provider.baseUrl)||ref!==provider.secretRef||
    profiles.document.profiles.find(item=>item.id===binding.providerId)!==provider||
    !speechChoices([provider],synthesis).some(item=>item.api===choice.api&&sameBinding(item.binding,binding)))throw Error('speech binding');
  return {choice,base,key};
}

const transcriptInstruction='Transcribe the spoken words verbatim in their original language. Return only the transcript.';
export async function boundTranscript(connection:BoundConnection,account:CloudAccount,wav:Uint8Array,crypto:SpeechCrypto,
  http:SpeechHttp,uuid:()=>string):Promise<string>{
  const {choice:{api,model},base,key}=connection;
  if(api==='deepseek'||api==='mimo'||api==='openai'){
    const settings=(account.asr||asrDefaults())[api];
    return providerTranscript(api,{...settings,key,model:api==='mimo'?settings.model:model,
      language:api==='mimo'?settings.language:'',baseUrl:api==='deepseek'?base.replace(/\/v1$/,''):base},wav,crypto,http,uuid);
  }
  const headers:Record<string,string>={'Content-Type':'application/json; charset=utf-8'};
  const data=crypto.base64(wav);
  let path:string,body:string;
  if(api==='gemini'){
    const name=model.replace(/^models\//,'');
    if(!name||name==='.'||name==='..'||name.includes('/'))throw Error('speech binding');
    headers['x-goog-api-key']=key;
    path=base.replace(/\/v1beta$/,'')+'/v1beta/models/'+encodeURIComponent(name)+':generateContent';
    body=JSON.stringify({contents:[{parts:[{text:transcriptInstruction},{inlineData:{mimeType:'audio/wav',data}}]}]});
  }else{
    headers.Authorization='Bearer '+key;
    if(api==='chat'){
      path=base+'/chat/completions';
      const content=[{type:'text',text:transcriptInstruction},{type:'input_audio',input_audio:{format:'wav',data}}];
      body=JSON.stringify({model,modalities:['text'],messages:[{role:'user',content}]});
    }else if(api==='qwen'){
      path=base.replace(/\/compatible-mode\/v1$/,'')+'/compatible-mode/v1/chat/completions';
      const content=[{type:'input_audio',input_audio:{data:'data:audio/wav;base64,'+data}}];
      body=JSON.stringify({model,stream:false,messages:[{role:'user',content}],asr_options:{enable_itn:true}});
    }else throw Error('speech binding');
  }
  const result=JSON.parse(await http.send('POST',path,headers,body));
  if(result?.error!=null)throw Error('speech provider');
  const text=api==='gemini'?result?.candidates?.[0]?.content?.parts?.filter((part:{text?:string;thought?:boolean})=>
    !part?.thought&&typeof part?.text==='string').map((part:{text:string})=>part.text).join(''):result?.choices?.[0]?.message?.content;
  if(typeof text!=='string')throw Error('speech result');
  return text.trim();
}

export function boundOutput(connection:BoundConnection,account:CloudAccount):BoundOutput{
  const {choice:{api,model},base,key}=connection;
  const provider=api==='chat'?'openai':api;
  const source=provider==='openai'?ttsDefaults().openai:(account.tts||ttsDefaults())[provider];
  const baseUrl=api==='gemini'?base.replace(/\/v1beta$/,''):api==='deepseek'||api==='minimax'?base.replace(/\/v1$/,''):
    api==='qwen'?base.replace(/\/compatible-mode\/v1$/,''):base;
  const config={...source,baseUrl,key,model:api==='mimo'||api==='deepseek'?source.model:model};
  if(!validTts(provider,config))throw Error('speech binding');
  return {provider,config,chatAudio:api==='chat'};
}

export function boundChatRequest(config:TtsConnection,text:string):TtsRequest{
  if(!validTts('openai',config)||!text.trim())throw Error('speech binding');
  return {url:speechRoot(config.baseUrl)+'/chat/completions',sse:false,chatAudio:true,
    headers:{Authorization:'Bearer '+config.key,'Content-Type':'application/json; charset=utf-8'},
    body:JSON.stringify({model:config.model,messages:[{role:'system',content:"Read the user's text aloud verbatim."},
      {role:'user',content:text}],modalities:['text','audio'],audio:{voice:'alloy',format:'pcm16'}})};
}
export function boundChatAudio(raw:string,decode:(value:string)=>Uint8Array):Uint8Array{
  const response=JSON.parse(raw);
  const data=response?.choices?.[0]?.message?.audio?.data;
  if(response?.error!=null||typeof data!=='string'||!data||!/^[A-Za-z0-9+/]+={0,2}$/.test(data))throw Error('tts audio');
  const audio=decode(data);
  if(!audio.length||audio.length%2)throw Error('tts audio');
  return audio;
}
