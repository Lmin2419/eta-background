// SpeechModelFields.kt, SpeechModelCatalog.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { PangSpacing as G,PangTypography as T } from '../../../core/eta/pangTokens';
import { TypedText } from '../../../core/eta/typedText';

export function speechPresets(engine:string,synthesis:boolean):EtaDropdownItem[]{
  if(!synthesis){
    if(engine==='mimo')return [new EtaDropdownItem('mimo-v2.5-asr',$r('app.string.speech_model_mimo_asr_v25'))];
    if(engine==='openai')return [
      new EtaDropdownItem('gpt-transcribe',$r('app.string.speech_model_openai_asr_gpt_transcribe')),
      new EtaDropdownItem('gpt-4o-mini-transcribe',$r('app.string.speech_model_openai_asr_gpt4o_mini')),
      new EtaDropdownItem('whisper-1',$r('app.string.speech_model_openai_asr_whisper1'))];
    return [];
  }
  if(engine==='qwen')return [
    new EtaDropdownItem('qwen3-tts-flash',$r('app.string.speech_model_qwen_tts_flash')),
    new EtaDropdownItem('qwen3-tts-instruct-flash',$r('app.string.speech_model_qwen_tts_instruct_flash'))];
  if(engine==='doubao')return [
    new EtaDropdownItem('seed-tts-2.0',$r('app.string.speech_model_doubao_tts_2')),
    new EtaDropdownItem('doubao-seed-tts-3.0',$r('app.string.speech_model_doubao_tts_3')),
    new EtaDropdownItem('seed-icl-2.0',$r('app.string.speech_model_doubao_tts_icl_2'))];
  if(engine==='gemini')return [
    new EtaDropdownItem('gemini-3.8-flash-tts',$r('app.string.speech_gemini_flash')),
    new EtaDropdownItem('gemini-3.8-flash-lite-tts',$r('app.string.speech_gemini_flash_lite'))];
  if(engine==='minimax')return [
    new EtaDropdownItem('speech-2.8-turbo',$r('app.string.speech_minimax_turbo')),
    new EtaDropdownItem('speech-2.8-hd',$r('app.string.speech_minimax_hd')),
    new EtaDropdownItem('speech-2.6-turbo',$r('app.string.speech_minimax_26_turbo')),
    new EtaDropdownItem('speech-2.6-hd',$r('app.string.speech_minimax_26_hd'))];
  if(engine==='mimo')return [new EtaDropdownItem('mimo-v2.5-tts',$r('app.string.speech_model_mimo_tts_v25'))];
  if(engine==='openai')return [
    new EtaDropdownItem('gpt-4o-mini-tts',$r('app.string.speech_model_openai_tts_gpt4o_mini')),
    new EtaDropdownItem('tts-1',$r('app.string.speech_model_openai_tts_1')),
    new EtaDropdownItem('tts-1-hd',$r('app.string.speech_model_openai_tts_1_hd'))];
  return [];
}

/** Keep the chosen model ID next to its localized label. Clear switches to
 * manual mode. Choosing Custom explicitly pre-fills the current provider ID. */
@Component
export struct SpeechModelField {
  @Prop @Watch('reset') engine:string='';
  @Prop synthesis:boolean=false;
  @Prop value:string='';
  @Prop custom:boolean=false;
  @State private showing:boolean=false;
  @State private stacked:boolean=false;
  private typed:TypedText=new TypedText();
  change:(value:string,manual:boolean)=>void=()=>{};
  aboutToAppear():void{
    try{const ui=this.getUIContext();this.stacked=ui.px2vp(ui.fp2px(16))>21;}catch(_){}
  }
  private reset():void{this.showing=false;this.typed=new TypedText();}
  private control():string{return this.synthesis?'speech-tts-model':'speech-provider-model';}
  private title():Resource{return this.synthesis?$r('app.string.speech_tts_model'):$r('app.string.speech_asr_model');}
  private options():EtaDropdownItem[]{return speechPresets(this.engine,this.synthesis);}
  private manual():boolean{return this.custom||!this.options().some((it:EtaDropdownItem)=>it.id===this.value);}
  private name():ResourceStr{
    const selected=this.options().find((it:EtaDropdownItem)=>it.id===this.value);
    return this.custom||!selected?$r('app.string.speech_model_custom'):selected.label;
  }
  private choose(model:string,manual:boolean):void{
    this.reset();
    this.change(model.trim(),manual);
  }
  @Builder private menu(){
    Menu(){
      ForEach(this.options(),(item:EtaDropdownItem)=>{
        MenuItem({content:item.label,labelInfo:item.id}).id(this.control()+'-'+item.id)
          .selected(!this.manual()&&this.value===item.id).onClick(()=>this.choose(item.id,false))
      },(item:EtaDropdownItem)=>item.id)
      MenuItem({content:$r('app.string.speech_model_custom'),labelInfo:$r('app.string.speech_model_custom_summary')})
        .id(this.control()+'-custom').selected(this.manual()).onClick(()=>this.choose(this.value,true))
    }
  }
  @Builder private picker(){
    Row({space:G.Sm}){
      Column(){
        Text(this.title()).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
        Text(this.name()).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).id(this.control()+'-label')
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      Image($r('app.media.ic_miuix_basic_arrow_up_down')).width(10).height(G.Lg)
        .fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget}).id(this.control()+'-picker')
      .onClick(()=>{this.showing=!this.showing;}).bindMenu(this.showing,this.menu,{onDisappear:()=>{this.showing=false;}})
  }
  @Builder private idField(){
    Row(){
      if(this.manual()){
        TextInput({text:this.typed.show(this.value),placeholder:this.engine==='doubao'?
          $r('app.string.speech_resource_id_hint'):$r('app.string.speech_model_id')})
          .id(this.control()).enableAutoFill(false).layoutWeight(1).fontSize(T.Body).padding(G.Xs)
          .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary')).accessibilityText(this.title())
          .onChange((value:string)=>{this.change(this.typed.typed(value.trim()),true);})
      }else{
        Text(this.value).id(this.control()).layoutWeight(1).fontSize(T.Body).padding(G.Xs).fontColor($r('app.color.pang_text_primary'))
          .onClick(()=>{this.showing=true;})
      }
      Button({type:ButtonType.Circle}){
        Image($r('app.media.ic_rounded_close')).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_secondary'))
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
        .enabled(!!this.value).id(this.control()+'-clear').accessibilityText($r('app.string.tool_clear_text'))
        .onClick(()=>{this.choose('',true);})
    }.width('100%').constraintSize({minHeight:G.MinTouchTarget})
  }
  build(){
    if(this.stacked){
      Column(){this.picker();this.idField()}.width('100%')
    }else{
      Row({space:G.Sm}){
        Column(){this.picker()}.layoutWeight(42)
        Column(){this.idField()}.layoutWeight(58)
      }.width('100%')
    }
  }
}
