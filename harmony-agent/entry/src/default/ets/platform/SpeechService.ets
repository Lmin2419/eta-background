import { speechRecognizer, textToSpeech } from '@kit.CoreSpeechKit';
import { audio } from '@kit.AudioKit';
import { common, abilityAccessCtrl, PermissionRequestResult } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { speechChunks, speechPlaybackCompleted } from '../../../main/ets/core/audio';
import { VoiceStatus } from '../../../main/ets/core/speech/voiceSession';
export class SpeechService {
 static readonly supported=true;
 private static visible=true;
 static foreground():void{SpeechService.visible=true;}
 private speed:number=1;
 private speechGeneration=0;
 private static active:SpeechService|undefined;
 static background():void{SpeechService.visible=false;SpeechService.active?.cancel();SpeechService.active?.stopSpeaking();}
 private recognizer:speechRecognizer.SpeechRecognitionEngine|undefined;
 private capturer:audio.AudioCapturer|undefined;
 private speaker:textToSpeech.TextToSpeechEngine|undefined;
 private session='';private generation=0;private timer:number=-1;
 private chunks:string[]=[];private cursor=0;private paused=false;private activeSpeechRequest='';private speechCleanupFailed=false;

 private onStatus:VoiceStatus=()=>{};
 constructor(){SpeechService.active=this;}
 private async engine(result:(text:string)=>void,status:VoiceStatus):Promise<number>{
  this.cancel();this.onStatus=status;const gen=this.generation;
  const engine=await speechRecognizer.createEngine({language:'zh-CN',online:1});if(gen!==this.generation){engine.shutdown();throw new Error('语音已取消');}
  this.recognizer=engine;this.session=util.generateRandomUUID();let committed='';
  engine.setListener({onStart:():void=>{if(gen===this.generation)status('正在听…','started');},onEvent:():void=>{},onResult:(_id:string,r:speechRecognizer.SpeechRecognitionResult):void=>{if(gen!==this.generation)return;const text=committed+r.result;if(r.isFinal)committed=text;result(text);},onComplete:():void=>{if(gen===this.generation){this.cancel();status('转写完成，请检查后发送','completed');}},onError:(_id:string,code:number):void=>{if(gen===this.generation){this.cancel();status('语音服务不可用：'+code+'；请检查离线语音资源','failed',code);}}});
  engine.startListening({sessionId:this.session,audioInfo:{audioType:'pcm',sampleRate:16000,soundChannel:1,sampleBit:16}});return gen;
 }
 async start(context:common.UIAbilityContext,result:(text:string)=>void,status:VoiceStatus):Promise<void>{
  this.cancel();const request=this.generation;
  let permission:PermissionRequestResult;
  try{
    permission=await abilityAccessCtrl.createAtManager().requestPermissionsFromUser(context,['ohos.permission.MICROPHONE']);
  }catch(_){
    if(request!==this.generation)return;
    status('','audioUnavailable');
    throw Error(context.resourceManager.getStringSync($r('app.string.voice_i18n_recorder_init_failed').id));
  }
  if(request!==this.generation)return;
  if(permission?.authResults?.length!==1){
    status('','audioUnavailable');
    throw Error(context.resourceManager.getStringSync($r('app.string.voice_i18n_recorder_init_failed').id));
  }
  if(permission.authResults[0]!==0){
    status('','permissionDenied');
    throw Error(context.resourceManager.getStringSync($r('app.string.speech_mic_permission').id));
  }
  status('','permissionGranted');
  if(request!==this.generation)return;
  if(!SpeechService.visible)throw new Error('请在助手前台使用语音输入');
  const gen=await this.engine(result,status);
  try{const capturer=await audio.createAudioCapturer({streamInfo:{samplingRate:audio.AudioSamplingRate.SAMPLE_RATE_16000,channels:audio.AudioChannel.CHANNEL_1,sampleFormat:audio.AudioSampleFormat.SAMPLE_FORMAT_S16LE,encodingType:audio.AudioEncodingType.ENCODING_TYPE_RAW},capturerInfo:{source:audio.SourceType.SOURCE_TYPE_MIC,capturerFlags:0}});if(gen!==this.generation){await capturer.release();return;}this.capturer=capturer;
   capturer.on('readData',(buffer:ArrayBuffer):void=>{if(gen!==this.generation)return;try{this.recognizer?.writeAudio(this.session,new Uint8Array(buffer));}catch(_){this.cancel();status('语音写入失败','failed');}});await capturer.start();if(gen===this.generation)this.timer=setTimeout(()=>{if(gen===this.generation)void this.finish();},60000);
  }catch(_){
   if(gen!==this.generation)return;
   this.cancel();status('','audioUnavailable');
   throw Error(context.resourceManager.getStringSync($r('app.string.voice_i18n_recorder_init_failed').id));
  }
 }
 async transcribe(pcm:Uint8Array,result:(text:string)=>void,status:VoiceStatus):Promise<void>{
  const gen=await this.engine(result,status);status('正在转写所选音频…');
  for(let at=0;at<pcm.length;at+=3200){if(gen!==this.generation)return;this.recognizer?.writeAudio(this.session,pcm.slice(at,at+3200));await new Promise<void>(resolve=>setTimeout(resolve,100));}
  if(gen===this.generation){this.recognizer?.finish(this.session);this.timer=setTimeout(()=>this.cancel(),15000);}
 }
 async finish():Promise<void>{
  clearTimeout(this.timer);const gen=this.generation,c=this.capturer;this.capturer=undefined;
  if(c){await c.stop().catch(()=>{});await c.release().catch(()=>{});}
  if(gen!==this.generation||!this.recognizer)return;
  const status=this.onStatus;
  this.timer=setTimeout(()=>{if(gen===this.generation){this.cancel();status('语音识别服务无响应，请重试','failed');}},15000);
  try{this.recognizer.finish(this.session);}catch(_){if(gen===this.generation){this.cancel();status('语音识别不可用','failed');}}
 }
 cancel():void{this.generation++;clearTimeout(this.timer);const c=this.capturer;this.capturer=undefined;if(c)void c.stop().catch(()=>{}).finally(()=>c.release().catch(()=>{}));const engine=this.recognizer;this.recognizer=undefined;this.onStatus=()=>{};try{engine?.cancel(this.session);}catch(_){}try{engine?.shutdown();}catch(_){}}
 async speak(text:string,status:VoiceStatus,speed:number=1):Promise<void>{
  this.speed=speed;
  this.stopSpeaking();if(this.speechCleanupFailed)throw new Error('播报服务释放失败，请重新打开应用');if(!SpeechService.visible)throw new Error('请在助手前台使用播报');this.chunks=speechChunks(text);this.cursor=0;this.paused=false;if(!this.chunks.length)throw new Error('没有可播报的文字');
  const gen=this.speechGeneration;const speaker=await textToSpeech.createEngine({language:'zh-CN',person:13,online:1});if(gen!==this.speechGeneration||!SpeechService.visible){try{speaker.shutdown();}catch(_){this.speechCleanupFailed=true;}return;}this.speaker=speaker;
  this.speaker.setListener({onStart:(id:string):void=>{if(gen===this.speechGeneration&&!this.paused&&id===this.activeSpeechRequest&&id)status('正在播报','started');},
   onComplete:(id:string,response:textToSpeech.CompleteResponse):void=>{
    if(gen!==this.speechGeneration||this.paused||!speechPlaybackCompleted(this.activeSpeechRequest,id,response.type))return;
    // Clear before advancing so synthesis/duplicate completion for the completed chunk cannot consume the next one.
    this.activeSpeechRequest='';this.cursor++;if(this.cursor<this.chunks.length){try{this.playChunk();}catch(_){status('播报不可用','failed');}}else{this.releaseSpeech(false);status(this.speechCleanupFailed?'播报服务释放失败，请重新打开应用':'播报完成',this.speechCleanupFailed?'failed':'completed');}
   },onStop:():void=>{},onError:(id:string,code:number):void=>{if(gen!==this.speechGeneration||this.paused||id!==this.activeSpeechRequest||!id)return;this.stopSpeaking();status('播报不可用：'+code,'failed');}});this.playChunk();
 }
 private playChunk():void{if(!this.speaker||this.paused||!SpeechService.visible)return;const id=util.generateRandomUUID();this.activeSpeechRequest=id;try{this.speaker.speak(this.chunks[this.cursor],{requestId:id,extraParams:{speed:this.speed}});}catch(e){this.stopSpeaking();throw e as Error;}}
 pauseSpeech():void{this.paused=true;this.activeSpeechRequest='';try{this.speaker?.stop();}catch(e){this.stopSpeaking();throw e as Error;}}
 resumeSpeech():void{if(this.paused&&this.speaker&&SpeechService.visible){this.paused=false;this.playChunk();}}
 stopSpeaking():void{this.releaseSpeech(true);}
 private releaseSpeech(stopPlayback:boolean):void{this.speechGeneration++;this.paused=true;this.activeSpeechRequest='';const speaker=this.speaker;this.speaker=undefined;this.chunks=[];if(stopPlayback)try{speaker?.stop();}catch(_){this.speechCleanupFailed=true;}try{speaker?.shutdown();}catch(_){this.speechCleanupFailed=true;}}
}
