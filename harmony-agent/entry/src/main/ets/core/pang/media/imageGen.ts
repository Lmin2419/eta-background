// Ported from agent/imagegen/{ImageGenRuntimeConfig,ImageGenClients,ImageGenToolCatalog}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { operationCancelled,propagateCancellation } from '../../operationCancellation';
import { ImageLink,ImageOptions,STANDALONE,CAT_PROMPT,effectiveSize,supportedSizes,imageLink,imageRoot,vertexImageUrl } from './imageOptions';
import { safeHeaders } from '../../modelMetadata';
import { ModelProfile,ProfileRepository,ProfileStorage,SecretStorage } from '../../profiles';
import { RunControl } from '../../types';
import { field,tool } from '../../model';
import { ChatTools } from '../../foundation/chatTools';
import type { ApproveTool } from '../../foundation/productTools';
import { safeChatBaseUrl } from '../../eta/catalogRouting';
import { object } from '../../eta/protocol/providerTypes';
import { exceedsLocalJsonByteLimit } from '../../import/boundedLocalJson';

// ImageGenClients.kt / GeneratedImageStore.kt @ bc970716.
// Stable categories for localized UI. Never render an arbitrary service or filesystem exception.
export const STUDIO_FAILURES={
  load:'无法载入生图设置与图库',
  unavailable:'生图服务暂不可用',
  key:'密钥无效',
  missing:'请先填写生图密钥，更改服务地址后需重新填写',
  base:'请填写 HTTPS 服务根地址',
  model:'请填写有效模型 ID',
  config:'生图配置无效',
  keyCleanup:'旧密钥未能清理',
  save:'未能保存配置，请检查设备安全存储',
  imageCleanup:'部分图片文件未能清理',
  credentials:'请先保存生图服务与密钥',
  prompt:'请输入生图提示词',
  size:'请检查图片尺寸或数量',
  failed:'生图失败，请检查接口、密钥、参考图片和剩余额度'
};

export const IMAGE_RESPONSE_BYTES=48*1024*1024;
export const IMAGE_DOWNLOAD_BYTES=32*1024*1024;
export const IMAGE_REFERENCE_BYTES=4*1024*1024;
const IMAGE_BATCH_BYTES=48*1024*1024;
const IMAGE_INDEX_RECORDS=500;
function decodedSize(base64:string):number{
  if(!base64||base64.length%4===1||!/^[A-Za-z0-9+/]+={0,2}$/.test(base64))throw Error('图片数据无效');
  const pad=base64.endsWith('==')?2:base64.endsWith('=')?1:0;
  return Math.floor(base64.length*3/4)-pad;
}

