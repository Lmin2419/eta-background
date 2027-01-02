import { SpeechBinding } from '../core/speech/boundSpeech';
import { SpeechRenderer,TtsConnection } from '../core/speech/providerTts';
import { CloudVoiceDevice } from './CloudVoiceDevice';
import { SpeechEngine,CloudAccount } from '../core/speech/cloudSpeech';
import { common } from '@kit.AbilityKit';
import { VoiceDevice, VoiceStatus } from '../core/speech/voiceSession';
import { SpeechService } from '../../../default/ets/platform/SpeechService';

// The real Rollup build needs an explicit path across sourceRoots. Public SDK copies
// select the emulator target before building, as for the existing chat transport.
export class HarmonyVoiceDevice implements VoiceDevice {
  readonly available:boolean=SpeechService.supported;
  private service:SpeechService=new SpeechService();
  private context:common.UIAbilityContext;
  readonly cloudAvailable:boolean;
  private cloud:CloudVoiceDevice;
  private usingCloud:boolean=false;
  private cloudReading:boolean=false;
  constructor(context:common.UIAbilityContext,cloud:CloudVoiceDevice){
    this.context=context;this.service.labels=context;this.cloud=cloud;this.cloudAvailable=cloud.available;
  }
  foreground(active:boolean):void {this.cloud.foreground(active);if(active)SpeechService.foreground();else SpeechService.background();}
  start(result:(text:string)=>void,status:VoiceStatus,engine:SpeechEngine='system',preview?:CloudAccount,automaticEndpoint?:boolean):Promise<void>{
    this.usingCloud=engine!=='system';
    return this.usingCloud?this.cloud.start(result,status,engine,preview,automaticEndpoint):this.service.start(this.context,result,status);
  }
  speak(text:string,status:VoiceStatus,speed:number,engine:SpeechRenderer='system',preview?:TtsConnection,binding?:SpeechBinding):Promise<void>{
    this.cloudReading=engine!=='system';
    return engine==='system'?this.service.speak(text,status,speed):this.cloud.player.speak(text,status,engine,preview,binding);
  }
  pause():void{if(this.cloudReading)this.cloud.player.pause();else this.service.pauseSpeech();}
  resume():void{if(this.cloudReading)this.cloud.player.resume();else this.service.resumeSpeech();}
  stopSpeaking():void{this.cloud.player.stop();this.service.stopSpeaking();this.cloudReading=false;}
  finish():Promise<void>{return this.usingCloud?this.cloud.finish():this.service.finish();}
  cancel():void{this.service.cancel();this.cloud.cancel();this.usingCloud=false;}
}
