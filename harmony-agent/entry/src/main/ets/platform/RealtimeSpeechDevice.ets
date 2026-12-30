// SpeechSocket.kt and StreamingSpeechRecognition.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { webSocket } from '@kit.NetworkKit';
import { util } from '@kit.ArkTS';
import { zlib } from '@kit.BasicServicesKit';
import { CloudAccount } from '../core/speech/cloudSpeech';
import { RealtimeCodec,RealtimeEngine,SpeechStream,StreamData,SpeechUpdate,handshake,streamFrameBudget } from '../core/speech/realtimeAsr';
import { utf8Size } from '../core/eta/searchSuggestionsBudget';
import { utf8Bytes } from './Utf8';

function buffer(bytes:Uint8Array):ArrayBuffer{
  return bytes.buffer.slice(bytes.byteOffset,bytes.byteOffset+bytes.byteLength) as ArrayBuffer;
}

class SocketCodec implements RealtimeCodec {
  encode(text:string):Uint8Array{return utf8Bytes(text);}
  text(bytes:Uint8Array):string{return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(bytes);}
  base64(bytes:Uint8Array):string{return new util.Base64Helper().encodeToStringSync(bytes);}
  async gzip(bytes:Uint8Array):Promise<Uint8Array>{
    const api=await zlib.createZip();
    const maximum=await api.compressBound(bytes.length)+32;
    const target=new ArrayBuffer(maximum);
    const stream:zlib.ZStream={nextIn:buffer(bytes),availableIn:bytes.length,nextOut:target,availableOut:maximum};
    const initialized=await api.deflateInit2(stream,zlib.CompressLevel.COMPRESS_LEVEL_DEFAULT_COMPRESSION,
      zlib.CompressMethod.DEFLATED,31,zlib.MemLevel.MEM_LEVEL_DEFAULT,zlib.CompressStrategy.COMPRESS_STRATEGY_DEFAULT_STRATEGY);
    if(initialized!==zlib.ReturnStatus.OK)throw Error('speech compress');
    try{
      const status=await api.deflate(stream,zlib.CompressFlushMode.FINISH);
      // 系统不改传进去的对象，压了多少要另外问。
      const done=await api.getZStream();
      if(status!==zlib.ReturnStatus.STREAM_END||!done.totalOut||done.totalIn!==bytes.length)throw Error('speech compress');
      return new Uint8Array(target,0,done.totalOut);
    }finally{await api.deflateEnd(stream);}
  }
  async gunzip(bytes:Uint8Array,limit:number):Promise<Uint8Array>{
    const api=await zlib.createZip(),target=new ArrayBuffer(limit+1);
    const stream:zlib.ZStream={nextIn:buffer(bytes),availableIn:bytes.length,nextOut:target,availableOut:target.byteLength};
    if(await api.inflateInit2(stream,31)!==zlib.ReturnStatus.OK)throw Error('speech frame');
    try{
      const status=await api.inflate(stream,zlib.CompressFlushMode.FINISH);
      const done=await api.getZStream();
      if(status!==zlib.ReturnStatus.STREAM_END||!done.totalOut||done.totalOut>limit||done.totalIn!==bytes.length)throw Error('speech frame');
      return new Uint8Array(target,0,done.totalOut);
    }finally{await api.inflateEnd(stream);}
  }
}

/** A fresh connection per microphone gesture. Audio is accepted only after
 * the provider-specific handshake. Closing a canceled session drops every
 * pending callback and clears any captured PCM that hasn't been submitted. */
