import { common } from '@kit.AbilityKit';
import { VoiceDevice, VoiceStatus } from '../core/speech/voiceSession';
import { SpeechService } from '../../../default/ets/platform/SpeechService';

// The real Rollup build needs an explicit path across sourceRoots. Public SDK copies
// select the emulator target before building, as for the existing chat transport.
export class HarmonyVoiceDevice implements VoiceDevice {
  readonly available:boolean=SpeechService.supported;
  private service:SpeechService=new SpeechService();
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  foreground(active:boolean):void {if(active)SpeechService.foreground();else SpeechService.background();}
  start(result:(text:string)=>void,status:VoiceStatus):Promise<void>{return this.service.start(this.context,result,status);}
  speak(text:string,status:VoiceStatus,speed:number):Promise<void>{return this.service.speak(text,status,speed);}
  pause():void{this.service.pauseSpeech();}
  resume():void{this.service.resumeSpeech();}
  stopSpeaking():void{this.service.stopSpeaking();}
  finish():Promise<void>{return this.service.finish();}
  cancel():void{this.service.cancel();}
}
