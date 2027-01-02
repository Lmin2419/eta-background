// SpeechVoiceFields.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TtsEngine, TtsConnection, ttsDefaults, ttsModel } from '../../../core/speech/providerTts';
import { voiceGroup, voicePresets, needsDoubaoVoiceSelection } from '../../../core/speech/voiceCatalog';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangSpacing as G,PangTypography as T } from '../../../core/eta/pangTokens';
import { TypedText } from '../../../core/eta/typedText';
import { SpeechField } from './SpeechOssScreen';
import { voiceLabel,voiceSummary } from './VoiceCatalog';

export function voiceNote(speaker:TtsEngine,config:TtsConnection):Resource{
  const model=ttsModel(speaker,config);
  if(speaker==='qwen')return $r('app.string.speech_qwen_voice_note_dynamic',model);
  if(speaker==='doubao'&&voiceGroup(speaker,model)==='doubaoV3'){
    if(needsDoubaoVoiceSelection(config.voice))return $r('app.string.pang53_voice_i18n_doubao_tts_voice_not_found');
    return $r('app.string.pang53_speech_doubao_v3_voice_note',model);
  }
  if(speaker==='doubao')return voiceGroup(speaker,model)==='doubaoICL'?
    $r('app.string.speech_doubao_icl_voice_note',model):$r('app.string.speech_doubao_voice_note_dynamic',model);
  if(speaker==='gemini')return $r('app.string.speech_gemini_voice_note');
  if(speaker==='minimax')return $r('app.string.speech_minimax_voice_note');
  if(speaker==='mimo')return $r('app.string.speech_mimo_voice_note');
  if(speaker==='deepseek')return $r('app.string.speech_deepseek_voice_note');
  return $r('app.string.speech_openai_voice_note');
}

@Component
export struct SpeechVoiceFields {
  @Prop speaker:TtsEngine='system';
  @Prop config:TtsConnection=ttsDefaults().qwen;
  @Prop editing:boolean=false;
  @State private showing:boolean=false;
  private typed:TypedText=new TypedText();
  change:(voice:string,manual:boolean)=>void=()=>{};
  private presets():string[]{return voicePresets(voiceGroup(this.speaker,this.config.model));}
  private custom():boolean{return this.editing||!this.presets().includes(this.config.voice);}
  private label():Resource{
    return this.speaker==='mimo'?$r('app.string.speech_voice_manual'):$r('app.string.speech_voice_custom');
  }
  private choose(id:string):void{
    this.showing=false;
    if(id)this.change(id,false);
    else this.change(this.custom()?this.config.voice:'',true);
  }
  @Builder private options(){
    Menu(){
      ForEach(this.presets(),(voice:string)=>{
        MenuItem({content:voiceLabel(voice),labelInfo:voiceSummary(voice)}).id('speech-preset-'+voice)
          .selected(!this.custom()&&voice===this.config.voice).onClick(()=>{this.choose(voice);})
      },(voice:string)=>voice)
      MenuItem({content:this.label()}).selected(this.custom()).id('speech-preset-manual').onClick(()=>{this.choose('');})
    }
  }
  @Builder private picker(){
    Row({space:G.Sm}){
      Column(){
        Text($r('app.string.speech_voice')).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
        Text(this.custom()?this.label():voiceLabel(this.config.voice)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          .id('speech-voice-selected')
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      Image($r('app.media.ic_miuix_basic_arrow_up_down')).width(S.Dp10).height(G.Lg)
        .fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
    }.constraintSize({minHeight:G.MinTouchTarget}).id('speech-voice-picker')
      .onClick(()=>{this.showing=!this.showing;}).bindMenu(this.showing,this.options,{onDisappear:()=>{this.showing=false;}})
  }
  build(){
    Column({space:G.Sm}){
      if(!this.presets().length){
        SpeechField({controlId:'speech-tts-voice',scope:this.speaker,label:$r('app.string.speech_voice_id'),
          value:this.config.voice,change:(text:string)=>{this.change(text.trim(),true);}})
      }else{
        Row({space:G.Sm}){
          Row(){this.picker()}.layoutWeight(42)
          // A preset is read-only. Clearing the displayed ID explicitly enters
          // manual editing. Preserve the existing identifier, value and tap area.
          if(this.custom()){
            TextInput({text:this.typed.show(this.config.voice),placeholder:$r('app.string.speech_voice_id')})
              .id('speech-tts-voice').accessibilityText($r('app.string.speech_voice_id')).enableAutoFill(false)
              .layoutWeight(58).padding(G.Xs).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
              .backgroundColor(Color.Transparent).onChange((value:string)=>{this.change(this.typed.typed(value.trim()),true);})
          }else{
            Text(this.config.voice).id('speech-tts-voice').layoutWeight(58).padding(G.Xs).maxLines(2)
              .textOverflow({overflow:TextOverflow.Ellipsis}).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
              .onClick(()=>{this.showing=true;})
          }
          Button({type:ButtonType.Circle}){
            Image($r('app.media.ic_rounded_close')).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_secondary'))
          }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
            .id('speech-tts-voice-clear').accessibilityText($r('app.string.tool_clear_text'))
            .enabled(!!this.config.voice).onClick(()=>{this.change(this.typed.typed(''),true);})
        }.width('100%').constraintSize({minHeight:G.MinTouchTarget})
      }
    }.width('100%').padding(G.Lg)
  }
}
