// Qwen file/flash speech recording and OSS transport for HarmonyOS.
// Adapted from agent/voice/FileSpeechRecognition.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { audio } from '@kit.AudioKit';
import { abilityAccessCtrl,common } from '@kit.AbilityKit';
import { http } from '@kit.NetworkKit';
import { util } from '@kit.ArkTS';
import { deviceInfo } from '@kit.BasicServicesKit';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { CloudAccount,CloudSpeech,CloudSpeechStore,cloudReady,SpeechCrypto,SpeechEngine,SpeechHttp } from '../core/speech/cloudSpeech';
import { ConversationStorage } from '../core/conversations';
import { VoiceStatus } from '../core/speech/voiceSession';

class SpeechSignatures implements SpeechCrypto {
  encode(data:string):Uint8Array{return new util.TextEncoder().encodeInto(data);}
  base64(data:Uint8Array):string{return new util.Base64Helper().encodeToStringSync(data);}
  async sha256(data:string):Promise<string>{
    const digest=cryptoFramework.createMd('SHA256');
    await digest.update({data:this.encode(data)});
    const bytes=(await digest.digest()).data;
    let hex='';
    for(let i=0;i<bytes.length;i++)hex+=bytes[i].toString(16).padStart(2,'0');
    return hex;
  }
  async hmac(key:Uint8Array,data:string):Promise<Uint8Array>{
    const sym=await cryptoFramework.createSymKeyGenerator('HMAC').convertKey({data:key});
    try{
      const mac=cryptoFramework.createMac('SHA256');
      await mac.init(sym);await mac.update({data:this.encode(data)});
      return (await mac.doFinal()).data;
    }finally{sym.clearMem();}
  }
}
class SpeechNetwork implements SpeechHttp {
  private active:http.HttpRequest|undefined=undefined;
  private cancelled:boolean=false;
  cancel():void{
    this.cancelled=true;
    try{this.active?.destroy();}catch(_){}
    this.active=undefined;
  }
  async pause():Promise<void>{await new Promise<void>(resolve=>setTimeout(resolve,1500));}
  async send(method:'POST'|'PUT'|'GET'|'DELETE',url:string,headers:Record<string,string>,body?:string|Uint8Array):Promise<string>{
    if(deviceInfo.sdkApiVersion<23||this.cancelled&&method!=='DELETE')throw Error('语音请求不可用');
    const req=http.createHttp();
    if(method!=='DELETE')this.active=req;
    try{
      const verb=method==='DELETE'?http.RequestMethod.DELETE:method==='PUT'?http.RequestMethod.PUT:
        method==='GET'?http.RequestMethod.GET:http.RequestMethod.POST;
      const options:http.HttpRequestOptions={method:verb,header:headers,usingCache:false,connectTimeout:15000,
        readTimeout:30000,maxRedirects:0,maxLimit:2000000,expectDataType:http.HttpDataType.STRING};
      if(body!==undefined)options.extraData=typeof body==='string'?body:body.buffer as ArrayBuffer;
      const response=await req.request(url,options);
      if(response.responseCode<200||response.responseCode>=300)throw Error('语音服务不可用');
      return typeof response.result==='string'?response.result:'';
    }finally{
      if(req===this.active)this.active=undefined;
      try{req.destroy();}catch(_){}
    }
  }
}

