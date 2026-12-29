// StreamingSpeechRecognition.kt, DoubaoAsrCodec.kt and QwenTranscript.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { speechRoot } from './providerAsr';
import type { CloudAccount,SpeechEngine } from './cloudSpeech';
import { utf8Size } from '../eta/searchSuggestionsBudget';

export type RealtimeEngine='qwenRealtime'|'doubao';
export interface QwenAsrConfig {baseUrl:string;model:string;flashModel:string;fileModel:string;language:string}
export interface DoubaoAsrConfig {baseUrl:string;key:string;legacyAuth:boolean;appId:string;resourceId:string;model:string}
export const qwenDefaults=():QwenAsrConfig=>({baseUrl:'',model:'',flashModel:'',fileModel:'',language:''});
export const doubaoDefaults=():DoubaoAsrConfig=>({baseUrl:'https://openspeech.bytedance.com',key:'',legacyAuth:false,appId:'',resourceId:'',model:''});
export function copyQwen(source:QwenAsrConfig,trim=false):QwenAsrConfig{
  const f=(s:string)=>trim?s.trim():s;
  return {baseUrl:f(source.baseUrl),model:f(source.model),flashModel:f(source.flashModel),fileModel:f(source.fileModel),language:f(source.language)};
}
export function copyDoubao(source:DoubaoAsrConfig,trim=false):DoubaoAsrConfig{
  const f=(s:string)=>trim?s.trim():s;
  return {baseUrl:f(source.baseUrl),model:f(source.model),key:f(source.key),resourceId:f(source.resourceId),
    appId:f(source.appId),legacyAuth:source.legacyAuth};
}
export function realtime(engine:SpeechEngine):engine is RealtimeEngine{return engine==='qwenRealtime'||engine==='doubao';}
export const streamFrameBudget=2*1024*1024;
export const qwenRealtimeModel='qwen3-asr-flash-realtime';
export const flashModel='qwen3-asr-flash';
export const fileModel='qwen3-asr-flash-filetrans';
export const doubaoAsrResource='volc.seedasr.sauc.duration';
export const doubaoConcurrent='volc.seedasr.sauc.concurrent';
export const doubaoAsrModel='bigmodel';
export const sentenceSilenceValues=[1000,1500,2000,3000,0];
const header=(v:unknown)=>typeof v==='string'&&/^[!-~]+$/.test(v);
const field=(v:unknown)=>typeof v==='string'&&!/[\u0000-\u001f\u007f]/.test(v);
export function qwenEndpoint(account:CloudAccount):string{
  const custom=account.qwenAsr?.baseUrl?.trim();
  return custom?speechRoot(custom):account.international?'https://dashscope-intl.aliyuncs.com':'https://dashscope.aliyuncs.com';
}
export function validRealtimeFields(account:CloudAccount):boolean{
  const q=account.qwenAsr,d=account.doubaoAsr;
  return (q===undefined||!!q&&field(q.baseUrl)&&!!qwenEndpoint(account)&&field(q.model)&&field(q.flashModel)&&
    field(q.fileModel)&&field(q.language))&&
    (d===undefined||!!d&&!!speechRoot(d.baseUrl)&&typeof d.legacyAuth==='boolean'&&
      (d.key===''||header(d.key))&&(d.appId===''||header(d.appId))&&(d.resourceId===''||header(d.resourceId))&&field(d.model))&&
    (account.silenceMs===undefined||sentenceSilenceValues.includes(account.silenceMs));
}
export function readyStream(engine:RealtimeEngine,account:CloudAccount):boolean{
  if(!validRealtimeFields(account))return false;
  if(engine==='qwenRealtime')return header(account.key);
  const d=account.doubaoAsr;
  return !!d&&header(d.key)&&(!d.legacyAuth||header(d.appId));
}