export type Backend='gemini'|'openai_compatible'|'xai'|'doubao'|'qwen'|'siliconflow';
export interface ImagePreset {backend:Backend;label:string;baseUrl:string;model:string;}
export const IMAGE_PRESETS:ImagePreset[]=[
  {backend:'gemini',label:'Gemini',baseUrl:'https://generativelanguage.googleapis.com/v1beta',model:'gemini-nano-banana-3'},
  {backend:'openai_compatible',label:'OpenAI',baseUrl:'https://api.openai.com/v1',model:'gpt-image-2.6-flare'},
  {backend:'xai',label:'xAI',baseUrl:'https://api.x.ai/v1',model:'grok-imagine-image-2.0'},
  {backend:'doubao',label:'豆包',baseUrl:'https://ark.cn-beijing.volces.com/api/v3',model:'doubao-seedream-5-5-261028'},
  {backend:'qwen',label:'通义千问',baseUrl:'https://dashscope.aliyuncs.com',model:'qwen-image-2.0-pro'},
  {backend:'siliconflow',label:'硅基流动',baseUrl:'https://api.siliconflow.cn/v1',model:'Qwen/Qwen-Image'}
];
export const RATIOS=['auto','1:1','16:9','9:16','4:3','3:4','3:2','2:3'];
export const RESOLUTIONS=['1K','2K','4K','8K'];
export interface ImageConfig extends ImageOptions {backend:Backend;baseUrl:string;model:string;enabled:boolean;ratio:string;resolution:string;}
export interface ImageDraft extends ImageConfig {key:string;hasKey:boolean;clearKey?:boolean;}
export interface ImageProgress {
  owner:string;turn:string;startedAt:number;editing:boolean;count:number;ratio:string;prompt:string;
}
export interface ImageEntry {pending?:boolean;batch?:string;bytes?:number;backend?:Backend;id:string;at:number;prompt:string;model:string;owner:string;turn:string;width:number;height:number;uri:string;}
export interface StudioState {loadCancelled?:boolean;pendingDeletion?:string[];loaded:boolean;busy:boolean;error:string;settings:ImageDraft;gallery:ImageEntry[];}
export function preset(index:number):ImageDraft{
  const item=IMAGE_PRESETS[index]||IMAGE_PRESETS[0];
  return {backend:item.backend,baseUrl:item.baseUrl,model:item.model,ratio:'auto',resolution:item.backend==='doubao'?'2K':'1K',enabled:false,key:'',hasKey:false,linkedProviderId:item.backend==='doubao'?STANDALONE:'',vertexLocation:'global',promptExtend:true};
}
export function emptyStudio():StudioState{return {loaded:false,busy:false,error:'',settings:preset(0),gallery:[]};}
export interface ImageWire{url:string;headers:Record<string,string>;body:Record<string,unknown>;edit?:string;edits?:string[];}
export interface ImagePort{
  request(request:ImageWire):Promise<string>;
  download(url:string):Promise<string>;
  save(id:string,base64:string):Promise<{width:number;height:number}>;
  uri(id:string):string;
  size?(id:string):Promise<number>;
  missing?(id:string):Promise<boolean>;
  remove(id:string):Promise<void>;
  export(id:string):Promise<boolean>;
  reference(id:string):Promise<string>;
  prepareReference?(url:string,dimensions?:(width:number,height:number)=>void):Promise<string>;
  cancel():void;
}
export interface ImageInput {prompt:string;ratio:string;resolution:string;count:number;reference:string;references?:string[];}
export function referenceLimit(c:ImageConfig):number{
  const model=c.model.toLowerCase();
  switch(c.backend){
    case 'gemini':return /3\.1-flash-lite|flash-lite-image/.test(model)?1:model.includes('gemini-2.5')?3:14;
    case 'openai_compatible':return 8;
    case 'xai':return 5;
    case 'doubao':return /5[.-]0-lite|5-0-2601|4[.-]5/.test(model)?14:10;
    case 'qwen':return 3;
    case 'siliconflow':return /edit|kontext|img2img/.test(model)?1:0;
  }
}
function input(config:ImageConfig,args:Record<string,unknown>,owned:(id:string)=>boolean):ImageInput{
  const prompt=typeof args.prompt==='string'?args.prompt.trim():'';
  const ratio=args.aspect_ratio&&args.aspect_ratio!=='auto'?String(args.aspect_ratio):config.ratio;
  const resolution=String(args.resolution||config.resolution).trim().toUpperCase(),count=Number(args.count??1);
  if(!prompt)throw Error(STUDIO_FAILURES.prompt);
  if(!RATIOS.includes(ratio)||!RESOLUTIONS.includes(resolution)||!Number.isInteger(count)||count<1||count>4)throw Error(STUDIO_FAILURES.size);
  const refs=args.reference_images??[];
  if(!Array.isArray(refs)||refs.length>referenceLimit(config))throw Error('请检查模型支持的参考图数量');
  if(refs.some(r=>typeof r!=='string'||(!['latest_user_image','latest_generated_image'].includes(r)&&!owned(r))))
    throw Error('只能使用当前对话中的图片');
  return {prompt,ratio,resolution:effectiveSize(config,resolution),count,reference:refs[0]||'',references:refs.slice()};
}
// Tables retain the documented sizes for each provider in Android ratio order.
function size(ratio:string,row:string):string{return row.split(' ')[RATIOS.indexOf(ratio)];}
function siliconSize(model:string,r:ImageInput):string{
  if(/flux[.-]1-schnell/i.test(model))return size(r.ratio,'1024x1024 1024x1024 1024x576 720x1280 1024x768 768x1024 1024x768 960x1280');
  if(/kolors/i.test(model))return size(r.ratio,'1024x1024 1024x1024 1024x1024 720x1280 1024x1024 768x1024 1024x1024 960x1280');
  return size(r.ratio,r.resolution==='1K'?'1024x1024 1024x1024 1280x720 720x1280 1152x864 864x1152 1152x768 768x1152':
    '1328x1328 1328x1328 1664x928 928x1664 1472x1140 1140x1472 1584x1056 1056x1584');
}
function doubaoSize(r:ImageInput):string{
  const resolution=r.resolution;
  if(resolution==='1K')return size(r.ratio,'1K 1024x1024 1424x800 800x1424 1152x864 864x1152 1248x832 832x1248');
  if(resolution==='2K')return size(r.ratio,'2K 2048x2048 2816x1584 1584x2816 2368x1776 1776x2368 2496x1664 1664x2496');
  return size(r.ratio,'4K 4096x4096 5504x3040 3040x5504 4704x3520 3520x4704 4992x3328 3328x4992');
}
// ImageGenRuntimeConfig.kt: AUTO 1K edits leave size to the service. AUTO
// 2K uses the last reference, with room to round both axes to multiples of 16.
function qwenEditSize(resolution:string,aspect?:number):string|undefined{
  if(resolution==='1K'||aspect===undefined||!Number.isFinite(aspect)||aspect<=0.1)return;
  const ratio=Math.fround(Math.max(0.35,Math.min(2.85,aspect)));
  const height=Math.sqrt(2000*2000/ratio);
  const aligned=(value:number)=>Math.max(512,Math.min(3072,Math.round(value/16)*16));
  const w=aligned(height*ratio),h=aligned(height);
  return w*h<=2048*2048?w+'*'+h:undefined;
}
export function imageRequest(c:ImageConfig,key:string,r:ImageInput,images:string|string[]='',lastAspect?:number):ImageWire{
  r={...r,resolution:effectiveSize(c,r.resolution)};
  const refs=Array.isArray(images)?images:images?[images]:[];
  if(refs.length>referenceLimit(c))throw Error('参考图片过多');
  const reference=refs[0]||'';
  const model=c.model,prompt=r.prompt,ratio=r.ratio;
  const headers:Record<string,string>={'Content-Type':'application/json'};
  if(!key.trim()||/[\u0000-\u001f]/.test(key))throw Error(STUDIO_FAILURES.key);
  if(c.backend==='gemini')headers['x-goog-api-key']=key;else headers.Authorization='Bearer '+key;
  const square=ratio==='1:1',landscape=['16:9','3:2','4:3'].includes(ratio);
  let body:Record<string,unknown>={model,prompt},path='/images/generations',edit:string|undefined;
  switch(c.backend){
    case 'gemini':{
      const sendSize=!/gemini-2\.5/i.test(model);
      if(c.geminiVertex){
        const imageConfig:Record<string,string>={};
        if(ratio!=='auto')imageConfig.aspectRatio=ratio;
        if(sendSize)imageConfig.imageSize=r.resolution;
        const parts:Record<string,unknown>[]=[{text:prompt}];
        for(const ref of refs)parts.push({inlineData:{mimeType:ref.slice(5,ref.indexOf(';')),data:ref.split(',')[1]}});
        return {url:vertexImageUrl(c),headers,body:{contents:[{role:'user',parts}],generationConfig:{
          responseModalities:['IMAGE','TEXT'],...(Object.keys(imageConfig).length?{imageConfig}:{})}}};
      }
      const format:Record<string,string>={type:'image'};
      if(sendSize)format.image_size=r.resolution;
      if(ratio!=='auto')format.aspect_ratio=ratio;
      const parts:Record<string,string>[]=[{type:'text',text:prompt}];
      for(const ref of refs)parts.push({type:'image',mime_type:ref.slice(5,ref.indexOf(';')),data:ref.split(',')[1]});
      path='/interactions';body={model,input:parts,response_format:format,store:false};break;
    }
    case 'openai_compatible':
      body.n=r.count;body.size=ratio==='auto'?'auto':square?'1024x1024':landscape?'1536x1024':'1024x1536';
      if(model.toLowerCase().startsWith('gpt-image')){
        if(r.resolution!=='1K')body.quality='high';
      }else{
        body.size=size(ratio,'1024x1024 1024x1024 1792x1024 1024x1792 1280x960 960x1280 1536x1024 1024x1536');
        body.response_format='b64_json';
      }
      if(reference){path='/images/edits';edit=reference;}
      break;
    case 'xai':
      body.n=r.count;body.resolution=r.resolution==='1K'?'1k':'2k';body.response_format='b64_json';
      if(ratio!=='auto')body.aspect_ratio=ratio;
      if(reference){
        path='/images/edits';
        if(refs.length===1)body.image={url:reference,type:'image_url'};
        else body.images=refs.map(url=>({url,type:'image_url'}));
      }
      break;
    case 'doubao':
      body.size=doubaoSize(r);body.watermark=!!c.watermark;body.response_format='url';
      if(reference)body.image=refs.length===1?reference:refs;
      break;
    case 'qwen':
      path='/api/v1/services/aigc/multimodal-generation/generation';
      body={model,input:{messages:[{role:'user',content:[...refs.map(image=>({image})),{text:prompt}]}]},
        parameters:{n:r.count,prompt_extend:c.promptExtend!==false,watermark:!!c.watermark,size:ratio==='auto'&&reference?qwenEditSize(r.resolution,lastAspect):size(ratio,r.resolution==='1K'?
          '1024*1024 1024*1024 1280*720 720*1280 1280*960 960*1280 1152*768 768*1152':
          '2048*2048 2048*2048 2688*1536 1536*2688 2368*1728 1728*2368 1536*1024 1024*1536')}};
      break;
    case 'siliconflow':
      body.image_size=siliconSize(model,r);if(reference)body.image=reference;break;
  }
  return {url:imageRoot(c)+path,body,headers,edit,...(edit&&refs.length>1?{edits:refs}:{})};
}
export function imageResults(raw:string):string[]{
  if(exceedsLocalJsonByteLimit(raw,IMAGE_RESPONSE_BYTES))throw Error('图片响应过大');
  const root=object(JSON.parse(raw));if(!root||root.error)throw Error('生图接口返回错误');
  const results:string[]=[];
  function visit(value:unknown,depth:number):void{
    if(depth>6||results.length>=4)return;
    if(Array.isArray(value)){for(const child of value){if(results.length>=4)break;visit(child,depth+1);}return;}
    const v=object(value);if(!v||v.thought===true||v.type==='user_input'||v.type==='input')return;
    const source=v.b64_json??v.url??v.image??(v.type==='image'||String(v.mime_type||v.mimeType||'').startsWith('image/')?v.data:null);
    if(typeof source==='string'&&source){
      if(source.startsWith('https://'))results.push(source);
      else{
        const data=source.replace(/^data:image\/(?:png|jpeg|webp);base64,/,'');
        if(/^[A-Za-z0-9+/]+={0,2}$/.test(data)&&decodedSize(data)<=IMAGE_DOWNLOAD_BYTES)results.push(data);
      }
      return;
    }
    for(const name of ['images','data','output','outputs','choices','message','content','steps','parts','interaction','output_image','candidates','inlineData','inline_data'])if(v[name])visit(v[name],depth+1);
  }
  visit(root,0);if(!results.length)throw Error('生图接口未返回有效图片');return results;
}

