import type { SpeechBinding } from './boundSpeech';
import { ProbeResult,probeSpeech } from './systemSpeechProbe';
import { RunControl } from '../types';
import type { TranscriptRefiner } from './speechRefinement';
import { realtime } from './realtimeAsr';
import { SpeechRenderer,TtsConnection } from './providerTts';
import { SpeechEngine, CloudAccount } from './cloudSpeech';
import { VOICE_SILENCE_MS } from './voiceConversation';
// Adapted from ui/components/AgentChatInputBar.kt and ui/voice/SpeechInput.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { VoicePreferences, voiceDefaults } from './voicePreferences';
export type VoiceEvent='permissionGranted'|'permissionDenied'|'audioUnavailable'|'endpoint'|'processing'|'started'|'completed'|'failed';
export type VoiceStatus=(text:string,event?:VoiceEvent,code?:number)=>void;
export interface VoiceDevice {
  readonly available:boolean;
  readonly cloudAvailable?:boolean;
  foreground(active:boolean):void;
  start(result:(text:string)=>void,status:VoiceStatus,engine?:SpeechEngine,preview?:CloudAccount,automaticEndpoint?:boolean):Promise<void>;
  finish():Promise<void>;
  cancel():void;
  speak(text:string,status:VoiceStatus,speed:number,engine?:SpeechRenderer,preview?:TtsConnection,binding?:SpeechBinding):Promise<void>;
  pause():void;
  resume():void;
  stopSpeaking():void;
}
export interface SentenceCompletion {next:()=>void}
export interface VoiceTurn {owner:string;run:string;continuous:boolean}
export interface VoiceState {
  continuous:boolean;
  preferences:VoicePreferences;
  ready:boolean;
  available:boolean;
  cloudAvailable:boolean;
  phase:'idle'|'prompt'|'opening'|'listening'|'recognizing'|'preparing'|'playing'|'paused'|'waiting'|'error';
  hold:boolean;
  text:string;
}
export function emptyVoice():VoiceState {return {continuous:false,preferences:voiceDefaults(),ready:false,cloudAvailable:false,available:false,phase:'idle',hold:false,text:''};}

/** A session belongs to one visible page. Invalidate receipts before stopping the engine,
 * including when a permission dialog or an engine creation is still in flight. */
