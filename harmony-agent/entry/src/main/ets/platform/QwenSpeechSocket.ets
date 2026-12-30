// Android StreamingSpeechSynthesis.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { webSocket } from '@kit.NetworkKit';
import { util } from '@kit.ArkTS';
import { TtsConnection } from '../core/speech/providerTts';
import { QwenSynthesis,qwenTtsSocket,ttsStreamTimeout } from '../core/speech/realtimeTts';
import { streamFrameBudget } from '../core/speech/realtimeAsr';

export class QwenSpeechSocket {
  private socket:webSocket.WebSocket=webSocket.createWebSocket();
  private parser=new QwenSynthesis(()=>util.generateRandomUUID(),(raw:string)=>new util.Base64Helper().decodeSync(raw));
  private closed:boolean=false;
  private timer:number=-1;
  private opening:number=-1;
  private resolve:()=>void=()=>{};
  private reject:(error:Error)=>void=()=>{};
  private async write(messages:string[]):Promise<void>{
    try{
      for(let i=0;i<messages.length;i++){
        if(this.closed)return;
        if(!await this.socket.send(messages[i])){this.close('tts send');return;}
      }
    }catch(_){this.close('tts send');}
  }
  async run(config:TtsConnection,text:string,feed:(audio:Uint8Array)=>void):Promise<void>{
    const handshake=qwenTtsSocket(config);
    await new Promise<void>((resolve,reject)=>{
      this.resolve=resolve;this.reject=reject;
      this.timer=setTimeout(()=>this.close('tts timeout'),ttsStreamTimeout);
      this.opening=setTimeout(()=>this.close('tts timeout'),15000);
      try{
        this.socket.on('open',(error)=>{
          if(this.closed)return;
          if(error){this.close('tts connection');return;}
          clearTimeout(this.opening);
          try{void this.write([this.parser.open(config)]);}catch(_){this.close('tts send');}
        });
        this.socket.on('message',(error,data)=>{
          if(this.closed)return;
          if(error||!data||typeof data!=='string'&&(!data.byteLength||data.byteLength>streamFrameBudget)){
            this.close('tts receive');return;
          }
          try{
            const raw=typeof data==='string'?data:util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(new Uint8Array(data));
            const update=this.parser.receive(raw,text);
            if(update.write)void this.write(update.write);
            if(update.audio)feed(update.audio);
            if(update.complete)this.close('');
          }catch(e){
            this.close(e instanceof Error&&e.message.startsWith('tts ')?e.message:'tts receive');
          }
        });
        this.socket.on('close',()=>this.close('tts ended'));
        this.socket.on('error',()=>this.close('tts connection'));
        this.socket.connect(handshake.url,{header:handshake.headers}).then((ok:boolean)=>{
          if(!ok)this.close('tts connection');
        }).catch(()=>this.close('tts connection'));
      }catch(_){this.close('tts connection');}
    });
  }
  close(code:string='tts cancelled'):void{
    if(this.closed)return;
    this.closed=true;
    clearTimeout(this.timer);clearTimeout(this.opening);
    if(code)this.reject(Error(code));else this.resolve();
    try{void this.socket.close().catch(()=>{});}catch(_){}
  }
}
