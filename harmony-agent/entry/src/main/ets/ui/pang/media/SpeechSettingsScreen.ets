// Adapted from ui/voice/SpeechSettingsScreen.kt, SpeechRecognitionScreen.kt and SpeechSynthesisScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { VoiceState, emptyVoice } from '../../../core/speech/voiceSession';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference, EtaRadioButtonPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
export struct SpeechSettingsScreen {
  @Prop voice:VoiceState=emptyVoice();
  controller:FoundationController|undefined=undefined;
  route:string='';
  @State private recognition:boolean=true;
  @State private synthesis:boolean=false;
  @State private speed:number=1;
  @State private sample:string='';
  @State private result:string='';
  @State private saving:boolean=false;
  @State private feedback:number=0;

  aboutToAppear():void{
    const pref=this.voice.preferences;
    this.recognition=pref.recognition;
    this.synthesis=pref.synthesis;
    this.speed=pref.speed;
    try{this.sample=this.getUIContext().getHostContext()?.resourceManager.getStringSync($r('app.string.speech_preview_default_text').id)||'';}catch(_){}
  }
  private async save():Promise<void>{
    if(this.saving||!this.controller)return;
    this.saving=true;this.feedback=0;
    try{
      if(this.route==='SpeechRecognition')await this.controller.saveVoiceSettings({recognition:this.recognition});
      else await this.controller.saveVoiceSettings({synthesis:this.synthesis,speed:this.speed});
      this.feedback=1;
    }catch(_){this.feedback=-1;}
    finally{this.saving=false;}
  }
  private async changeAssistant(autoSpeak:boolean,continuous:boolean):Promise<void>{
    if(!this.controller||this.saving)return;
    this.saving=true;this.feedback=0;
    try{await this.controller.saveVoiceSettings({autoSpeak,continuous});}
    catch(_){this.feedback=-1;}
    finally{this.saving=false;}
  }
  private test():void {
    if(this.voice.phase!=='idle'&&this.voice.phase!=='error'){
      if(this.voice.phase==='listening')void this.controller?.voice.finish();
      else this.controller?.voice.stop();
      return;
    }
    this.result='';this.feedback=0;
    if(this.route==='SpeechRecognition')this.controller?.previewRecognition((text:string)=>{this.result=text;});
    else this.controller?.previewSpeech(this.sample,this.speed);
  }
  private testLabel():Resource{
    if(this.voice.phase==='idle'||this.voice.phase==='error')return this.route==='SpeechRecognition'?$r('app.string.speech_test_recognition'):$r('app.string.speech_preview_voice');
    return this.voice.phase==='listening'?$r('app.string.speech_test_finish'):$r('app.string.speech_preview_stop');
  }
  @Builder private note(text:ResourceStr){
    Text(text).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      .padding({left:S.Dp32,right:S.Dp32,bottom:S.Dp12})
  }
  @Builder private micIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_mic'),color:$r('app.color.eta_preference_blue')})
  }
  @Builder private speakerIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_volume_up'),color:$r('app.color.eta_preference_orange')})
  }
  @Builder private recognitionRow(){
    EtaArrowPreference({controlId:'speech-open-recognition',title:$r('app.string.speech_recognition_title'),
      summary:this.voice.preferences.recognition?$r('app.string.speech_asr_system'):$r('app.string.speech_recognition_disabled'),
      hasLeading:true,startAction:()=>{this.micIcon();},
      onAction:()=>{this.controller?.openLinePage('SpeechRecognition');}})
  }
  @Builder private synthesisRow(){
    EtaArrowPreference({controlId:'speech-open-synthesis',title:$r('app.string.speech_synthesis_title'),
      summary:this.voice.preferences.synthesis?$r('app.string.speech_asr_system'):$r('app.string.speech_tts_none'),
      hasLeading:true,startAction:()=>{this.speakerIcon();},
      onAction:()=>{this.controller?.openLinePage('SpeechSynthesis');}})
  }
  @Builder private assistantIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_record_voice_over'),color:$r('app.color.eta_preference_green')})
  }
  @Builder private assistant(){
    Column(){
      EtaSwitchPreference({controlId:'speech-auto-read',title:$r('app.string.speech_auto_speak'),
        summary:$r('app.string.speech_auto_speak_summary'),hasLeading:true,startAction:()=>{this.assistantIcon();},
        checked:this.voice.preferences.autoSpeak,isEnabled:!this.saving&&this.voice.preferences.synthesis,
        onCheckedChange:(value:boolean)=>{void this.changeAssistant(value,this.voice.preferences.continuous);}})
      EtaSwitchPreference({controlId:'speech-continuous',title:$r('app.string.voice38_continuous'),
        summary:$r('app.string.voice38_continuous_hint'),checked:this.voice.preferences.continuous,
        isEnabled:!this.saving&&this.voice.preferences.recognition&&this.voice.preferences.synthesis&&this.voice.preferences.autoSpeak,
        onCheckedChange:(value:boolean)=>{void this.changeAssistant(this.voice.preferences.autoSpeak,value);}})
    }
  }
  @Builder private recognitionService(){
    EtaSwitchPreference({controlId:'speech-recognition-enabled',title:$r('app.string.speech_recognition_enabled'),
      summary:$r('app.string.speech_asr_system'),checked:this.recognition,isEnabled:!this.saving,
      onCheckedChange:(value:boolean)=>{this.recognition=value;this.feedback=0;this.controller?.voice.stop();}})
  }
  @Builder private synthesisService(){
    Column(){
      EtaRadioButtonPreference({title:$r('app.string.speech_tts_none'),selected:!this.synthesis,
        onAction:()=>{this.synthesis=false;this.feedback=0;this.controller?.voice.stop();}})
      EtaRadioButtonPreference({title:$r('app.string.speech_asr_system'),selected:this.synthesis,
        onAction:()=>{this.synthesis=true;this.feedback=0;}})
    }
  }
  @Builder private sampleFields(){
    Column(){
      Row({space:S.Dp8}){
        Text($r('app.string.speech_speed')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
        Slider({value:this.speed,min:0.5,max:2,step:0.1}).layoutWeight(1).onChange((value:number)=>{this.speed=value;this.feedback=0;})
        Text(this.speed.toFixed(1)+'×').fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'))
      }.width('100%')
      if(this.voice.available){
        TextArea({text:this.sample,placeholder:$r('app.string.speech_preview_text')}).maxLength(500).minLines(2).maxLines(5)
          .onChange((text:string)=>{this.sample=text;})
      }
    }.width('100%').padding(S.Dp16)
  }
  @Builder private content(){
    Column(){
      if(!this.voice.ready){this.note($r('app.string.speech_load_failed'))}
      else if(this.route==='SpeechSettings'){
        EtaPreferenceGroupTitle({title:$r('app.string.speech_group_service')})
        EtaPreferenceGroup({content:()=>{this.recognitionRow();}})
        EtaPreferenceGroup({content:()=>{this.synthesisRow();}})
        EtaPreferenceGroupTitle({title:$r('app.string.speech_group_assistant')})
        EtaPreferenceGroup({content:()=>{this.assistant();}})
        if(this.feedback<0){this.note($r('app.string.speech_save_retry'))}
        this.note($r('app.string.speech_overview_note'))
      }else{
        if(this.feedback!==0){this.note(this.feedback===1?$r('app.string.speech_saved'):$r('app.string.speech_save_retry'))}
        if(this.route==='SpeechRecognition'){
          EtaPreferenceGroupTitle({title:$r('app.string.speech_group_service')})
          EtaPreferenceGroup({content:()=>{this.recognitionService();}})
        }else{
          EtaPreferenceGroupTitle({title:$r('app.string.speech_tts_service')})
          EtaPreferenceGroup({content:()=>{this.synthesisService();}})
          if(this.synthesis){EtaPreferenceGroup({content:()=>{this.sampleFields();}})}
        }
        if(this.route==='SpeechRecognition'?this.recognition:this.synthesis){
          if(this.voice.available){
            if(this.voice.phase==='error'){this.note(this.voice.text||$r('app.string.voice_no_speech'))}
            else if(this.result||this.voice.text){this.note($r('app.string.speech_test_result',this.result||this.voice.text))}
            if(this.route==='SpeechSynthesis'){this.note($r('app.string.speech_preview_note'))}
            EtaTextButton({text:this.testLabel(),controlId:'speech-test',isEnabled:this.route==='SpeechRecognition'||!!this.sample.trim(),
              onAction:()=>{this.test();}}).padding(S.Dp12)
          }else{this.note($r('app.string.voice_speech_no_service'))}
        }
        EtaTextButton({text:$r('app.string.speech_save'),controlId:'speech-save',primary:true,
          isEnabled:!this.saving,onAction:()=>{void this.save();}}).padding(S.Dp12)
      }
    }.width('100%').enabled(!this.saving)
  }
  build(){
    MiuixScaffoldPage({title:this.route==='SpeechRecognition'?$r('app.string.speech_recognition_title'):
      this.route==='SpeechSynthesis'?$r('app.string.speech_synthesis_title'):$r('app.string.speech_settings_title'),
      content:()=>{this.content();},onBack:()=>{this.controller?.back();}})
  }
}