export interface StreamHandshake { url:string;headers:Record<string,string> }
export function handshake(engine:RealtimeEngine,account:CloudAccount,id:()=>string):StreamHandshake{
  if(!readyStream(engine,account))throw Error('speech configuration');
  if(engine==='qwenRealtime'){
    const endpoint=qwenEndpoint(account).replace(/^https:/i,'wss:');
    const model=account.qwenAsr?.model.trim()||qwenRealtimeModel;
    return {url:endpoint+'/api-ws/v1/realtime?model='+encodeURIComponent(model),headers:{Authorization:'Bearer '+account.key}};
  }
  const d=account.doubaoAsr!;
  const headers:Record<string,string>={'X-Api-Resource-Id':d.resourceId||doubaoAsrResource,
    'X-Api-Request-Id':id(),'X-Api-Connect-Id':id()};
  if(d.legacyAuth){headers['X-Api-App-Key']=d.appId;headers['X-Api-Access-Key']=d.key;}
  else headers['X-Api-Key']=d.key;
  return {url:speechRoot(d.baseUrl).replace(/^https:/i,'wss:')+'/api/v3/sauc/bigmodel_async',headers};
}
export interface RealtimeCodec {
  encode(text:string):Uint8Array;
  text(bytes:Uint8Array):string;
  base64(bytes:Uint8Array):string;
  gzip(bytes:Uint8Array):Promise<Uint8Array>;
  gunzip(bytes:Uint8Array,maxBytes:number):Promise<Uint8Array>;
}
export interface SpeechUpdate {ready?:boolean;text?:string;endpoint?:boolean;complete?:boolean}
export type StreamData=string|Uint8Array;

export async function doubaoFrame(codec:RealtimeCodec,payload:Uint8Array,configuration:boolean,final:boolean):Promise<Uint8Array>{
  const data=await codec.gzip(payload);
  const frame=new Uint8Array(8+data.length);
  frame.set([0x11,configuration?0x10:final?0x22:0x20,configuration?0x11:0x01,0]);
  new DataView(frame.buffer).setUint32(4,data.length);
  frame.set(data,8);
  return frame;
}

async function doubaoResponse(codec:RealtimeCodec,data:Uint8Array){
  const view=new DataView(data.buffer,data.byteOffset,data.byteLength);
  const invalid=()=>Error('speech frame');
  let offset=(data[0]&15)*4;
  if(data.length<8||data.length>streamFrameBudget||data[0]>>4!==1||offset<4||offset>data.length-4)throw invalid();
  const type=data[1]>>4,flags=data[1]&15,compression=data[2]&15;
  if(type===15&&data.length>=offset+8)throw Error('speech server '+view.getInt32(offset));
  if(type!==9||flags>3||data[2]>>4!==1||compression>1)throw invalid();
  if(flags&1)offset+=4;
  if(offset+4>data.length||view.getUint32(offset)!==data.length-offset-4)throw invalid();
  let payload=data.subarray(offset+4);
  if(compression)payload=await codec.gunzip(payload,streamFrameBudget);
  if(payload.length>streamFrameBudget)throw invalid();
  const body=JSON.parse(codec.text(payload)) as {result?:{text?:string;utterances?:{definite?:boolean}[]}};
  if(!body||typeof body!=='object'||Array.isArray(body))throw invalid();
  return {result:body.result,final:(flags&2)!==0};
}

/** One stream. The caller serializes outgoing frames and server events in
 * separate queues. Socket closure alone is never a successful recognition. */