export class VoiceSession {
  private generation=0;
  private serverEndpoint=false;
  private silence:ReturnType<typeof setTimeout>|undefined;
  private pending:VoiceTurn|undefined;
  waiting():VoiceTurn|undefined{return this.pending;}
  awaitReply(owner:string,continuous:boolean):VoiceTurn{
    this.reset();
    this.owner=owner;
    this.state.continuous=continuous;
    this.state.phase='waiting';
    const turn:VoiceTurn={owner,run:'',continuous};
    this.pending=turn;
    this.changed();
    return turn;
  }
  private armSilence(token:number):void{
    if(this.serverEndpoint||!this.state.continuous||this.state.phase!=='listening'||this.generation!==token)return;
    clearTimeout(this.silence);
    this.silence=setTimeout(()=>{
      if(this.generation!==token||this.state.phase!=='listening')return;
      if(this.state.text.trim())void this.finish();
      else this.stop();
    },VOICE_SILENCE_MS);
  }
  private owner='';
  private state=emptyVoice();
  private releaseRequested=false;
  private completedText:string|null=null;
  private probing:RunControl|undefined;
  private refining:RunControl|undefined;
  constructor(private device:VoiceDevice|undefined,private changed:()=>void,private refiner?:TranscriptRefiner){}
  snapshot():VoiceState {return {...this.state,available:!!this.device?.available,cloudAvailable:!!this.device?.cloudAvailable};}
  sync(owner:string):void {if(this.owner&&this.owner!==owner)this.reset();}
  foreground(active:boolean):void {
    if(!active)this.stop();
    this.device?.foreground(active);
  }
  private reset():void {
    this.generation++;
    this.probing?.stop();this.probing=undefined;
    this.refining?.stop();this.refining=undefined;
    clearTimeout(this.silence);this.pending=undefined;
    this.owner='';
    this.releaseRequested=false;
    this.completedText=null;
    this.commit=()=>{};
    this.state=emptyVoice();
    this.device?.cancel();
    this.device?.stopSpeaking();
  }
  async probe(owner:string,progress:()=>void):Promise<ProbeResult|undefined>{
    if(!owner||this.state.phase!=='idle'&&this.state.phase!=='error')return {outcome:'busy'};
    this.reset();this.owner=owner;
    const token=this.generation,control=new RunControl();
    this.probing=control;this.state.phase='opening';this.changed();
    try{
      const result=await probeSpeech(this.device,control,progress);
      return token===this.generation?result:undefined;
    }finally{
      if(token===this.generation){this.reset();this.changed();}
    }
  }
  prompt(owner:string,engine:SpeechEngine='system'):void {
    if(!this.device||!(engine==='system'?this.device.available:this.device.cloudAvailable)||!owner)return;
    this.reset();this.owner=owner;this.state.phase='prompt';this.changed();
  }
  stop():void {if(!this.owner)return;this.reset();this.changed();}
  private failed(token:number,message:string):void {
    if(token!==this.generation)return;
    const owner=this.owner;
    this.reset();
    this.owner=owner;
    this.state.phase='error';
    this.state.text=message;
    this.changed();
  }
  async read(owner:string,text:string,speed:number=1,completed?:(()=>void)|SentenceCompletion,engine:SpeechRenderer='system',preview?:TtsConnection,binding?:SpeechBinding):Promise<void>{
    if(!this.device||!(engine==='system'?this.device.available:this.device.cloudAvailable)||!owner)return;
    this.reset();
    this.owner=owner;
    const token=this.generation;
    this.state.phase='preparing';
    this.state.continuous=typeof completed==='function';
    this.changed();
    if(token!==this.generation)return;
    try{
      await this.device.speak(text,(message,event)=>{
        if(token!==this.generation||this.state.phase==='paused'&&event!=='failed')return;
        if(event==='started'){
          this.state.phase='playing';
          this.changed();
        }else if(event==='completed'){
          this.reset();
          if(typeof completed==='function')completed();
          else completed?.next();
          this.changed();
        }else if(event==='failed')this.failed(token,message);
      },speed,engine,preview,binding);
    }catch(e){this.failed(token,e instanceof Error?e.message:'');}
  }
  togglePlayback():void {
    const token=this.generation;
    try{
      if(this.state.phase==='playing'){
        this.state.phase='paused';
        this.device?.pause();
      }else if(this.state.phase==='paused'){
        this.state.phase='preparing';
        this.device?.resume();
      }else return;
      this.changed();
    }catch(e){this.failed(token,e instanceof Error?e.message:'');}
  }
  async listen(owner:string,hold:boolean,accept:(text:string)=>void,continuous=false,engine:SpeechEngine='system',preview?:CloudAccount,refine=false):Promise<void>{
    if(!this.device||!(engine==='system'?this.device.available:this.device.cloudAvailable)||!owner)return;
    this.reset();
    this.owner=owner;
    const token=this.generation;
    this.serverEndpoint=realtime(engine);
    this.state={...emptyVoice(),phase:'opening',hold,continuous};
    this.changed();
    if(token!==this.generation)return;
    const commit=(text:string):void=>{
      if(token!==this.generation)return;
      if(!text.trim()){if(continuous)this.stop();else this.failed(token,'');return;}
      if(hold&&!this.releaseRequested){this.completedText=text;this.state.phase='recognizing';this.changed();return;}
      if(this.refining)return;
      const publish=(transcript:string):void=>{
        if(token!==this.generation)return;
        this.refining=undefined;
        this.reset();
        accept(transcript.trim());
        this.changed();
      };
      if(refine&&this.refiner){
        clearTimeout(this.silence);this.state.phase='recognizing';
        const control=new RunControl();this.refining=control;
        this.changed();
        if(token===this.generation)void this.refiner.refine(text,control).then(publish,()=>publish(text));
      }else publish(text);
    };
    this.commit=commit;
    try{
      await this.device.start(text=>{
        if(token!==this.generation||this.completedText!==null||this.refining)return;
        if(text!==this.state.text)this.armSilence(token);
        this.state.text=text;
        this.changed();
      },(message,event)=>{
        if(token!==this.generation||this.completedText!==null||this.refining)return;
        if(event==='failed')this.failed(token,message);
        else if(event==='endpoint'){
          if(continuous&&!hold&&this.serverEndpoint&&this.state.phase==='listening')void this.finish();
        }
        else if(event==='processing'){this.state.phase='recognizing';this.changed();}
        else if(event==='completed')commit(this.state.text);
      },engine,preview,continuous&&!hold);
      if(token===this.generation&&this.state.phase==='opening'){this.state.phase='listening';this.armSilence(token);this.changed();}
    }catch(e){this.failed(token,e instanceof Error?e.message:'');}

  }
  private commit:(text:string)=>void=()=>{};
  async finish():Promise<void>{
    if(this.state.phase==='opening'){this.stop();return;}
    if(this.completedText!==null){
      this.releaseRequested=true;
      this.commit(this.completedText);
      return;
    }
    if(this.state.phase==='recognizing'&&this.state.hold){this.releaseRequested=true;return;}
    if(this.state.phase!=='listening')return;
    this.releaseRequested=true;
    this.state.phase='recognizing';
    clearTimeout(this.silence);
    const token=this.generation;
    this.changed();
    if(token!==this.generation)return;
    try{await this.device?.finish();}
    catch(e){this.failed(token,e instanceof Error?e.message:'');}
  }
}

export function canDictate(voice:VoiceState):boolean{
  return voice.ready&&voice.preferences.recognition&&(voice.preferences.engine==='system'?voice.available:voice.cloudAvailable);
}
