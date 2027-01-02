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

 labels?:common.UIAbilityContext;
 private label(value:Resource):string{
  try{return this.labels?.resourceManager.getStringSync(value.id)||'';}catch(_){return '';}
 }
 private onStatus:VoiceStatus=()=>{};
 private async releaseRecorder(recorder:audio.AudioCapturer):Promise<void>{
  try{await recorder.stop();}catch(_){}
  try{await recorder.release();}catch(_){}
 }
 constructor(){SpeechService.active=this;}
 private async engine(result:(text:string)=>void,status:VoiceStatus):Promise<number>{
  this.cancel();this.onStatus=status;const gen=this.generation;
  try{
   const engine=await speechRecognizer.createEngine({language:'zh-CN',online:1});
   if(gen!==this.generation){try{engine.shutdown();}catch(_){}return gen;}
   this.recognizer=engine;
   const session=this.session=util.generateRandomUUID();
   let committed='';
   const active=(id:string):boolean=>gen===this.generation&&session===id&&this.recognizer===engine;
   engine.setListener({
    onStart:(id:string):void=>{if(active(id))status(this.label($r('app.string.pang53_system_speech_listen')),'started');},
    onEvent:():void=>{},
    onResult:(id:string,r:speechRecognizer.SpeechRecognitionResult):void=>{
     if(!active(id)||typeof r?.result!=='string'||!r.result)return;
     const text=committed+r.result;if(r.isFinal)committed=text;result(text);
    },
    onComplete:(id:string):void=>{
     if(!active(id))return;
     this.cancel();status(this.label($r('app.string.pang53_system_speech_complete')),'completed');
    },
    onError:(id:string,code:number):void=>{
     if(!active(id))return;
     this.cancel();status(this.label($r('app.string.pang53_system_speech_offline')),'failed',code);
    }
   });
   engine.startListening({sessionId:session,audioInfo:{audioType:'pcm',sampleRate:16000,soundChannel:1,sampleBit:16}});
   return gen;
  }catch(_){
   if(gen!==this.generation)return gen;
   this.cancel();
   throw Error(this.label($r('app.string.pang53_system_speech_offline')));
  }
 }
 async start(context:common.UIAbilityContext,result:(text:string)=>void,status:VoiceStatus):Promise<void>{
  this.cancel();this.labels=context;const request=this.generation;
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
  if(!SpeechService.visible)throw new Error(this.label($r('app.string.pang53_system_speech_foreground')));
  const gen=await this.engine(result,status);
  if(gen!==this.generation||!SpeechService.visible)return;
  try{const capturer=await audio.createAudioCapturer({streamInfo:{samplingRate:audio.AudioSamplingRate.SAMPLE_RATE_16000,channels:audio.AudioChannel.CHANNEL_1,sampleFormat:audio.AudioSampleFormat.SAMPLE_FORMAT_S16LE,encodingType:audio.AudioEncodingType.ENCODING_TYPE_RAW},capturerInfo:{source:audio.SourceType.SOURCE_TYPE_MIC,capturerFlags:0}});if(gen!==this.generation){await capturer.release();return;}this.capturer=capturer;
   capturer.on('audioInterrupt',(event:audio.InterruptEvent)=>{
    if(gen!==this.generation||this.capturer!==capturer)return;
    const hint=event.hintType;
    if(hint!==audio.InterruptHint.INTERRUPT_HINT_STOP&&hint!==audio.InterruptHint.INTERRUPT_HINT_PAUSE&&
       hint!==audio.InterruptHint.INTERRUPT_HINT_DUCK&&hint!==audio.InterruptHint.INTERRUPT_HINT_MUTE)return;
    this.cancel();status(this.label($r('app.string.voice_interruption_microphone_busy')),'failed');
   });
   capturer.on('readData',(buffer:ArrayBuffer):void=>{
    if(gen!==this.generation||this.capturer!==capturer||!buffer?.byteLength)return;
    try{this.recognizer?.writeAudio(this.session,new Uint8Array(buffer));}
    catch(_){this.cancel();status(this.label($r('app.string.pang53_system_speech_write')),'failed');}
   });
   await capturer.start();if(gen===this.generation)this.timer=setTimeout(()=>{if(gen===this.generation)void this.finish();},60000);
  }catch(_){
   if(gen!==this.generation)return;
   this.cancel();status('','audioUnavailable');
   throw Error(context.resourceManager.getStringSync($r('app.string.voice_i18n_recorder_init_failed').id));
  }
 }
 async transcribe(pcm:Uint8Array,result:(text:string)=>void,status:VoiceStatus):Promise<void>{
  const gen=await this.engine(result,status);
  if(gen!==this.generation)return;
  status(this.label($r('app.string.pang53_system_speech_recording')));
  for(let at=0;at<pcm.length;at+=3200){if(gen!==this.generation)return;this.recognizer?.writeAudio(this.session,pcm.slice(at,at+3200));await new Promise<void>(resolve=>setTimeout(resolve,100));}
  if(gen===this.generation)await this.finish();
 }
 async finish():Promise<void>{
  clearTimeout(this.timer);const gen=this.generation,c=this.capturer;this.capturer=undefined;
  if(c)await this.releaseRecorder(c);
  if(gen!==this.generation||!this.recognizer)return;
  const status=this.onStatus;
  this.timer=setTimeout(()=>{if(gen===this.generation){this.cancel();status(this.label($r('app.string.pang53_system_speech_timeout')),'failed');}},15000);
  try{this.recognizer.finish(this.session);}catch(_){if(gen===this.generation){this.cancel();status(this.label($r('app.string.pang53_system_speech_offline')),'failed');}}
 }
 cancel():void{this.generation++;clearTimeout(this.timer);const c=this.capturer;this.capturer=undefined;if(c)void this.releaseRecorder(c);const engine=this.recognizer;this.recognizer=undefined;this.onStatus=()=>{};try{engine?.cancel(this.session);}catch(_){}try{engine?.shutdown();}catch(_){}}
 async speak(text:string,status:VoiceStatus,speed:number=1):Promise<void>{
  this.speed=speed;
  this.stopSpeaking();if(this.speechCleanupFailed)throw new Error(this.label($r('app.string.pang53_system_speech_cleanup')));if(!SpeechService.visible)throw new Error(this.label($r('app.string.pang53_system_speech_foreground')));this.chunks=speechChunks(text);this.cursor=0;this.paused=false;if(!this.chunks.length)throw new Error(this.label($r('app.string.pang53_system_speech_empty')));
  const gen=this.speechGeneration;const speaker=await textToSpeech.createEngine({language:'zh-CN',person:13,online:1});if(gen!==this.speechGeneration||!SpeechService.visible){try{speaker.shutdown();}catch(_){this.speechCleanupFailed=true;}return;}this.speaker=speaker;
  this.speaker.setListener({onStart:(id:string):void=>{if(gen===this.speechGeneration&&!this.paused&&id===this.activeSpeechRequest&&id)status(this.label($r('app.string.pang53_system_speech_speaking')),'started');},
   onComplete:(id:string,response:textToSpeech.CompleteResponse):void=>{
    if(gen!==this.speechGeneration||this.paused||!speechPlaybackCompleted(this.activeSpeechRequest,id,response.type))return;
    // Clear before advancing so synthesis/duplicate completion for the completed chunk cannot consume the next one.
    this.activeSpeechRequest='';this.cursor++;if(this.cursor<this.chunks.length){try{this.playChunk();}catch(_){status(this.label($r('app.string.pang53_system_speech_failed')),'failed');}}else{this.releaseSpeech(false);status(this.speechCleanupFailed?this.label($r('app.string.pang53_system_speech_cleanup')):this.label($r('app.string.pang53_system_speech_spoken')),this.speechCleanupFailed?'failed':'completed');}
   },onStop:(id:string):void=>{
    if(gen!==this.speechGeneration||this.paused||id!==this.activeSpeechRequest||!id)return;
    this.releaseSpeech(false);status(this.label($r('app.string.voice_i18n_audio_focus_unavailable')),'failed');
   },onError:(id:string,code:number):void=>{if(gen!==this.speechGeneration||this.paused||id!==this.activeSpeechRequest||!id)return;this.stopSpeaking();status(this.label($r('app.string.pang53_system_speech_failed')),'failed');}});this.playChunk();
 }
 private playChunk():void{if(!this.speaker||this.paused||!SpeechService.visible)return;const id=util.generateRandomUUID();this.activeSpeechRequest=id;try{this.speaker.speak(this.chunks[this.cursor],{requestId:id,extraParams:{speed:this.speed}});}catch(e){this.stopSpeaking();throw e as Error;}}
 pauseSpeech():void{this.paused=true;this.activeSpeechRequest='';try{this.speaker?.stop();}catch(e){this.stopSpeaking();throw e as Error;}}
 resumeSpeech():void{if(this.paused&&this.speaker&&SpeechService.visible){this.paused=false;this.playChunk();}}
 stopSpeaking():void{this.releaseSpeech(true);}
 private releaseSpeech(stopPlayback:boolean):void{this.speechGeneration++;this.paused=true;this.activeSpeechRequest='';const speaker=this.speaker;this.speaker=undefined;this.chunks=[];if(stopPlayback)try{speaker?.stop();}catch(_){this.speechCleanupFailed=true;}try{speaker?.shutdown();}catch(_){this.speechCleanupFailed=true;}}
}
