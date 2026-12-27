// Ported from agent/imagegen/{ImageGenRuntimeConfig,ImageGenClients,ImageGenToolCatalog}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ProfileStorage,SecretStorage } from '../../profiles';
import { RunControl } from '../../types';
import { field,tool } from '../../model';
import { ChatTools } from '../../foundation/chatTools';
import type { ApproveTool } from '../../foundation/productTools';
import { safeChatBaseUrl } from '../../eta/catalogRouting';
import { object } from '../../eta/protocol/providerTypes';

export type Backend='gemini'|'openai_compatible'|'xai'|'doubao'|'qwen'|'siliconflow';
export interface ImagePreset {backend:Backend;label:string;baseUrl:string;model:string;}
export const IMAGE_PRESETS:ImagePreset[]=[
  {backend:'gemini',label:'Gemini',baseUrl:'https://generativelanguage.googleapis.com/v1beta',model:'gemini-nano-banana-2.1'},
  {backend:'openai_compatible',label:'OpenAI',baseUrl:'https://api.openai.com/v1',model:'gpt-image-2.6-flare'},
  {backend:'xai',label:'xAI',baseUrl:'https://api.x.ai/v1',model:'grok-imagine-image-2.0'},
  {backend:'doubao',label:'豆包',baseUrl:'https://ark.cn-beijing.volces.com/api/v3',model:'doubao-seedream-5-5-261028'},
  {backend:'qwen',label:'通义千问',baseUrl:'https://dashscope.aliyuncs.com',model:'qwen-image-2.0-pro'},
  {backend:'siliconflow',label:'硅基流动',baseUrl:'https://api.siliconflow.cn/v1',model:'Qwen/Qwen-Image'}
];
export const RATIOS=['auto','1:1','16:9','9:16','4:3','3:4','3:2','2:3'];
export const RESOLUTIONS=['1K','2K','4K'];
export interface ImageConfig {backend:Backend;baseUrl:string;model:string;enabled:boolean;ratio:string;resolution:string;}
export interface ImageDraft extends ImageConfig {key:string;hasKey:boolean;}
export interface ImageEntry {id:string;at:number;prompt:string;model:string;owner:string;turn:string;width:number;height:number;uri:string;}
export interface StudioState {loaded:boolean;busy:boolean;error:string;settings:ImageDraft;gallery:ImageEntry[];}
export function preset(index:number):ImageDraft{
  const item=IMAGE_PRESETS[index]||IMAGE_PRESETS[0];
  return {backend:item.backend,baseUrl:item.baseUrl,model:item.model,ratio:'auto',resolution:item.backend==='doubao'?'2K':'1K',enabled:false,key:'',hasKey:false};
}
export function emptyStudio():StudioState{return {loaded:false,busy:false,error:'',settings:preset(0),gallery:[]};}
export interface ImageWire{url:string;headers:Record<string,string>;body:Record<string,unknown>;edit?:string;}
export interface ImagePort{
  request(request:ImageWire):Promise<string>;
  download(url:string):Promise<string>;
  save(id:string,base64:string):Promise<{width:number;height:number}>;
  uri(id:string):string;
  remove(id:string):Promise<void>;
  export(id:string):Promise<boolean>;
  reference(id:string):Promise<string>;
  cancel():void;
}
export interface ImageInput {prompt:string;ratio:string;resolution:string;count:number;reference:string;}
function input(config:ImageConfig,args:Record<string,unknown>):ImageInput{
  const prompt=typeof args.prompt==='string'?args.prompt.trim():'';
  const ratio=args.aspect_ratio&&args.aspect_ratio!=='auto'?String(args.aspect_ratio):config.ratio;
  const resolution=String(args.resolution||config.resolution),count=Number(args.count??1);
  if(!prompt||prompt.length>4000)throw Error('提示词应为 1 至 4000 字');
  if(!RATIOS.includes(ratio)||!RESOLUTIONS.includes(resolution)||!Number.isInteger(count)||count<1||count>4)throw Error('请检查图片尺寸或数量');
  const refs=args.reference_images??[];
  if(!Array.isArray(refs)||refs.length>1||refs.some(r=>!['latest_user_image','latest_generated_image'].includes(r)))throw Error('只支持引用当前对话最近一张用户图片或生成图片');
  return {prompt,ratio,resolution,count,reference:refs[0]||''};
}
// Tables retain the documented sizes for each provider in Android ratio order.
function size(ratio:string,row:string):string{return row.split(' ')[RATIOS.indexOf(ratio)];}
function siliconSize(model:string,r:ImageInput):string{
  if(/flux[.-]1-schnell/i.test(model))return size(r.ratio,'1024x1024 1024x1024 1024x576 720x1280 1024x768 768x1024 1024x768 960x1280');
  if(/kolors/i.test(model))return size(r.ratio,'1024x1024 1024x1024 1024x1024 720x1280 1024x1024 768x1024 1024x1024 960x1280');
  return size(r.ratio,r.resolution==='1K'?'1024x1024 1024x1024 1280x720 720x1280 1152x864 864x1152 1152x768 768x1152':
    '1328x1328 1328x1328 1664x928 928x1664 1472x1140 1140x1472 1584x1056 1056x1584');
}
function doubaoSize(model:string,r:ImageInput):string{
  let resolution=r.resolution;
  if(/5[.-]5/.test(model)&&resolution==='4K')resolution='1K';
  if(/5[.-]0-lite|5-0-2601|4[.-]5/.test(model)&&resolution==='1K')resolution='2K';
  if(resolution==='1K')return size(r.ratio,'1K 1024x1024 1424x800 800x1424 1152x864 864x1152 1248x832 832x1248');
  if(resolution==='2K')return size(r.ratio,'2K 2048x2048 2816x1584 1584x2816 2368x1776 1776x2368 2496x1664 1664x2496');
  return size(r.ratio,'4K 4096x4096 5504x3040 3040x5504 4704x3520 3520x4704 4992x3328 3328x4992');
}
export function imageRequest(c:ImageConfig,key:string,r:ImageInput,reference=''):ImageWire{
  const model=c.model,prompt=r.prompt,ratio=r.ratio;
  const headers:Record<string,string>={'Content-Type':'application/json'};
  if(!key.trim()||/[\u0000-\u001f]/.test(key))throw Error('密钥无效');
  if(c.backend==='gemini')headers['x-goog-api-key']=key;else headers.Authorization='Bearer '+key;
  const square=ratio==='1:1',landscape=['16:9','3:2','4:3'].includes(ratio);
  let body:Record<string,unknown>={model,prompt},path='/images/generations',edit:string|undefined;
  switch(c.backend){
    case 'gemini':{
      const format:Record<string,string>={type:'image',image_size:r.resolution};
      if(ratio!=='auto')format.aspect_ratio=ratio;
      const parts:Record<string,string>[]=[{type:'text',text:prompt}];
      if(reference)parts.push({type:'image',mime_type:reference.slice(5,reference.indexOf(';')),data:reference.split(',')[1]});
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
      if(reference){path='/images/edits';body.image={url:reference,type:'image_url'};}
      break;
    case 'doubao':
      body.size=doubaoSize(model,r);body.watermark=false;body.response_format='url';
      if(reference)body.image=reference;
      break;
    case 'qwen':
      path='/api/v1/services/aigc/multimodal-generation/generation';
      body={model,input:{messages:[{role:'user',content:[...(reference?[{image:reference}]:[]),{text:prompt}]}]},
        parameters:{n:r.count,prompt_extend:true,watermark:false,size:ratio==='auto'&&reference?undefined:size(ratio,r.resolution==='1K'?
          '1024*1024 1024*1024 1280*720 720*1280 1280*960 960*1280 1152*768 768*1152':
          '2048*2048 2048*2048 2688*1536 1536*2688 2368*1728 1728*2368 1536*1024 1024*1536')}};
      break;
    case 'siliconflow':
      body.image_size=siliconSize(model,r);if(reference)body.image=reference;break;
  }
  return {url:c.baseUrl+path,body,headers,edit};
}
export function imageResults(raw:string):string[]{
  if(raw.length>32*1024*1024)throw Error('图片响应过大');
  const root=object(JSON.parse(raw));if(!root||root.error)throw Error('生图接口返回错误');
  const results:string[]=[];
  function visit(value:unknown,depth:number):void{
    if(depth>6||results.length>=4)return;
    if(Array.isArray(value)){for(const child of value.slice(0,32))visit(child,depth+1);return;}
    const v=object(value);if(!v||v.thought===true||v.type==='user_input'||v.type==='input')return;
    const source=v.b64_json??v.url??v.image??(v.type==='image'||String(v.mime_type||v.mimeType||'').startsWith('image/')?v.data:null);
    if(typeof source==='string'&&source){
      if(source.startsWith('https://'))results.push(source);
      else{
        const data=source.replace(/^data:image\/(?:png|jpeg|webp);base64,/,'');
        if(data.length<=16*1024*1024&&/^[A-Za-z0-9+/]+={0,2}$/.test(data))results.push(data);
      }
      return;
    }
    for(const name of ['images','data','output','outputs','choices','message','content','steps','parts','interaction','output_image','candidates','inlineData','inline_data'])if(v[name])visit(v[name],depth+1);
  }
  visit(root,0);if(!results.length)throw Error('生图接口未返回有效图片');return results;
}

interface Slot {config:ImageConfig;ref:string;}
export function validImageDownload(url:string):boolean{
  if(url.length>4096||/[\s\\#\u0000-\u001f]/.test(url))return false;
  const origin=/^https:\/\/([^/?]+)(?:[/?]|$)/.exec(url)?.[1];
  return !!origin&&/^[a-z0-9.-]+\.[a-z]{2,}(?::443)?$/i.test(origin)&&!!safeChatBaseUrl('https://'+origin);
}
function settings(raw:ImageConfig):ImageConfig{
  const baseUrl=safeChatBaseUrl(raw.baseUrl),model=raw.model.trim();
  if(!baseUrl||/\/(?:generations|edits|interactions)$/.test(baseUrl))throw Error('请填写 HTTPS 服务根地址');
  if(!model||model.length>160||/[\u0000-\u001f]/.test(model))throw Error('请填写有效模型 ID');
  if(!IMAGE_PRESETS.some(p=>p.backend===raw.backend)||!RATIOS.includes(raw.ratio)||!RESOLUTIONS.includes(raw.resolution))throw Error('生图配置无效');
  return {backend:raw.backend,baseUrl,model,enabled:raw.enabled===true,ratio:raw.ratio,resolution:raw.resolution};
}
export class ImageStudio{
  private state=emptyStudio();
  private slots=new Map<Backend,Slot>();
  private listeners=new Set<()=>void>();
  private control?:RunControl;
  private revision=0;
  constructor(private store:ProfileStorage,private secrets:SecretStorage,private files:ImagePort,private uuid:()=>string){}
  snapshot():StudioState{return {...this.state,settings:{...this.state.settings},gallery:this.state.gallery.map(v=>({...v}))};}
  observe(fn:()=>void):()=>void{this.listeners.add(fn);fn();return ()=>{this.listeners.delete(fn);};}
  private changed():void{for(const fn of this.listeners)fn();}
  private serialize(active:Backend,slots:Map<Backend,Slot>,gallery:ImageEntry[]):string{
    return JSON.stringify({active,slots:[...slots.values()],gallery:gallery.map(({uri,...entry})=>entry)});
  }
  async load():Promise<void>{
    try{
      const text=await this.store.read();
      if(text){
        const doc=JSON.parse(text);
        if(!Array.isArray(doc.slots)||!Array.isArray(doc.gallery)||doc.gallery.length>200)throw Error();
        for(const slot of doc.slots){
          const config=settings(slot.config);
          if(typeof slot.ref!=='string'||slot.ref&&!/^image-key-[A-Za-z0-9_-]+$/.test(slot.ref))throw Error();
          this.slots.set(config.backend,{config,ref:slot.ref});
        }
        this.state.settings=this.draft(doc.active);
        this.state.gallery=doc.gallery.map((item:ImageEntry)=>{
          if(!/^[a-zA-Z0-9_-]{1,80}$/.test(item.id)||typeof item.prompt!=='string'||typeof item.at!=='number')throw Error();
          return {...item,uri:this.files.uri(item.id)};
        });
      }
      this.state.loaded=true;
    }catch(_){this.state.error='无法载入生图设置与图库';}
    this.changed();
  }
  draft(backend:Backend):ImageDraft{
    const slot=this.slots.get(backend);
    return slot?{...slot.config,hasKey:!!slot.ref,key:''}:preset(IMAGE_PRESETS.findIndex(p=>p.backend===backend));
  }
  private start():void{
    if(!this.state.loaded||this.state.busy)throw Error('生图服务暂不可用');
    this.state.busy=true;this.state.error='';this.changed();
  }
  private end():void{this.state.busy=false;this.control=undefined;this.changed();}
  async save(draft:ImageDraft,clearKey=false):Promise<void>{
    const config=settings(draft),old=this.slots.get(config.backend);
    const key=draft.key.trim();
    if(key.length>1024||/[\r\n\0]/.test(key))throw Error('密钥无效');
    let ref=old?.config.baseUrl===config.baseUrl&&!clearKey?old.ref:'';
    if(!ref&&!key&&config.enabled)throw Error('请先填写生图密钥，更改服务地址后需重新填写');
    this.start();
    let fresh='';
    try{
      if(key){ref=fresh='image-key-'+this.uuid();await this.secrets.put(fresh,key);}
      const slots=new Map(this.slots);slots.set(config.backend,{config,ref});
      await this.store.write(this.serialize(config.backend,slots,this.state.gallery));
      this.slots=slots;this.state.settings=this.draft(config.backend);this.revision++;
      if(old?.ref&&old.ref!==ref)await this.secrets.remove(old.ref).catch(()=>{this.state.error='旧密钥未能清理';});
    }catch(_){if(fresh)await this.secrets.remove(fresh).catch(()=>{});throw Error('未能保存配置，请检查设备安全存储');}
    finally{this.end();}
  }
  cancel():void{if(this.control){this.control.stop();this.files.cancel();}}
  async remove(ids:string[]):Promise<void>{
    this.start();
    try{
      const kept=this.state.gallery.filter(v=>!ids.includes(v.id)),deleted=this.state.gallery.filter(v=>ids.includes(v.id));
      await this.store.write(this.serialize(this.state.settings.backend,this.slots,kept));
      this.state.gallery=kept;
      for(const entry of deleted)await this.files.remove(entry.id).catch(()=>{this.state.error='部分图片文件未能清理';});
    }finally{this.end();}
  }
  async export(id:string):Promise<boolean>{
    if(!this.state.gallery.some(v=>v.id===id))throw Error('图片已删除');
    return this.files.export(id);
  }
  async generate(args:Record<string,unknown>,owner='',turn='',userImage?:()=>Promise<string>,control=new RunControl()):Promise<ImageEntry[]>{
    const config=this.state.settings,slot=this.slots.get(config.backend);
    if(!slot?.ref)throw Error('请先保存生图服务与密钥');
    const request=input(config,args);
    if(this.state.gallery.length+request.count>200)throw Error('已到图库上限，请先清理图片');
    this.start();this.control=control;
    const timer=setInterval(()=>{if(control.cancelled)this.files.cancel();},250);
    const staged:string[]=[];
    try{
      const key=await this.secrets.get(slot.ref);control.check();
      let reference='';
      if(request.reference==='latest_generated_image'){
        const previous=this.state.gallery.find(v=>v.owner===owner);
        if(previous)reference=await this.files.reference(previous.id);
      }else if(request.reference&&userImage)reference=await userImage();
      if(request.reference&&!/^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/.test(reference))throw Error('找不到可用的参考图片');
      const wire=imageRequest(config,key,request,reference);
      const count=['gemini','doubao','siliconflow'].includes(config.backend)?request.count:1;
      const made:ImageEntry[]=[];
      for(let i=0;i<count&&made.length<request.count;i++){
        control.check();
        const sources=imageResults(await this.files.request(wire));
        for(const source of sources.slice(0,request.count-made.length)){
          control.check();
          if(source.startsWith('https://')&&!validImageDownload(source))throw Error('无效的生图下载地址');
          const data=source.startsWith('https://')?await this.files.download(source):source;
          control.check();
          const id=this.uuid();staged.push(id);
          const info=await this.files.save(id,data);
          made.push({id,at:Date.now(),owner,turn,model:config.model,prompt:request.prompt,width:info.width,height:info.height,uri:this.files.uri(id)});
        }
      }
      control.check();
      const gallery=[...made,...this.state.gallery];
      await this.store.write(this.serialize(config.backend,this.slots,gallery));
      this.state.gallery=gallery;return made;
    }catch(_){
      for(const id of staged)await this.files.remove(id).catch(()=>{});
      control.check();throw Error('生图失败，请检查接口、密钥、参考图片和剩余额度');
    }finally{clearInterval(timer);this.end();}
  }
  tools(owner:string,turn:()=>string,approve:ApproveTool,visible:()=>boolean,userImage:()=>Promise<string>):ChatTools{
    const revision=this.revision,c=this.state.settings;
    const definition=tool('generate_image','用用户已配置的生图服务生成图片并存入本机图库。需用户确认。',{
      prompt:field('string','描述主体、构图、风格和文字'),
      aspect_ratio:{type:'string',enum:RATIOS},resolution:{type:'string',enum:RESOLUTIONS},
      count:{type:'integer',minimum:1,maximum:4},reference_images:{type:'array',maxItems:1,items:{type:'string',enum:['latest_user_image','latest_generated_image']}}
    },['prompt']);
    return {definitions:this.state.loaded&&c.enabled&&c.hasKey?[definition]:[],device:{
      invalidate(){},execute:async(name,args,control)=>{
        const id=turn();control.check();
        if(name!=='generate_image'||!id||!visible()||revision!==this.revision||!c.enabled||!c.hasKey)return {ok:false,code:'DENIED'};
        const r=input(c,args);
        if(!await approve('生成图片并保存到图库，服务方可能计费',{service:c.baseUrl,model:c.model,...r})||
          revision!==this.revision||!visible()||turn()!==id)return {ok:false,code:'DENIED'};
        control.check();
        const made=await this.generate(args,owner,id,userImage,control);
        return {ok:true,data:{images:made.map(({id,width,height})=>({id,width,height})),message:'已显示在当前对话，保存在已生成图片中'}};
      }
    }};
  }
}
