import { SpeechBinding,boundChatRequest,boundChatAudio } from '../core/speech/boundSpeech';
// Harmony adapter for Android agent/voice/{SpeechPlaybackController,SpeechPcmOutput}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { audio } from '@kit.AudioKit';
import { QwenSpeechSocket } from './QwenSpeechSocket';
import { doubaoHttpFailure, doubaoV3Audio, isDoubaoV3, allowTtsFallback } from '../core/speech/doubaoTts';
import { SpeechBuffers,qwenStreamModel } from '../core/speech/realtimeTts';
import { http } from '@kit.NetworkKit';
import { common } from '@kit.AbilityKit';
import { deviceInfo } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { DiagnosticLog } from '../core/diagnostics';
import { VoiceStatus } from '../core/speech/voiceSession';
import { CloudSpeechStore } from '../core/speech/cloudSpeech';
import { TtsProvider, TtsConnection, TtsRequest, ttsAudio, ttsChunks, ttsRequest } from '../core/speech/providerTts';

/** SpeechAudioLease.kt ends the current utterance on any loss of audio focus.
 * Ignore gain and volume-restoration notifications, including late ones. */
export function losesSpeechFocus(event:audio.InterruptEvent):boolean{
  const hint=event.hintType;
  return hint===audio.InterruptHint.INTERRUPT_HINT_STOP||hint===audio.InterruptHint.INTERRUPT_HINT_PAUSE||
    hint===audio.InterruptHint.INTERRUPT_HINT_DUCK||hint===audio.InterruptHint.INTERRUPT_HINT_MUTE;
}

/** Each read is owned by the visible voice session. Do not submit another
 * segment after the user stops, navigates away or backgrounds the app. */