export class RealtimeSpeechDevice {
  private socket:webSocket.WebSocket=webSocket.createWebSocket();
  private stream:SpeechStream;
  private reader:Promise<void>=Promise.resolve();
  private writer:Promise<void>=Promise.resolve();
  private pending:number=0;
  private queued:number=0;
  private closed:boolean=false;
  private answered:boolean=false;
  private finishing:boolean=false;
  private engine:RealtimeEngine;
  private account:CloudAccount;
  private timer:number=-1;
  private lifetime:number=-1;
  private onUpdate:(value:SpeechUpdate)=>void=()=>{};
  private onFailure:(code:string)=>void=()=>{};
  private resolve:()=>void=()=>{};
  private reject:(error:Error)=>void=()=>{};
  constructor(engine:RealtimeEngine,account:CloudAccount,automaticEndpoint:boolean){
    this.engine=engine;this.account=account;
    this.stream=new SpeechStream(engine,account,new SocketCodec(),()=>util.generateRandomUUID(),automaticEndpoint);
  }
  private ready():void{
    if(this.closed||this.answered)return;
    this.answered=true;clearTimeout(this.timer);this.resolve();
  }
  private fail(code:string):void{
    if(this.closed)return;
    const answered=this.answered;
    if(!answered)this.reject(Error(code));
    this.close();
    if(answered)this.onFailure(code);
  }
  private async send(data:StreamData):Promise<void>{
    if(this.closed)return;
    const accepted=await this.socket.send(typeof data==='string'?data:buffer(data));
    if(!accepted)throw Error('speech send');
  }
  private incoming(data:StreamData):void{
    if(this.closed)return;
    if(++this.pending>32||(typeof data==='string'?utf8Size(data):data.length)>streamFrameBudget){
      this.fail('speech receive');return;
    }
    this.reader=this.reader.then(async()=>{
      this.pending--;
      if(this.closed)return;
      const update=await this.stream.receive(data);
      if(this.closed)return;
      if(update.ready)this.ready();
      this.onUpdate(update);
      if(update.complete)this.close();
    }).catch((e:Error)=>this.fail(e.message));
  }
  async start(update:(value:SpeechUpdate)=>void,failure:(code:string)=>void):Promise<void>{
    this.onUpdate=update;this.onFailure=failure;
    const config=handshake(this.engine,this.account,()=>util.generateRandomUUID());
    await new Promise<void>((resolve,reject)=>{
      this.resolve=resolve;this.reject=reject;
      this.lifetime=setTimeout(()=>this.fail('speech timeout'),90000);
      this.timer=setTimeout(()=>this.fail('speech opening'),15000);
      try{
        this.socket.on('open',(error)=>{
          if(this.closed)return;
          if(error){this.fail('speech connection');return;}
          this.writer=this.writer.then(async()=>{
            await this.send(await this.stream.initial());
            if(this.engine==='doubao')this.ready();
          }).catch((e:Error)=>this.fail(e.message));
        });
        this.socket.on('message',(error,data)=>{
          if(this.closed)return;
          if(error||!data||typeof data!=='string'&&!data.byteLength){this.fail('speech receive');return;}
          try{this.incoming(typeof data==='string'?data:new Uint8Array(data));}
          catch(_){this.fail('speech receive');}
        });
        this.socket.on('close',()=>{this.reader=this.reader.then(()=>this.fail('speech ended'));});
        this.socket.on('error',()=>this.fail('speech connection'));
        this.socket.connect(config.url,{header:config.headers}).then((accepted:boolean)=>{
          if(!accepted)this.fail('speech connection');
        }).catch(()=>this.fail('speech connection'));
      }catch(_){this.fail('speech connection');}
    });
  }
  push(data:ArrayBuffer):void{
    if(this.closed||!this.answered||this.finishing||!data.byteLength)return;
    this.queued+=data.byteLength;
    if(this.queued>256*1024){this.fail('speech send');return;}
    const bytes=new Uint8Array(data.slice(0));
    this.writer=this.writer.then(async()=>{
      try{
        if(this.closed)return;
        const frame=await this.stream.push(bytes);
        if(frame)await this.send(frame);
      }finally{this.queued-=bytes.length;bytes.fill(0);}
    }).catch((e:Error)=>this.fail(e.message));
  }
  async finish():Promise<void>{
    if(this.finishing||this.closed)return;
    this.finishing=true;
    this.writer=this.writer.then(async()=>{
      if(!this.closed)await this.send(await this.stream.finish());
    }).catch((e:Error)=>this.fail(e.message));
    await this.writer;
  }
  close():void{
    if(this.closed)return;
    this.closed=true;clearTimeout(this.timer);clearTimeout(this.lifetime);this.stream.cancel();
    if(!this.answered)this.reject(Error('speech cancelled'));
    try{void this.socket.close().catch(()=>{});}catch(_){}
  }
}