export class CloudVoiceDevice {
  readonly available:boolean=deviceInfo.sdkApiVersion>=23;
  private store:CloudSpeechStore;
  private service:CloudSpeech;
  private context:common.UIAbilityContext;
  private engine:SpeechEngine='system';
  private network:SpeechNetwork|undefined=undefined;
  private capturer:audio.AudioCapturer|undefined=undefined;
  private timer:number=-1;
  private pcm:Uint8Array=new Uint8Array(0);
  private used:number=0;
  private generation:number=0;
  private visible:boolean=true;
  private result:(text:string)=>void=()=>{};
  private status:VoiceStatus=()=>{};
  private account:CloudAccount|undefined=undefined;
  constructor(context:common.UIAbilityContext,store:CloudSpeechStore,journal:ConversationStorage,uuid:()=>string){
    this.context=context;this.store=store;this.service=new CloudSpeech(new SpeechSignatures(),journal,uuid);
  }
  foreground(active:boolean):void{
    this.visible=active;
    if(!active)this.cancel();
  }
  private async release():Promise<void>{
    clearTimeout(this.timer);this.timer=-1;
    const recorder=this.capturer;this.capturer=undefined;
    if(recorder){await recorder.stop().catch(()=>{});await recorder.release().catch(()=>{});}
  }
  cancel():void{
    this.generation++;
    this.network?.cancel();this.network=undefined;
    void this.release();
    this.account=undefined;this.status=()=>{};this.result=()=>{};
    this.pcm.fill(0);this.pcm=new Uint8Array(0);this.used=0;
  }
  async start(result:(text:string)=>void,status:VoiceStatus,engine:SpeechEngine,preview?:CloudAccount):Promise<void>{
    this.cancel();const token=this.generation;
    if(!this.available||!this.visible)throw Error('请在前台使用语音输入');
    let account:CloudAccount;
    try{account=preview||await this.store.read();}catch(_){throw Error('无法读取语音设置，请返回后重试');}
    if(token!==this.generation)return;
    if(!cloudReady(engine,account))throw Error('请在语音设置中检查千问及录音存储配置');
    const permission=await abilityAccessCtrl.createAtManager().requestPermissionsFromUser(this.context,['ohos.permission.MICROPHONE']);
    if(token!==this.generation||!this.visible)return;
    if(permission.authResults.length!==1||permission.authResults[0]!==0)throw Error('未授予麦克风权限');
    try{
      const recorder=await audio.createAudioCapturer({streamInfo:{samplingRate:audio.AudioSamplingRate.SAMPLE_RATE_16000,
        channels:audio.AudioChannel.CHANNEL_1,sampleFormat:audio.AudioSampleFormat.SAMPLE_FORMAT_S16LE,
        encodingType:audio.AudioEncodingType.ENCODING_TYPE_RAW},capturerInfo:{source:audio.SourceType.SOURCE_TYPE_MIC,capturerFlags:0}});
      if(token!==this.generation||!this.visible){await recorder.release();return;}
      this.account=account;this.engine=engine;
      this.status=status;this.result=result;this.capturer=recorder;
      this.pcm=new Uint8Array(1920000);
      const limit=():void=>{
        if(token!==this.generation||this.capturer!==recorder)return;
        this.cancel();status('录音超过长度限制','failed');
      };
      recorder.on('readData',(buffer:ArrayBuffer)=>{
        if(token!==this.generation||this.capturer!==recorder)return;
        const data=new Uint8Array(buffer,0,Math.min(this.pcm.length-this.used,buffer.byteLength));
        this.pcm.set(data,this.used);this.used+=data.length;
        if(this.used===this.pcm.length)limit();
      });
      await recorder.start();
      if(token===this.generation)this.timer=setTimeout(limit,60000);
    }catch(_){
      if(token===this.generation)this.cancel();
      throw Error('无法使用麦克风');
    }
  }
  async finish():Promise<void>{
    if(!this.capturer||!this.account)return;
    const account=this.account,token=this.generation,engine=this.engine;
    await this.release();if(token!==this.generation)return;
    const network=new SpeechNetwork();this.network=network;
    const alive=():boolean=>this.visible&&token===this.generation;
    const pcm=this.pcm.slice(0,this.used);this.pcm.fill(0);
    try{
      this.status('','processing');
      if(engine==='file')await this.service.retry(network,account.oss);
      if(!alive())return;
      const text=await this.service.transcribe(engine,account,pcm,network,alive);
      if(!alive())return;
      if(text.length>8000)throw Error('识别结果过长');
      this.result(text);this.status('','completed');
    }catch(_){if(alive())this.status(this.context.resourceManager.getStringSync($r('app.string.voice_i18n_qwen_asr_failed').id),'failed');}
    finally{pcm.fill(0);if(token===this.generation)this.cancel();}
  }
}
