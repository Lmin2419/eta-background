// Ported from app/src/main/kotlin/io/github/mangi/eta/{data/model/ImageGenSettings,data/repository/ImageGenSettingsRepository,agent/imagegen/ImageGenRuntimeConfig}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { Backend,ImageConfig } from './imageGen';
import type { ModelProfile } from '../../profiles';
import { VERTEX_DEFAULT,vertexModelRoot } from '../model/providerDeployment';
import { safeChatBaseUrl } from '../../eta/catalogRouting';

export const STANDALONE='__standalone__';
export const CAT_PROMPT='A cute minimal flat illustration of a happy orange cat wearing a blue scarf, clean white background';
export interface ImageModel {id:string;label:string;}
export interface ImageLink {id:string;name:string;baseUrl:string;hasApiKey:boolean;}
export interface ImageOptions {
  linkedProviderId?:string;geminiVertex?:boolean;vertexProject?:string;vertexLocation?:string;
  singapore?:boolean;watermark?:boolean;promptExtend?:boolean;
}
export const imageModels:Record<Backend,ImageModel[]>={
  gemini:[
    {id:'gemini-nano-banana-3',label:'Nano Banana 3'},
    {id:'gemini-nano-banana-2.1',label:'Nano Banana 2.1'},
    {id:'gemini-3.1-flash-lite-image',label:'Nano Banana 2 Lite'},
    {id:'gemini-3.1-flash-image',label:'Nano Banana 2'},
    {id:'gemini-3-pro-image',label:'Nano Banana Pro'},
    {id:'gemini-2.5-flash-image',label:'Nano Banana 1'},
  ],
  openai_compatible:[
    {id:'gpt-image-2.6-flare',label:'GPT-Image 2.6 Flare'},
    {id:'gpt-image-2.6-sunburst',label:'GPT-Image 2.6 Sunburst'},
    {id:'gpt-image-2.5-flare',label:'GPT-Image 2.5 Flare'},
    {id:'gpt-image-2.5-sunburst',label:'GPT-Image 2.5 Sunburst'},
    {id:'gpt-image-1.5',label:'GPT-Image 1.5'},
  ],
  xai:[
    {id:'grok-imagine-image-2.0',label:'Grok Imagine 2.0'},
  ],
  doubao:[
    {id:'doubao-seedream-5-5-261028',label:'Seedream 5.5'},
    {id:'doubao-seedream-5-0-pro-260628',label:'Seedream 5.0 Pro'},
    {id:'doubao-seedream-5-0-flash-260915',label:'Seedream 5.0 Flash'},
    {id:'doubao-seedream-5-0-lite-260128',label:'Seedream 5.0 Lite'},
    {id:'doubao-seedream-4-5-251128',label:'Seedream 4.5'},
  ],
  qwen:[
    {id:'qwen-image-2.0-pro',label:'Qwen-Image 2.0 Pro'},
    {id:'qwen-image-2.0',label:'Qwen-Image 2.0'},
  ],
  siliconflow:[
    {id:'Qwen/Qwen-Image',label:'Qwen-Image'},
    {id:'Qwen/Qwen-Image-Edit-2509',label:'Qwen-Image-Edit'},
    {id:'Kwai-Kolors/Kolors',label:'可图 Kolors'},
    {id:'black-forest-labs/FLUX.1-schnell',label:'FLUX.1 Schnell'},
  ],
};
export function qualityTier(c:ImageConfig):boolean{return c.backend==='openai_compatible'&&/^gpt-image/i.test(c.model.trim());}
export function deprecatedImage(c:ImageConfig,url:string):boolean{
  return c.backend==='openai_compatible'&&c.model.trim().toLowerCase()==='gpt-image-1'&&(!url||/^https:\/\/api\.openai\.com(?:\/|$)/i.test(url));
}
export function supportedSizes(c:ImageConfig):string[]{
  const model=(c.model.trim()||imageModels[c.backend][0].id).toLowerCase();
  switch(c.backend){
    case 'gemini':
      if(/3\.1-flash-lite|flash-lite-image|gemini-2\.5/.test(model))return ['1K'];
      return model.split('/').pop()==='gemini-nano-banana-3'?['1K','2K','4K','8K']:['1K','2K','4K'];
    case 'doubao':
      if(/5[.-]5|5[.-]0-(pro|flash)/.test(model))return ['1K','2K'];
      if(/5[.-]0-lite|5-0-2601|4[.-]5/.test(model))return ['2K','4K'];
      return ['1K','2K','4K'];
    case 'siliconflow':if(/flux[.-]1-schnell|kolors/.test(model))return ['1K'];
  }
  return ['1K','2K'];
}
export function effectiveSize(c:ImageConfig,requested=c.resolution):string{
  const sizes=supportedSizes(c),last=sizes[sizes.length-1];
  if(sizes.includes(requested))return requested;
  return Number.parseInt(requested,10)>Number.parseInt(last,10)?last:sizes[0];
}
export function imageLink(backend:Backend,p:ModelProfile):ImageLink|undefined{
  const root=safeChatBaseUrl(p.baseUrl);
  if(!root||p.isEnabled===false)return;
  const host=root.split('/')[2],openAi=!p.protocol||p.protocol==='chat_completions'||p.protocol==='responses';
  switch(backend){
    case 'gemini':if(p.protocol!=='gemini')return;break;
    case 'openai_compatible':if(!openAi)return;break;
    case 'xai':if(host!=='api.x.ai'&&!/\bxai\b/i.test(p.id))return;break;
    case 'doubao':if(!openAi||(!/(^|\.)volces\.com$/.test(host)&&!/(火山|豆包)/.test(p.name)))return;break;
    case 'qwen':if(!/dashscope|maas\.aliyuncs\.com/.test(host)&&!/\bbailian\b/i.test(p.id))return;break;
    case 'siliconflow':if(!/siliconflow/.test(host)&&!/\bsiliconflow\b/i.test(p.id))return;break;
  }
  return {id:p.id,name:p.name,baseUrl:root,hasApiKey:!!(p.secretRef||p.hasApiKey)};
}
export function defaultRoot(c:ImageConfig):string{
  if(c.backend==='gemini')return c.geminiVertex?VERTEX_DEFAULT:'https://generativelanguage.googleapis.com/v1beta';
  if(c.backend==='qwen')return c.singapore?'https://dashscope-intl.aliyuncs.com':'https://dashscope.aliyuncs.com';
  return '';
}
export function imageRoot(c:ImageConfig):string{
  const root=(c.baseUrl.trim()||defaultRoot(c)).replace(/\/+$/,'');
  if(c.backend==='qwen')return root.replace(/\/(?:compatible-mode(?:\/v1)?|apps\/anthropic(?:\/v1)?|api\/v1(?:\/services\/aigc\/multimodal-generation\/generation)?)$/,'');
  if(c.backend==='siliconflow'&&/^https:\/\/api\.siliconflow\.(?:cn|com)$/i.test(root))return root+'/v1';
  return root;
}
export function vertexImageUrl(c:ImageConfig):string{
  const id=c.model.trim().replace(/^(?:publishers\/google\/)?models\//,'');
  if(!/^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(id))throw Error('VERTEX_MODEL_INVALID');
  const baseUrl=imageRoot(c);
  const express=!c.vertexProject?.trim()&&/^https:\/\/(?:[a-z0-9-]+-)?aiplatform\.googleapis\.com(?:\/v1(?:beta1)?)?$/.test(baseUrl);
  const root=express?VERTEX_DEFAULT+'/publishers/google/models':vertexModelRoot({...c,baseUrl});
  return root+'/'+id+':generateContent';
}
export function formatImageBytes(bytes:number):string{
  return bytes<1024?Math.max(0,bytes)+' B':bytes<1024*1024?(bytes/1024).toFixed(1)+' KB':(bytes/1048576).toFixed(1)+' MB';
}