interface Slot {config:ImageConfig;ref:string;parts?:number;}
interface Route {config:ImageConfig;local?:Slot;profile?:ModelProfile;}
function credentialChunks(value:string):string[]{
  const chunks:string[]=[];
  let chunk='',size=0;
  // Each ASSET record is 1024 bytes. Do not truncate an API key or split a code point.
  for(const char of value){
    const point=char.codePointAt(0)!;
    const bytes=point<128?1:point<2048?2:point<65536?3:4;
    if(size+bytes>1024){chunks.push(chunk);chunk='';size=0;}
    chunk+=char;size+=bytes;
  }
  if(chunk)chunks.push(chunk);
  return chunks;
}
function alias(slot:Slot,i:number):string{return slot.parts?slot.ref+'-'+i:slot.ref;}
export const IMAGE_CREDENTIAL_ERROR='IMAGE_CREDENTIAL_ERROR';
export function validImageDownload(url:string):boolean{
  // ImageGenClients bounds the response and downloaded bytes. A long
  // provider path is valid and must reach the system downloader intact.
  if(/[\s\\#\u0000-\u001f]/.test(url))return false;
  const origin=/^https:\/\/([^/?]+)(?:[/?]|$)/.exec(url)?.[1];
  return !!origin&&/^[a-z0-9.-]+\.[a-z]{2,}(?::443)?$/i.test(origin)&&!!safeChatBaseUrl('https://'+origin);
}
// ImageGenSettingsRepository resolves blank overrides at request time. Keep
// them blank on disk so a region change still selects the correct endpoint.
function settings(raw:ImageConfig,forStorage=false):ImageConfig{
  const preset=IMAGE_PRESETS.find(p=>p.backend===raw.backend);
  if(!preset)throw Error(STUDIO_FAILURES.config);
  const scoped=raw.backend==='gemini'||raw.backend==='qwen';
  const root=raw.baseUrl.trim()||scoped?imageRoot(raw):preset.baseUrl;
  const baseUrl=safeChatBaseUrl(root),model=raw.model.trim()||preset.model;
  if(!baseUrl||/\/(?:generations|edits|interactions)$/.test(baseUrl))throw Error(STUDIO_FAILURES.base);
  if(!model||/[\u0000-\u001f]/.test(model))throw Error(STUDIO_FAILURES.model);
  if(!RATIOS.includes(raw.ratio)||!RESOLUTIONS.includes(raw.resolution))throw Error(STUDIO_FAILURES.config);
  const config:ImageConfig={backend:raw.backend,baseUrl,model,enabled:raw.enabled===true,
    ratio:raw.ratio,resolution:effectiveSize({...raw,model}),linkedProviderId:raw.linkedProviderId?.trim()??STANDALONE,
    geminiVertex:raw.backend==='gemini'&&!!raw.geminiVertex,vertexProject:raw.vertexProject?.trim()||'',
    vertexLocation:raw.vertexLocation?.trim()||'global',singapore:!!raw.singapore,watermark:!!raw.watermark,promptExtend:raw.promptExtend!==false};
  if(config.geminiVertex)try{vertexImageUrl(config);}catch(_){throw Error(STUDIO_FAILURES.base);}
  if(forStorage){
    if(!raw.baseUrl.trim())config.baseUrl='';
    if(!raw.model.trim())config.model='';
  }
  return config;
}
export class ImageStudio{
  private state=emptyStudio();
  private progress?:ImageProgress;
  chatProgress(owner:string,turn:string):ImageProgress|undefined{
    const current=this.progress;
    return current&&current.owner===owner&&current.turn===turn?{...current}:undefined;
  }
  chatImages(owner:string,turn:string):ImageEntry[]{
    if(!owner||!turn)return [];
    return this.state.gallery.filter(v=>v.owner===owner&&v.turn===turn)
      .map(v=>this.removing(v.id)?{...v,pending:true}:{...v}).reverse();
  }
  chatImage(owner:string,id:string):ImageEntry|undefined{
    const item=owner&&!this.removing(id)&&this.state.gallery.find(v=>v.owner===owner&&v.turn&&v.id===id);
    return item?{...item}:undefined;
  }
  private slots=new Map<Backend,Slot>();
  private listeners=new Set<()=>void>();
  private control?:RunControl;
  private revision=0;
  constructor(private store:ProfileStorage,private secrets:SecretStorage,private files:ImagePort,private uuid:()=>string,private profiles?:ProfileRepository){}
  private deletions=new Map<string,ReturnType<typeof setTimeout>>();
  private committing=new Set<string>();
  private removalQueue=Promise.resolve();
  undoableRemovals():string[]{return [...this.deletions.keys()];}
  private removing(id:string):boolean{return this.deletions.has(id)||this.committing.has(id);}
  // Keep undo timers with the gallery. Leaving a page cannot commit an
  // unconfirmed removal; a stopped process leaves the original intact.
  stageRemoval(id:string,timeout:number,failed:()=>void,expectedUri?:string):void{
    if(this.removing(id))return;
    const item=this.state.gallery.find(v=>v.id===id);
    const report=():void=>{try{failed();}catch(_){}};
    if(!item||this.state.busy||(expectedUri!==undefined&&expectedUri!==item.uri)){report();return;}
    const handle=setTimeout(()=>{
      if(this.deletions.get(id)!==handle)return;
      this.deletions.delete(id);this.committing.add(id);this.changed();
      // Multiple undo periods can expire while the first file is still being
      // removed. Serialise the writes without re-showing a stale thumbnail.
      this.removalQueue=this.removalQueue.then(async()=>{
        try{
          const current=this.state.gallery.find(v=>v.id===id);
          if(!current)return;
          if(current.uri!==item.uri)throw Error();
          await this.remove([id]);
        }catch(_){report();}
        finally{this.committing.delete(id);this.changed();}
      });
    },Math.max(4000,timeout));
    this.deletions.set(id,handle);this.changed();
  }
  undoRemoval(id:string):boolean{
    const handle=this.deletions.get(id);
    if(handle===undefined)return false;
    clearTimeout(handle);this.deletions.delete(id);this.changed();return true;
  }
  snapshot():StudioState{return {...this.state,pendingDeletion:[...this.deletions.keys(),...this.committing],settings:{...this.state.settings},gallery:this.state.gallery.map(v=>({...v}))};}
  observe(fn:()=>void):()=>void{this.listeners.add(fn);fn();return ()=>{this.listeners.delete(fn);};}
  private changed():void{for(const fn of this.listeners)fn();}
  private serialize(active:Backend,slots:Map<Backend,Slot>,gallery:ImageEntry[],removing?:string[]):string{
    // Android's index holds 500 records. Its gallery also lists older files.
    // Keep their local aliases and links so these files remain accessible on
    // reopen, without enumerating unrelated or uncommitted sandbox files.
    const entries=gallery.map(({uri,...entry})=>entry);
    return JSON.stringify({active,slots:[...slots.values()],gallery:entries.slice(0,IMAGE_INDEX_RECORDS),
      older:entries.length>IMAGE_INDEX_RECORDS?entries.slice(IMAGE_INDEX_RECORDS):undefined,removing});
  }
  private initializing?:Promise<void>;
  load():Promise<void>{
    if(this.state.loaded)return Promise.resolve();
    if(!this.initializing)this.initializing=Promise.resolve().then(()=>this.readStudio()).finally(()=>{this.initializing=undefined;});
    return this.initializing;
  }
  private async readStudio():Promise<void>{
    if(this.state.error||this.state.loadCancelled){this.state.error='';delete this.state.loadCancelled;this.changed();}
    try{
      const text=await this.store.read();
      const slots=new Map<Backend,Slot>();
      let active:Backend='gemini',gallery:ImageEntry[]=[];
      if(text){
        const doc=JSON.parse(text);
        if(!Array.isArray(doc.slots)||!Array.isArray(doc.gallery)||(doc.older!==undefined&&!Array.isArray(doc.older)))throw Error();
        if(!IMAGE_PRESETS.some(p=>p.backend===doc.active))throw Error();
        active=doc.active;
        for(const slot of doc.slots){
          const config=settings(slot.config,true);
          if(slots.has(config.backend))throw Error();
          if(typeof slot.ref!=='string'||slot.ref&&!/^image-key-[A-Za-z0-9_-]+$/.test(slot.ref))throw Error();
          if(slot.parts!==undefined&&(!slot.ref||!Number.isSafeInteger(slot.parts)||slot.parts<2))throw Error();
          slots.set(config.backend,{config,ref:slot.ref,parts:slot.parts});
        }
        const ids=new Set<string>();
        gallery=doc.gallery.concat(doc.older||[]).map((item:ImageEntry)=>{
          if(typeof item.id!=='string'||ids.has(item.id))throw Error();
          ids.add(item.id);
          if(!/^[a-zA-Z0-9_-]{1,80}$/.test(item.id)||typeof item.prompt!=='string'||typeof item.at!=='number')throw Error();
          return {...item,uri:this.files.uri(item.id)};
        });
        // A stopped process may have unlinked just some of the selected files.
        // Inspect those IDs only. A denied stat is not proof of a deletion and
        // loading the index must never issue another delete on its own.
        if(doc.removing!==undefined){
          if(!Array.isArray(doc.removing))throw Error();
          const pending=new Set<string>(doc.removing);
          if(pending.size!==doc.removing.length)throw Error();
          for(const id of pending)if(!ids.has(id))throw Error();
          const gone=new Set<string>();
          for(const id of pending){
            try{if(await this.files.missing?.(id))gone.add(id);}catch(error){propagateCancellation(error);}
          }
          gallery=gallery.filter(item=>!gone.has(item.id));
          if(gone.size!==pending.size)this.state.error=STUDIO_FAILURES.imageCleanup;
        }
      }
      if(this.files.size){
        for(const item of gallery){
          if(!Number.isFinite(item.bytes))item.bytes=await this.files.size(item.id).catch(error=>{propagateCancellation(error);return 0;});
        }
      }
      // Nothing from a failed read may escape, including a valid slot at
      // the beginning of an otherwise unreadable gallery document.
      this.slots=slots;
      this.state.settings=this.draft(active);
      this.state.gallery=gallery;
      this.state.loaded=true;
    }catch(error){
      if(operationCancelled(error))this.state.loadCancelled=true;
      else this.state.error=STUDIO_FAILURES.load;
    }
    this.changed();
  }
  draft(backend:Backend):ImageDraft{
    const slot=this.slots.get(backend);
    return slot?{...slot.config,hasKey:!!slot.ref,key:''}:preset(IMAGE_PRESETS.findIndex(p=>p.backend===backend));
  }
  pageDraft(backend:Backend):ImageDraft{
    const draft=this.draft(backend);
    if(!this.slots.has(backend)&&(backend==='gemini'||backend==='qwen'))draft.baseUrl='';
    return draft;
  }
  copyDraft(raw:ImageDraft):ImageDraft{return {...raw};}
  private start():void{
    if(!this.state.loaded||this.state.busy)throw Error(STUDIO_FAILURES.unavailable);
    this.state.busy=true;this.state.error='';this.changed();
  }
  private end():void{this.state.busy=false;this.control=undefined;this.changed();}
  links(backend:Backend):ImageLink[]{
    const options:ImageLink[]=[];
    for(const profile of this.profiles?.document.profiles||[]){
      const option=imageLink(backend,profile);if(option)options.push(option);
    }
    return options;
  }
  linked(draft:ImageDraft):ImageLink|undefined{
    if(draft.key.trim()||(draft.hasKey&&!draft.clearKey)||draft.linkedProviderId===STANDALONE)return;
    const list=this.links(draft.backend);
    if(draft.linkedProviderId)return list.find(v=>v.id===draft.linkedProviderId);
    if(draft.backend==='doubao')return;
    return list.find(v=>v.hasApiKey&&v.id.toLowerCase().includes(draft.backend.split('_')[0]))||list.find(v=>v.hasApiKey);
  }
  private resolve(draft:ImageDraft):Route{
    const config=settings(draft);
    const prior=this.slots.get(config.backend);
    const local=prior?.ref&&!draft.clearKey&&imageRoot(settings(prior.config))===imageRoot(config)&&
      prior.config.geminiVertex===config.geminiVertex&&prior.config.vertexProject===config.vertexProject&&
      prior.config.vertexLocation===config.vertexLocation?prior:undefined;
    const chosen=this.linked({...draft,hasKey:!!local});
    if(!chosen)return {config,local};
    const profile=this.profiles?.document.profiles.find(v=>v.id===chosen.id) as (ModelProfile&ImageOptions)|undefined;
    if(!profile||!chosen.hasApiKey)return {config};
    // Linked endpoint, region, headers and authentication are always selected together.
    const merged=settings({...config,baseUrl:chosen.baseUrl,geminiVertex:profile.geminiVertex,
      vertexProject:profile.vertexProject,vertexLocation:profile.vertexLocation});
    return {config:merged,profile};
  }
  private async readKey(slot:Slot):Promise<string>{
    try{
      let key='';
      for(let i=0;i<(slot.parts||1);i++){
        const value=await this.secrets.get(alias(slot,i));if(!value)throw Error();
        key+=value;
      }
      return key;
    }catch(_){throw Error(IMAGE_CREDENTIAL_ERROR);}
  }
  async savedKey(backend:Backend):Promise<string>{
    const slot=this.slots.get(backend);
    if(!slot?.ref)return '';
    const key=await this.readKey(slot);
    if(this.slots.get(backend)!==slot)throw Error(IMAGE_CREDENTIAL_ERROR);
    return key;
  }
  async save(draft:ImageDraft,clearKey=false):Promise<void>{
    return this.saveAll(draft.backend,[{...draft,clearKey:clearKey||draft.clearKey}]);
  }
  async saveAll(active:Backend,drafts:ImageDraft[]):Promise<void>{
    const requested=drafts.map(raw=>{
      const draft={...raw,key:raw.key.trim()};
      if(/[\u0000-\u001f]/.test(draft.key))throw Error(STUDIO_FAILURES.key);
      const route=this.resolve(draft);
      if(active===draft.backend&&draft.enabled&&!draft.key&&!route.local&&!route.profile)throw Error(STUDIO_FAILURES.missing);
      return {draft,config:settings(draft,true),route};
    });
    if(!requested.some(v=>v.config.backend===active)||new Set(requested.map(v=>v.config.backend)).size!==requested.length)
      throw Error(STUDIO_FAILURES.config);
    this.start();
    const fresh:string[]=[],retired:Slot[]=[];
    try{
      const slots=new Map(this.slots);
      for(const {draft,config,route} of requested){
        const old=this.slots.get(config.backend);
        const slot:Slot={config,ref:route.local?.ref||'',parts:route.local?.parts};
        if(draft.key){
          const chunks=credentialChunks(draft.key);
          slot.ref='image-key-'+this.uuid();slot.parts=chunks.length>1?chunks.length:undefined;
          for(let i=0;i<chunks.length;i++){
            const id=alias(slot,i);fresh.push(id);await this.secrets.put(id,chunks[i]);
          }
        }else if(config.backend===active&&config.enabled&&route.local){await this.readKey(route.local);}
        slots.set(config.backend,slot);
        if(old?.ref&&old.ref!==slot.ref)retired.push(old);
      }
      await this.store.write(this.serialize(active,slots,this.state.gallery));
      this.slots=slots;this.state.settings=this.draft(active);this.revision++;
      for(const old of retired)for(let i=0;i<(old.parts||1);i++)
        await this.secrets.remove(alias(old,i)).catch(()=>{this.state.error=STUDIO_FAILURES.keyCleanup;});
    }catch(error){
      for(const id of fresh)await this.secrets.remove(id).catch(()=>{});
      throw Error((error as Error).message===IMAGE_CREDENTIAL_ERROR?IMAGE_CREDENTIAL_ERROR:STUDIO_FAILURES.save);
    }finally{this.end();}
  }
  cancel():void{if(this.control){this.control.stop();this.files.cancel();}}
  /** Hold the generation lock through index persistence and orphan cleanup.
   * An index write failure leaves originals in place. A failed unlink remains
   * measurable by the owner on the next cleanup attempt. */
  async clearGenerated(prepare:()=>Promise<()=>Promise<void>>):Promise<void>{
    this.start();
    try{
      const clearFiles=await prepare();
      await this.store.write(this.serialize(this.state.settings.backend,this.slots,[]));
      this.state.gallery=[];
      await clearFiles();
    }catch(e){this.state.error=STUDIO_FAILURES.imageCleanup;throw e;}
    finally{this.end();}
  }
  async remove(ids:string[]):Promise<void>{
    this.start();
    try{
      const selected=new Set(ids);
      const pending=this.state.gallery.filter(item=>selected.has(item.id)).map(item=>item.id);
      if(!pending.length)return;
      const active=this.state.settings.backend;
      // Clear-all has now been confirmed. A timer expiring during a slow
      // write must not start a second removal or show a false failure.
      for(const id of pending){
        const handle=this.deletions.get(id);
        if(handle!==undefined){clearTimeout(handle);this.deletions.delete(id);}
      }
      // Keep the records until we know which unlinks completed. A failed
      // initial write leaves the files untouched, including during clear-all.
      await this.store.write(this.serialize(active,this.slots,this.state.gallery,pending));
      const gone=new Set<string>();
      for(const id of pending){
        try{await this.files.remove(id);gone.add(id);}catch(_){}
      }
      this.state.gallery=this.state.gallery.filter(item=>!gone.has(item.id));
      await this.store.write(this.serialize(active,this.slots,this.state.gallery));
      if(gone.size!==pending.length)throw Error(STUDIO_FAILURES.imageCleanup);
    }catch(_){
      this.state.error=STUDIO_FAILURES.imageCleanup;
      throw Error(this.state.error);
    }finally{this.end();}
  }
  async export(id:string):Promise<boolean>{
    if(this.removing(id)||!this.state.gallery.some(v=>v.id===id))throw Error('图片已删除');
    return this.files.export(id);
  }
  async generate(args:Record<string,unknown>,owner='',turn='',userImage?:()=>Promise<string>,control=new RunControl()):Promise<ImageEntry[]>{
    return this.run(this.state.settings,args,owner,turn,userImage,control);
  }
  testTarget(draft:ImageDraft):{model:string;service:string}{
    const {config}=this.resolve(draft);
    return {model:config.model,service:imageRoot(config)};
  }
  async test(draft:ImageDraft,label:string,control=new RunControl()):Promise<ImageEntry>{
    return (await this.run({...draft},{prompt:CAT_PROMPT,aspect_ratio:'1:1',count:1},'','',undefined,control,label))[0];
  }
  private async run(draft:ImageDraft,args:Record<string,unknown>,owner:string,turn:string,userImage:(()=>Promise<string>)|undefined,
    control:RunControl,label=''):Promise<ImageEntry[]>{
    const {config,local,profile}=this.resolve(draft);
    if(!local&&!profile&&!draft.key.trim())throw Error(STUDIO_FAILURES.credentials);
    const request=input(config,args,id=>!!owner&&this.state.gallery.some(v=>v.owner===owner&&v.id===id&&!this.removing(v.id)));
    this.start();this.control=control;
    if(owner&&turn){
      this.progress={owner,turn,startedAt:Date.now(),editing:!!request.references?.length,
        count:request.count,ratio:request.ratio,prompt:request.prompt};
      this.changed();
    }
    const timer=setInterval(()=>{if(control.cancelled)this.files.cancel();},250);
    const staged:string[]=[];
    try{
      const key=draft.key.trim()||(local?await this.readKey(local):await this.profiles!.key(profile!));
      const check=()=>{
        control.check();
        if(profile&&this.resolve(draft).profile!==profile)throw Error(STUDIO_FAILURES.credentials);
      };
      check();
      const references:string[]=[];
      let lastAspect:number|undefined;
      for(const ref of request.references||[]){
        control.check();
        lastAspect=undefined;
        let image='';
        if(ref==='latest_user_image'){
          if(userImage)image=await userImage();
        }else{
          const previous=this.state.gallery.find(v=>v.owner===owner&&!this.removing(v.id)&&(ref==='latest_generated_image'||v.id===ref));
          if(previous){
            image=await this.files.reference(previous.id);
            lastAspect=previous.width/previous.height;
          }
        }
        if(!/^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/]+={0,2}$/.test(image))throw Error('找不到可用的参考图片');
        if(this.files.prepareReference){
          image=await this.files.prepareReference(image,(width,height)=>{lastAspect=width/height;});
        }else if(decodedSize(image.slice(image.indexOf(',')+1))>IMAGE_REFERENCE_BYTES)throw Error('参考图片过大');
        references.push(image);
      }
      const wire=imageRequest(config,key,request,references,lastAspect);
      if(profile?.extraHeaders)wire.headers={...safeHeaders(profile.extraHeaders),...wire.headers};
      let outputBytes=0;
      const count=['gemini','doubao','siliconflow'].includes(config.backend)?request.count:1;
      const made:ImageEntry[]=[];
      for(let i=0;i<count&&made.length<request.count;i++){
        check();
        const sources=imageResults(await this.files.request(wire));
        for(const source of sources.slice(0,request.count-made.length)){
          control.check();
          if(source.startsWith('https://')&&!validImageDownload(source))throw Error('无效的生图下载地址');
          const data=source.startsWith('https://')?await this.files.download(source):source;
          control.check();
          const size=decodedSize(data);
          outputBytes+=size;
          if(size>IMAGE_DOWNLOAD_BYTES||outputBytes>IMAGE_BATCH_BYTES)throw Error('图片响应过大');
          const id=this.uuid();staged.push(id);
          const info=await this.files.save(id,data);
          const bytes=this.files.size?await this.files.size(id):size;
          made.push({id,batch:staged[0],at:Date.now(),owner,turn,bytes,backend:config.backend,model:config.model,prompt:(label||request.prompt).slice(0,1200).replace(/[\ud800-\udbff]$/,''),width:info.width,height:info.height,uri:this.files.uri(id)});
        }
      }
      control.check();
      const gallery=[...made.slice().reverse(),...this.state.gallery];
      await this.store.write(this.serialize(this.state.settings.backend,this.slots,gallery));
      this.state.gallery=gallery;return made;
    }catch(error){
      for(const id of staged)await this.files.remove(id).catch(()=>{});
      control.check();if((error as Error).message===IMAGE_CREDENTIAL_ERROR)throw Error(IMAGE_CREDENTIAL_ERROR);throw Error(STUDIO_FAILURES.failed);
    }finally{clearInterval(timer);this.progress=undefined;this.end();}
  }
  tools(owner:string,turn:()=>string,approve:ApproveTool,visible:()=>boolean,userImage:()=>Promise<string>):ChatTools{
    const revision=this.revision,c=this.state.settings;
    const origin=this.resolve(c),provider=origin.profile,available=!!origin.local||!!provider;
    const definition=tool('generate_image','用用户已配置的生图服务生成图片并存入本机图库。需用户确认。',{
      prompt:field('string','描述主体、构图、风格和文字'),
      aspect_ratio:{type:'string',enum:RATIOS},resolution:{type:'string',enum:supportedSizes(origin.config)},
      count:{type:'integer',minimum:1,maximum:4},reference_images:{type:'array',maxItems:referenceLimit(origin.config),
        description:'当前对话的 latest_user_image、latest_generated_image 或已生成图片 ID',items:{type:'string'}}
    },['prompt']);
    return {definitions:this.state.loaded&&c.enabled&&available?[definition]:[],device:{
      invalidate(){},execute:async(name,args,control)=>{
        const id=turn();control.check();
        if(name!=='generate_image'||!id||!visible()||revision!==this.revision||!c.enabled||!available||this.resolve(c).profile!==provider)return {ok:false,code:'DENIED'};
        const r=input(origin.config,args,id=>!!owner&&this.state.gallery.some(v=>v.owner===owner&&v.id===id));
        if(!await approve('生成图片并保存到图库，服务方可能计费',{service:imageRoot(origin.config),model:origin.config.model,...r})||
          revision!==this.revision||!visible()||turn()!==id||this.resolve(c).profile!==provider)return {ok:false,code:'DENIED'};
        control.check();
        const made=await this.generate(args,owner,id,userImage,control);
        return {ok:true,data:{images:made.map(({id,width,height})=>({id,width,height})),message:'已显示在当前对话，保存在已生成图片中'}};
      }
    }};
  }
}