export class CloudSpeechPlayer {
  private context:common.UIAbilityContext;
  private store:CloudSpeechStore;
  private diagnostics?:DiagnosticLog;
  private generation:number=0;
  private active:http.HttpRequest|undefined=undefined;
  private session:QwenSpeechSocket|undefined=undefined;
  private renderer:audio.AudioRenderer|undefined=undefined;
  private paused:boolean=false;
  private playing:boolean=false;
  private releaseWait:()=>void=()=>{};
  private status:VoiceStatus=()=>{};
  constructor(context:common.UIAbilityContext,store:CloudSpeechStore,diagnostics?:DiagnosticLog){
    this.context=context;this.store=store;this.diagnostics=diagnostics;
  }
  private async request(input:TtsRequest,provider:TtsProvider,token:number):Promise<Uint8Array>{
    // The public SDK exposes maxRedirects starting at 23. Never send a provider
    // credential through an automatic cross-origin redirect.
    if(deviceInfo.sdkApiVersion<23||token!==this.generation)throw Error('tts unavailable');
    const request=http.createHttp();this.active=request;
    try{
      const options:http.HttpRequestOptions={method:http.RequestMethod.POST,header:input.headers,usingCache:false,
        connectTimeout:15000,readTimeout:90000,maxRedirects:0,maxLimit:100*1024*1024,
        expectDataType:(input.sse||input.ndjson||input.chatAudio)?http.HttpDataType.STRING:http.HttpDataType.ARRAY_BUFFER,extraData:input.body};
      const response=await request.request(input.url,options);
      if(token!==this.generation)throw Error('tts cancelled');
      if(response.responseCode<200||response.responseCode>=300){
        if(provider==='doubao')throw Error(doubaoHttpFailure(response.responseCode,
          typeof response.result==='string'?response.result:'',!!input.doubaoV3));
        throw Error('tts http '+response.responseCode);
      }
      const headers=response.header as Record<string,string>;
      const mime=headers['content-type']||headers['Content-Type']||'';
      const body=response.result;
      const decode=(value:string):Uint8Array=>new util.Base64Helper().decodeSync(value);
      if(input.doubaoV3&&typeof body==='string')return doubaoV3Audio(body,decode);
      if(input.chatAudio&&typeof body==='string')return boundChatAudio(body,decode);
      if((input.sse||input.ndjson)&&typeof body==='string')return ttsAudio(provider,mime,body,decode);
      if(!input.sse&&!input.ndjson&&body instanceof ArrayBuffer)return ttsAudio(provider,mime,new Uint8Array(body),decode);
      throw Error('tts audio');
    }finally{
      if(this.active===request)this.active=undefined;
      try{request.destroy();}catch(_){}
    }
  }
  private async release(renderer:audio.AudioRenderer):Promise<void>{
    try{renderer.off('audioInterrupt');}catch(_){}
    try{renderer.off('writeData');}catch(_){}
    try{await renderer.release();}catch(_){this.diagnostics?.record('app','speech.tts.release');}
  }
  private async stream(config:TtsConnection,text:string,token:number,doubao:boolean):Promise<boolean>{
    // As in SpeechPlaybackController, HTTP fallback is allowed only before
    // receiving a single audio frame. Never speak an already heard prefix twice.
    const socket=new QwenSpeechSocket(),queue=new SpeechBuffers();
    this.session=socket;
    let produced=false,playbackFailed=false;
    let playback:Promise<void>=Promise.resolve();
    try{
      try{
        await socket.run(config,text,(bytes:Uint8Array)=>{
          if(token!==this.generation){bytes.fill(0);return;}
          queue.feed(bytes);
          if(!produced){
            produced=true;
            playback=this.output(queue,token).catch(()=>{playbackFailed=true;socket.close('tts playback');});
          }
        },doubao);
      }finally{
        queue.finish();
        if(this.session===socket)this.session=undefined;
        socket.close();
        await playback;
      }
      if(playbackFailed)throw Error('tts playback');
      return true;
    }catch(e){
      if(token!==this.generation)return true;
      const code=(e as Error).message||'tts provider';
      if(!allowTtsFallback(produced,code))throw Error(code);
      this.diagnostics?.record('http','speech.tts.websocket.fallback',doubao?'doubao':'qwen');
      return false;
    }finally{queue.clear();}
  }
  private async output(pcm:Uint8Array|SpeechBuffers,token:number):Promise<void>{
    const renderer=await audio.createAudioRenderer({
      streamInfo:{samplingRate:audio.AudioSamplingRate.SAMPLE_RATE_24000,channels:audio.AudioChannel.CHANNEL_1,
        sampleFormat:audio.AudioSampleFormat.SAMPLE_FORMAT_S16LE,encodingType:audio.AudioEncodingType.ENCODING_TYPE_RAW},
      rendererInfo:{usage:audio.StreamUsage.STREAM_USAGE_AUDIOBOOK,rendererFlags:0}
    });
    if(token!==this.generation){await this.release(renderer);return;}
    this.renderer=renderer;
    try{
      let cursor=0;
      let consumed:()=>void=()=>{};
      const done=new Promise<void>(resolve=>{consumed=resolve;this.releaseWait=resolve;});
      renderer.on('audioInterrupt',(event:audio.InterruptEvent)=>{
        if(token!==this.generation||this.renderer!==renderer||!losesSpeechFocus(event))return;
        const report=this.status;
        this.stop();
        report(this.context.resourceManager.getStringSync($r('app.string.voice_i18n_audio_focus_unavailable').id),'failed');
      });
      renderer.on('writeData',(buffer:ArrayBuffer):audio.AudioDataCallbackResult=>{
        if(token!==this.generation||this.paused)return audio.AudioDataCallbackResult.INVALID;
        if(pcm instanceof SpeechBuffers){
          const filled=pcm.read(new Uint8Array(buffer));
          if(pcm.drained)setTimeout(consumed,0);
          return filled?audio.AudioDataCallbackResult.VALID:audio.AudioDataCallbackResult.INVALID;
        }
        if(cursor>=pcm.length)return audio.AudioDataCallbackResult.INVALID;
        const output=new Uint8Array(buffer),count=Math.min(output.length,pcm.length-cursor);
        output.set(pcm.subarray(cursor,cursor+count));cursor+=count;
        if(cursor===pcm.length){
          output.fill(0,count);
          // Finish outside the audio callback, once the final frame was submitted.
          setTimeout(consumed,0);
        }
        return audio.AudioDataCallbackResult.VALID;
      });
      await renderer.start();
      if(token!==this.generation)return;
      if(!this.playing){this.playing=true;this.status('','started');}
      await done;
      if(token===this.generation)await renderer.drain();
    }finally{
      if(this.renderer===renderer){
        this.renderer=undefined;
        this.releaseWait=()=>{};
        await this.release(renderer);
      }
    }
  }
  private failure(provider:TtsProvider,code:string):Resource{
    if(provider==='doubao'){
      if(code==='tts ended')return $r('app.string.pang53_voice_i18n_doubao_tts_connection_ended_early');
      if(code==='tts doubao auth')return $r('app.string.pang53_voice_i18n_http_auth_failed');
      if(code.startsWith('tts doubao ')){
        switch(code.split(' ')[2]){
          case 'invalid_api_key':return $r('app.string.pang53_voice_i18n_doubao_tts_invalid_api_key');
          case 'voice_access_denied':return $r('app.string.pang53_voice_i18n_doubao_tts_voice_access_denied');
          case 'model_access_denied':return $r('app.string.pang53_voice_i18n_doubao_tts_model_access_denied');
          case 'insufficient_credits':return $r('app.string.pang53_voice_i18n_doubao_tts_insufficient_credits');
          case 'voice_not_found':return $r('app.string.pang53_voice_i18n_doubao_tts_voice_not_found');
          case 'model_not_found':return $r('app.string.pang53_voice_i18n_doubao_tts_model_not_found');
          case 'rate_limited':return $r('app.string.pang53_voice_i18n_doubao_tts_rate_limited');
          case 'resource_not_granted':return $r('app.string.pang53_voice_i18n_doubao_tts_resource_not_granted');
          case 'voice_permission_denied':return $r('app.string.pang53_voice_i18n_doubao_tts_voice_permission_denied');
          case 'speaker_mismatch':return $r('app.string.pang53_voice_i18n_doubao_tts_speaker_mismatch');
          case 'invalid_params_code':return $r('app.string.pang53_voice_i18n_doubao_tts_invalid_params_code');
          case 'permission_denied':return $r('app.string.pang53_voice_i18n_doubao_tts_permission_denied');
        }
      }
    }
    if(code==='tts playback')return $r('app.string.voice_i18n_audio_playback_failed');
    if(code==='tts timeout')return $r('app.string.voice_i18n_service_timeout');
    if(code==='tts ended')return $r('app.string.voice_i18n_qwen_tts_connection_ended_early');
    if(code==='tts provider')return $r('app.string.voice_i18n_qwen_tts_stream_failed');
    if(code==='tts incomplete')return $r('app.string.voice_i18n_audio_incomplete');
    if(code==='tts format'||code==='tts audio')return $r('app.string.voice_i18n_audio_format_or_length_invalid');
    if(code==='tts filter')return $r('app.string.voice_i18n_mimo_tts_content_filter');
    if(provider==='qwen')return $r('app.string.voice_i18n_qwen_tts_failed');
    if(provider==='doubao')return $r('app.string.voice_i18n_doubao_tts_stream_failed');
    if(provider==='gemini')return $r('app.string.voice_i18n_gemini_tts_failed');
    if(provider==='minimax')return $r('app.string.voice_i18n_minimax_tts_invalid_config');
    if(provider==='deepseek')return $r('app.string.voice_i18n_deepseek_tts_invalid_input');
    if(provider==='mimo')return $r('app.string.voice_i18n_mimo_tts_failed');
    return $r('app.string.voice_i18n_openai_tts_failed');
  }
  async speak(text:string,status:VoiceStatus,engine:TtsProvider|'bound',preview?:TtsConnection,binding?:SpeechBinding):Promise<void>{
    let provider:TtsProvider=engine==='bound'?'openai':engine;
    this.stop();
    const token=this.generation;
    this.status=status;
    let stage='settings';
    try{
      let config:TtsConnection;
      let chatAudio=false;
      if(engine==='bound'){
        const output=await this.store.boundSpeaker(binding);
        provider=output.provider;config=output.config;chatAudio=output.chatAudio;
      }else config=await this.store.effectiveTts(provider,preview);
      const chunks=ttsChunks(text);
      if(!chunks.length)throw Error('tts empty');
      if(token!==this.generation)return;
      stage='request';
      const doubao=provider==='doubao'&&isDoubaoV3(config.model);
      const streamed=engine!=='bound'&&(doubao||provider==='qwen'&&!!qwenStreamModel(config))&&
        await this.stream(config,text,token,doubao);
      for(let i=0;!streamed&&i<chunks.length;i++){
        if(token!==this.generation)return;
        if(this.paused)await new Promise<void>(resolve=>{this.releaseWait=resolve;});
        if(token!==this.generation)return;
        stage='request';
        const request=chatAudio?boundChatRequest(config,chunks[i]):
          ttsRequest(provider,config,chunks[i],util.generateRandomUUID(),util.generateRandomUUID());
        const pcm=await this.request(request,provider,token);
        try{
          if(token!==this.generation)return;
          stage='playback';
          await this.output(pcm,token);
        }finally{pcm.fill(0);}
      }
      if(this.paused&&token===this.generation)await new Promise<void>(resolve=>{this.releaseWait=resolve;});
      if(token===this.generation)status('','completed');
    }catch(error){
      if(token===this.generation){
        const label=stage==='settings'&&engine==='bound'?$r('app.string.speech_bound_unavailable'):stage==='playback'?$r('app.string.pang_speech_synthesis_unavailable'):this.failure(provider,(error as Error).message);
        this.diagnostics?.record(stage==='request'?'http':'app','speech.tts.'+stage,provider+' '+label.id);
        const detail=provider==='doubao'?/^tts doubao (?:invalid_params_code|permission_denied) ([a-z_]{1,48})$/.exec((error as Error).message):null;
        const message=detail?this.context.resourceManager.getStringSync(label.id,detail[1]):
          this.context.resourceManager.getStringSync(label.id);
        status(message,'failed');
      }
    }finally{if(token===this.generation)this.stop();}
  }
  pause():void{this.paused=true;}
  resume():void{
    if(!this.paused)return;
    this.paused=false;
    if(!this.renderer)this.releaseWait();
    this.status('','started');
  }
  stop():void{
    this.generation++;
    this.session?.close();this.session=undefined;
    this.paused=false;this.playing=false;
    this.releaseWait();this.releaseWait=()=>{};this.status=()=>{};
    try{this.active?.destroy();}catch(_){}
    this.active=undefined;
    const renderer=this.renderer;
    this.renderer=undefined;
    if(renderer)void this.release(renderer);
  }
}