export class SpeechStream {
  private partial=new Map<string,string>();
  private done=new Set<string>();
  private pending:Uint8Array|undefined;
  private text='';
  private endpoint=false;
  private ready=false;
  private finished=false;
  private ended=false;
  constructor(private engine:RealtimeEngine,private account:CloudAccount,private codec:RealtimeCodec,private id:()=>string,private automaticEndpoint=true){}
  private event(type:string):{type:string;event_id:string}{return {type,event_id:this.id()};}
  async initial():Promise<StreamData>{
    const silence=(this.automaticEndpoint?(this.account.silenceMs??2000):0)||800;
    if(this.engine==='qwenRealtime'){
      const language=this.account.qwenAsr?.language.trim();
      return JSON.stringify({...this.event('session.update'),session:{input_audio_format:'pcm',sample_rate:16000,
        input_audio_transcription:language?{language}:{},turn_detection:{type:'server_vad',threshold:.2,silence_duration_ms:silence}}});
    }
    const request={user:{uid:this.id()},audio:{format:'pcm',codec:'raw',rate:16000,bits:16,channel:1},
      request:{model_name:this.account.doubaoAsr?.model.trim()||doubaoAsrModel,result_type:'full',enable_nonstream:true,
        show_utterances:true,end_window_size:silence,enable_itn:true,enable_punc:true}};
    const result=await doubaoFrame(this.codec,this.codec.encode(JSON.stringify(request)),true,false);
    this.ready=true;
    return result;
  }
  async push(audio:Uint8Array):Promise<StreamData|undefined>{
    if(!this.ready||this.finished||this.ended||audio.length%2)throw Error('speech frame');
    if(this.engine==='qwenRealtime')return JSON.stringify({...this.event('input_audio_buffer.append'),audio:this.codec.base64(audio)});
    const prior=this.pending;
    this.pending=audio.slice();
    if(!prior)return undefined;
    try{return await doubaoFrame(this.codec,prior,false,false);}finally{prior.fill(0);}
  }
  async finish():Promise<StreamData>{
    if(!this.ready||this.finished||this.ended)throw Error('speech frame');
    this.finished=true;
    if(this.engine==='qwenRealtime')return JSON.stringify(this.event('session.finish'));
    const prior=this.pending||new Uint8Array(0);this.pending=undefined;
    try{return await doubaoFrame(this.codec,prior,false,true);}finally{prior.fill(0);}
  }
  cancel():void{
    this.pending?.fill(0);this.pending=undefined;this.partial.clear();this.done.clear();this.text='';this.ended=true;
  }
  private shouldFinish(endpoint:boolean):boolean{
    if(!this.automaticEndpoint||!endpoint||this.endpoint||this.finished||this.account.silenceMs===0)return false;
    this.endpoint=true;
    return true;
  }
  async receive(data:StreamData):Promise<SpeechUpdate>{
    if(this.ended)return {};
    if(this.engine==='doubao'){
      if(typeof data==='string')throw Error('speech frame');
      const {result,final}=await doubaoResponse(this.codec,data);
      if(typeof result?.text==='string')this.text=result.text;
      if(final){this.ended=true;return {complete:true,text:this.text.trim()};}
      const endpoint=Array.isArray(result?.utterances)&&result.utterances.some(item=>item?.definite===true);
      return {text:this.text,endpoint:this.shouldFinish(endpoint)};
    }
    if((typeof data==='string'?utf8Size(data):data.length)>streamFrameBudget)throw Error('speech frame');
    const event=JSON.parse(typeof data==='string'?data:this.codec.text(data)) as
      {type:string;item_id?:string;transcript?:string;text?:string;stash?:string};
    const type=event.type,id=event.item_id||'',prefix='conversation.item.input_audio_transcription.';
    if(type==='session.updated'&&!this.ready){this.ready=true;return {ready:true};}
    if(type==='error'||type===prefix+'failed')throw Error('speech provider');
    const finalText=()=>Array.from(this.partial).filter(([k])=>this.done.has(k)).map(([,v])=>v).join('').trim();
    if(type==='session.finished'){this.ended=true;return {complete:true,text:finalText()};}
    if(type===prefix+'completed'){
      this.partial.set(id,event.transcript||'');this.done.add(id);
    }else if(type===prefix+'text'){
      if(!this.done.has(id))this.partial.set(id,(event.text||'')+(event.stash||''));
    }else return {};
    return {text:Array.from(this.partial.values()).join(''),endpoint:this.shouldFinish(type===prefix+'completed'&&!!finalText())};
  }
}
