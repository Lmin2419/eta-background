// SpeechModelCatalog.kt and StreamingSpeechSynthesis.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TtsConnection,ttsRoot,ttsModel,validTts,ttsChunks } from './providerTts';
import { utf8Size } from '../eta/searchSuggestionsBudget';
import { streamFrameBudget,StreamHandshake } from './realtimeAsr';

export const ttsStreamBytes=24000*2*60*20;
export const ttsStreamTimeout=20*60000;

export function qwenStreamModel(config:TtsConnection):string{
  const explicit=config.streamModel?.trim();
  if(explicit)return explicit;
  const model=ttsModel('qwen',config);
  if(model==='qwen3-tts-flash'||model==='qwen3-tts-instruct-flash')return model+'-realtime';
  return /-realtime$/i.test(model)?model:'';
}

export function qwenTtsSocket(config:TtsConnection):StreamHandshake{
  const model=qwenStreamModel(config);
  if(!model||!validTts('qwen',config))throw Error('tts configuration');
  return {url:ttsRoot('qwen',config).replace(/^https:/i,'wss:')+'/api-ws/v1/realtime?model='+encodeURIComponent(model),
    headers:{Authorization:'Bearer '+config.key}};
}

export interface SpeechOutput {write?:string[];audio?:Uint8Array;complete?:boolean}
export class QwenSynthesis {
  private sent=false;
  private done=false;
  private bytes=0;
  constructor(private id:()=>string,private decode:(value:string)=>Uint8Array){}
  private event(type:string){return {type,event_id:this.id()};}
  open(config:TtsConnection):string{
    return JSON.stringify({...this.event('session.update'),session:{mode:'server_commit',voice:config.voice.trim(),
      language_type:'Auto',response_format:'pcm',sample_rate:24000}});
  }
  get produced():boolean{return this.bytes>0;}
  receive(raw:string,text:string):SpeechOutput{
    if(this.done)return {};
    if(utf8Size(raw)>streamFrameBudget)throw Error('tts receive');
    const event=JSON.parse(raw) as {type:string;delta?:string};
    if(event.type==='error')throw Error('tts provider');
    if(event.type==='session.updated'&&!this.sent){
      const chunks=ttsChunks(text);
      if(!chunks.length)throw Error('tts empty');
      this.sent=true;
      return {write:[...chunks.map(part=>JSON.stringify({...this.event('input_text_buffer.append'),text:part})),
        JSON.stringify(this.event('session.finish'))]};
    }
    if(event.type==='response.audio.delta'){
      if(!this.sent||typeof event.delta!=='string'||!event.delta||!/^[A-Za-z0-9+/]+={0,2}$/.test(event.delta))throw Error('tts audio');
      const audio=this.decode(event.delta);
      if(!audio.length||audio.length%2||this.bytes+audio.length>ttsStreamBytes)throw Error('tts audio');
      this.bytes+=audio.length;
      return {audio};
    }
    if(event.type==='session.finished'){
      if(!this.bytes)throw Error('tts incomplete');
      this.done=true;
      return {complete:true};
    }
    return {};
  }
}

/** Queues only the as-yet unplayed part of a single provider session. A
 * temporary lack of bytes never marks the renderer finished. */
export class SpeechBuffers{
  private frames:Uint8Array[]=[];
  private cursor=0;
  private bytes=0;
  private sealed=false;
  get drained():boolean{return this.sealed&&this.bytes===0;}
  get pending():number{return this.bytes;}
  feed(frame:Uint8Array):void{
    if(this.sealed||!frame.byteLength||frame.length%2||this.bytes+frame.length>ttsStreamBytes)throw Error('tts audio');
    this.frames.push(frame);
    this.bytes+=frame.length;
  }
  finish():void{this.sealed=true;}
  read(target:Uint8Array):boolean{
    if(!this.bytes||target.length%2||!target.length||(!this.sealed&&this.bytes<target.length))return false;
    let offset=0;
    while(offset<target.length&&this.frames.length){
      const frame=this.frames[0],count=Math.min(target.length-offset,frame.length-this.cursor);
      target.set(frame.subarray(this.cursor,this.cursor+count),offset);
      this.cursor+=count;offset+=count;this.bytes-=count;
      if(this.cursor===frame.length){
        this.cursor=0;frame.fill(0);this.frames.shift();
      }
    }
    if(offset<target.length)target.fill(0,offset);
    return true;
  }
  clear():void{
    this.sealed=true;
    for(const frame of this.frames)frame.fill(0);
    this.frames=[];this.cursor=0;this.bytes=0;
  }
}
