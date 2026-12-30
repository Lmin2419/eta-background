import { BoundConnection } from '../core/speech/boundSpeech';
import { SpeechUpdate,realtime } from '../core/speech/realtimeAsr';
import { RealtimeSpeechDevice } from './RealtimeSpeechDevice';
import { CloudSpeechPlayer,losesSpeechFocus } from './CloudSpeechPlayer';
// Qwen file/flash speech recording and OSS transport for HarmonyOS.
// Adapted from agent/voice/FileSpeechRecognition.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Bytes } from './Utf8';
import { textSha256 } from './TextSha256';
import { audio } from '@kit.AudioKit';
import { abilityAccessCtrl,common,PermissionRequestResult } from '@kit.AbilityKit';
import { http } from '@kit.NetworkKit';
import { util } from '@kit.ArkTS';
import { deviceInfo } from '@kit.BasicServicesKit';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { CloudAccount,CloudSpeech,CloudSpeechStore,cloudReady,SpeechCrypto,SpeechEngine,SpeechHttp,speechFileTimeout } from '../core/speech/cloudSpeech';
import { ConversationStorage } from '../core/conversations';
import { DiagnosticLog } from '../core/diagnostics';
import { VoiceStatus } from '../core/speech/voiceSession';

class SpeechSignatures implements SpeechCrypto {
  encode(data:string):Uint8Array{return utf8Bytes(data);}
  base64(data:Uint8Array):string{return new util.Base64Helper().encodeToStringSync(data);}
  sha256(data:string):Promise<string>{return textSha256(data);}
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
      const cleanup=method==='DELETE';
      const options:http.HttpRequestOptions={method:verb,header:headers,usingCache:false,connectTimeout:cleanup?10000:15000,
        readTimeout:cleanup?10000:30000,maxRedirects:0,maxLimit:2*1024*1024,expectDataType:http.HttpDataType.STRING};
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
  readonly player:CloudSpeechPlayer;
  readonly available:boolean=deviceInfo.sdkApiVersion>=23;
  private store:CloudSpeechStore;
  private service:CloudSpeech;
  private context:common.UIAbilityContext;
  private engine:SpeechEngine='system';
  private socket:RealtimeSpeechDevice|undefined=undefined;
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
  private bound:BoundConnection|undefined=undefined;
  private diagnostics:DiagnosticLog|undefined=undefined;
  constructor(context:common.UIAbilityContext,store:CloudSpeechStore,journal:ConversationStorage,uuid:()=>string,diagnostics?:DiagnosticLog){
    this.player=new CloudSpeechPlayer(context,store,diagnostics);
    this.diagnostics=diagnostics;
    this.context=context;this.store=store;this.service=new CloudSpeech(new SpeechSignatures(),journal,uuid);
  }
  foreground(active:boolean):void{
    this.visible=active;
    if(!active){this.cancel();this.player.stop();}
  }
  private async release():Promise<void>{
    clearTimeout(this.timer);this.timer=-1;
    const recorder=this.capturer;this.capturer=undefined;
    if(!recorder)return;
    try{recorder.off('audioInterrupt');}catch(_){}
    try{recorder.off('readData');}catch(_){}
    try{await recorder.stop();}catch(_){}
    try{await recorder.release();}catch(_){this.diagnostics?.record('app','speech.asr.release');}
  }
  cancel():void{
    this.generation++;
    this.socket?.close();this.socket=undefined;
    this.network?.cancel();this.network=undefined;
    void this.release();
    this.account=undefined;this.bound=undefined;this.status=()=>{};this.result=()=>{};
    this.pcm.fill(0);this.pcm=new Uint8Array(0);this.used=0;
  }
  async start(result:(text:string)=>void,status:VoiceStatus,engine:SpeechEngine,preview?:CloudAccount,automaticEndpoint?:boolean):Promise<void>{
    this.cancel();const token=this.generation;
    if(!this.available||!this.visible)throw Error('请在前台使用语音输入');
    let account:CloudAccount;
    let bound:BoundConnection|undefined=undefined;
    try{
      account=preview||await this.store.effective(engine);
      if(engine==='bound')bound=await this.store.boundInput(account);
    }catch(_){
      if(engine==='bound')throw Error(this.context.resourceManager.getStringSync($r('app.string.speech_bound_unavailable').id));
      this.diagnostics?.record('storage','speech.asr.read',engine);throw Error('无法读取语音设置，请返回后重试');}
    if(token!==this.generation)return;
    if(!cloudReady(engine,account)){
      this.diagnostics?.record('storage','speech.asr.configuration',engine);
      throw Error(this.context.resourceManager.getStringSync(this.failure(engine,'').id));
    }
    let permission:PermissionRequestResult;
    try{
      permission=await abilityAccessCtrl.createAtManager().requestPermissionsFromUser(this.context,['ohos.permission.MICROPHONE']);
    }catch(_){
      if(token!==this.generation||!this.visible)return;
      status('','audioUnavailable');
      throw Error(this.context.resourceManager.getStringSync($r('app.string.voice_i18n_recorder_init_failed').id));
    }
    if(token!==this.generation||!this.visible)return;
    if(permission?.authResults?.length!==1){
      status('','audioUnavailable');
      throw Error(this.context.resourceManager.getStringSync($r('app.string.voice_i18n_recorder_init_failed').id));
    }
    if(permission.authResults[0]!==0){
      status('','permissionDenied');
      throw Error(this.context.resourceManager.getStringSync($r('app.string.speech_mic_permission').id));
    }
    status('','permissionGranted');
    if(token!==this.generation||!this.visible)return;
    if(realtime(engine)){
      const socket=new RealtimeSpeechDevice(engine,account,automaticEndpoint===true);
      this.socket=socket;
      try{
        await socket.start((update:SpeechUpdate)=>{
          if(token!==this.generation||!this.visible)return;
          if(update.text!==undefined)result(update.text);
          if(token!==this.generation)return;
          if(update.complete){
            status('','completed');
            if(token===this.generation)this.cancel();
          }else if(update.endpoint&&automaticEndpoint)status('','endpoint');
        },(code:string)=>{
          if(token!==this.generation)return;
          const reason=this.streamFailure(engine,code);
          this.cancel();status(reason,'failed');
        });
        if(token!==this.generation||!this.visible)return;
      }catch(error){
        if(token!==this.generation)return;
        this.cancel();throw Error(this.streamFailure(engine,(error as Error).message));
      }
    }
    try{
      const recorder=await audio.createAudioCapturer({streamInfo:{samplingRate:audio.AudioSamplingRate.SAMPLE_RATE_16000,
        channels:audio.AudioChannel.CHANNEL_1,sampleFormat:audio.AudioSampleFormat.SAMPLE_FORMAT_S16LE,
        encodingType:audio.AudioEncodingType.ENCODING_TYPE_RAW},capturerInfo:{source:audio.SourceType.SOURCE_TYPE_MIC,capturerFlags:0}});
      if(token!==this.generation||!this.visible){await recorder.release();return;}
      this.account=account;this.engine=engine;this.bound=bound;
      this.status=status;this.result=result;this.capturer=recorder;
      this.pcm=new Uint8Array(this.socket?0:1920000);
      const limit=():void=>{
        if(token!==this.generation||this.capturer!==recorder)return;
        this.cancel();status(this.context.resourceManager.getStringSync($r('app.string.voice_i18n_recording_too_long').id),'failed');
      };
      recorder.on('audioInterrupt',(event:audio.InterruptEvent)=>{
        if(token!==this.generation||this.capturer!==recorder||!losesSpeechFocus(event))return;
        this.cancel();
        status(this.context.resourceManager.getStringSync($r('app.string.voice_i18n_audio_focus_unavailable').id),'failed');
      });
      recorder.on('readData',(buffer:ArrayBuffer)=>{
        if(token!==this.generation||this.capturer!==recorder)return;
        if(this.socket){this.socket.push(buffer);return;}
        const data=new Uint8Array(buffer,0,Math.min(this.pcm.length-this.used,buffer.byteLength));
        this.pcm.set(data,this.used);this.used+=data.length;
        if(this.used===this.pcm.length)limit();
      });
      await recorder.start();
      if(token===this.generation)this.timer=setTimeout(limit,60000);
    }catch(_){
      if(token!==this.generation)return;
      this.cancel();
      this.diagnostics?.record('app','speech.asr.microphone',engine);throw Error(this.context.resourceManager.getStringSync($r('app.string.voice_i18n_recorder_init_failed').id));
    }
  }
  private streamFailure(engine:SpeechEngine,code:string):string{
    const manager=this.context.resourceManager;
    if(engine==='doubao'&&/^speech server -?[0-9]{1,10}$/.test(code)){
      const id=$r('app.string.voice_i18n_doubao_asr_failed_code').id;
      this.diagnostics?.record('http','speech.asr.websocket',engine+' '+id);
      return manager.getStringSync(id,Number(code.slice('speech server '.length)));
    }
    const label=this.failure(engine,code);
    this.diagnostics?.record('http','speech.asr.websocket',engine+' '+label.id);
    return manager.getStringSync(label.id);
  }
  private failure(engine:SpeechEngine,code:string):Resource{
    if(code==='speech cleanup limit')return $r('app.string.voice_i18n_oss_pending_cleanup_limit');
    if(code==='speech cleanup')return $r('app.string.voice_i18n_oss_cleanup_record_failed');
    if(code==='speech task')return $r('app.string.voice_i18n_file_transcription_invalid_task_id');
    if(code==='speech binding')return $r('app.string.speech_bound_unavailable');
    if(engine==='bound')return $r('app.string.voice_i18n_network_unavailable');
    if(code==='speech opening'||code==='speech timeout')return $r('app.string.voice_i18n_service_timeout');
    if(code==='speech connection')return $r('app.string.voice_i18n_network_unavailable');
    if(code==='speech receive')return $r('app.string.voice_i18n_socket_receive_backpressure');
    if(code==='speech send')return $r('app.string.voice_i18n_socket_send_backpressure');
    if(engine==='qwenRealtime'&&code==='speech ended')return $r('app.string.voice_i18n_qwen_asr_connection_ended_early');
    if(engine==='doubao'){
      if(code==='speech ended')return $r('app.string.voice_i18n_doubao_asr_connection_ended_early');
      if(!code)return $r('app.string.voice_i18n_field_doubao_asr_credentials');
      return $r('app.string.voice_i18n_doubao_asr_invalid_frame');
    }
    if(engine==='mimo'){
      if(code==='speech missing')return $r('app.string.voice_i18n_mimo_asr_no_result');
      if(code==='speech incomplete')return $r('app.string.voice_i18n_mimo_asr_incomplete');
      if(code==='speech filtered')return $r('app.string.voice_i18n_mimo_asr_content_filter');
      if(code==='speech abnormal')return $r('app.string.voice_i18n_mimo_asr_abnormal_finish');
      if(code==='speech result')return $r('app.string.voice_i18n_mimo_asr_invalid_result');
      if(code==='audio length')return $r('app.string.voice_i18n_mimo_asr_size_limit');
      return $r('app.string.voice_i18n_mimo_asr_failed');
    }
    if(engine==='deepseek'){
      if(code==='audio length')return $r('app.string.voice_i18n_deepseek_asr_size_limit');
      if(code==='speech result')return $r('app.string.voice_i18n_deepseek_asr_invalid_result');
      return $r('app.string.voice_i18n_deepseek_asr_failed');
    }
    if(engine==='openai'){
      if(code==='audio length')return $r('app.string.voice_i18n_openai_asr_size_limit');
      if(code==='speech result')return $r('app.string.voice_i18n_openai_asr_invalid_result');
      return $r('app.string.voice_i18n_openai_asr_failed');
    }
    return $r('app.string.voice_i18n_qwen_asr_failed');
  }
  async finish():Promise<void>{
    if(!this.capturer||!this.account)return;
    const account=this.account,token=this.generation,engine=this.engine;
    await this.release();if(token!==this.generation)return;
    if(this.socket){this.status('','processing');await this.socket?.finish();return;}
    const network=new SpeechNetwork();this.network=network;
    const alive=():boolean=>this.visible&&token===this.generation;
    const pcm=this.pcm.slice(0,this.used);this.pcm.fill(0);
    let timeout=-1,expired=false;
    try{
      this.status('','processing');
      if(engine==='file')await this.service.retry(network,account.oss,alive);
      if(!alive())return;
      if(engine==='bound'){
        const now=await this.store.boundInput(account);
        if(!alive())return;
        if(!this.bound||now.base!==this.bound.base||now.key!==this.bound.key||
          now.choice.api!==this.bound.choice.api||now.choice.model!==this.bound.choice.model)throw Error('speech binding');
      }
      timeout=setTimeout(()=>{expired=true;network.cancel();},speechFileTimeout);
      const text=await this.service.transcribe(engine,account,pcm,network,alive,this.bound);
      if(!alive())return;
      if(expired)throw Error('speech timeout');
      this.result(text);this.status('','completed');
    }catch(error){
      if(alive()){
        const label=expired?$r('app.string.voice_i18n_service_timeout'):this.failure(engine,(error as Error).message);
        this.diagnostics?.record('http','speech.asr.transcribe',engine+' '+label.id);
        this.status(this.context.resourceManager.getStringSync(label.id),'failed');
      }
    }
    finally{clearTimeout(timeout);pcm.fill(0);if(token===this.generation)this.cancel();}
  }
}
