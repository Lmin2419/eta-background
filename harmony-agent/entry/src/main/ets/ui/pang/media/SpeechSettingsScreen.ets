import { BoundChoice,SpeechBinding,speechChoices,sameBinding,copyBinding } from '../../../core/speech/boundSpeech';
import { settingText } from '../shell/SettingText';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { SpeechSystemProbe } from './SpeechSystemProbe';
import { SpeechModelField,speechPresets } from './SpeechModelFields';
import { DoubaoAsrConfig,QwenAsrConfig,doubaoDefaults,qwenDefaults,copyDoubao,copyQwen,realtime,
  doubaoAsrModel,doubaoAsrResource,doubaoConcurrent,qwenRealtimeModel,flashModel,fileModel,sentenceSilenceValues } from '../../../core/speech/realtimeAsr';
import { SpeechCredentialsLost } from '../../../core/speech/cloudSpeech';
import { SpeechCredentialWarning } from './SpeechCredentialWarning';
// Adapted from ui/voice/SpeechSettingsScreen.kt, SpeechRecognitionScreen.kt and SpeechSynthesisScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { SpeechEngine, CloudAccount, cloudReady } from '../../../core/speech/cloudSpeech';
import { AsrConnections, AsrConnection, isProviderEngine, asrDefaults, speechRoot, changeConnection, connectionFor } from '../../../core/speech/providerAsr';
import { TtsConnection, TtsConnections, SpeechRenderer, TtsEngine, ttsDefaults, ttsSpeed, ttsStyle, validTts, changeTts, ttsRoot, ttsModel } from '../../../core/speech/providerTts';
import { voiceGroup, reconcileVoice } from '../../../core/speech/voiceCatalog';
import { SpeechVoiceFields,voiceNote } from './SpeechVoiceFields';
import { SpeechAccountVoiceSheet } from './SpeechAccountVoiceSheet';
import { SpeechField } from './SpeechOssScreen';
import { EtaOverlayDropdownPreference, EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { speechSpeedChoices, speechSpeedLabel } from '../../../core/speech/voicePreferences';
import { VoiceState, emptyVoice } from '../../../core/speech/voiceSession';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference,EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaSwitchPreference, EtaRadioButtonPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon,EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
export struct SpeechSettingsScreen {
  @Prop voice:VoiceState=emptyVoice();
  controller:FoundationController|undefined=undefined;
  route:string='';
  @State private recognition:boolean=true;
  @State private refine:boolean=false;
  @State private engine:SpeechEngine='system';
  @State private keyText:string='';
  @State private international:boolean=false;
  @State private qwenAsr:QwenAsrConfig=qwenDefaults();
  @State private doubaoAsr:DoubaoAsrConfig=doubaoDefaults();
  @State private silenceMs:number=2000;
  @State private advancedAsr:boolean=false;
  @State private customAsr:boolean=false;
  @State private accountLoaded:boolean=false;
  @State private connections:AsrConnections=asrDefaults();
  @State private hasDeepKey:boolean=false;
  @State private inputBinding:SpeechBinding|undefined=undefined;
  @State private outputBinding:SpeechBinding|undefined=undefined;
  @State private boundOutput:boolean=false;
  private engines:SpeechEngine[]=['system','bound','qwenRealtime','flash','file','doubao','mimo','deepseek','openai'];
  @State private lost:boolean=false;
  private credentialFailure:SpeechCredentialsLost|undefined=undefined;
  private disposed:boolean=false;
  private change:number=0;
  @State private synthesis:boolean=false;
  @State private speaker:TtsEngine='system';
  @State private tts:TtsConnections=ttsDefaults();
  @State private editingVoice:boolean=false;
  @State private customSpeaker:boolean=false;
  @State private advancedSpeaker:boolean=false;
  private speakers:SpeechRenderer[]=['system','bound','qwen','doubao','gemini','minimax','mimo','deepseek','openai'];
  @State private speed:number=1;
  private speeds:number[]=speechSpeedChoices(1);
  private speedItems:EtaDropdownItem[]=[];
  @State private sample:string='';
  @State private result:string='';
  @State private saving:boolean=false;
  @State private feedback:number=0;

  aboutToAppear():void{
    const pref=this.voice.preferences;
    this.recognition=pref.recognition;this.refine=pref.refineTranscript===true;
    this.engine=pref.engine;this.disposed=false;
    if(this.route!=='SpeechSettings'&&this.controller?.ports.cloudSpeech)void this.loadAccount();
    this.boundOutput=pref.tts==='bound';
    this.speaker=pref.tts==='bound'?'system':pref.tts||'system';
    this.synthesis=pref.synthesis;
    this.speed=pref.speed;
    this.speeds=speechSpeedChoices(pref.speed);
    this.speedItems=this.speeds.map((speed:number):EtaDropdownItem=>
      new EtaDropdownItem(String(speed),speechSpeedLabel(speed)));
    this.sample=settingText(this.getUIContext(),'speech_preview_default_text');
  }
  aboutToDisappear():void{this.disposed=true;this.change++;this.keyText='';this.doubaoAsr=doubaoDefaults();this.connections=asrDefaults();this.tts=ttsDefaults();}
  private async loadAccount():Promise<void>{
    try{
      const saved=await this.controller?.ports.cloudSpeech?.read();
      if(!saved||this.disposed)return;
      this.keyText=saved.key;this.international=saved.international;
      this.qwenAsr=saved.qwenAsr||qwenDefaults();
      this.doubaoAsr=saved.doubaoAsr||doubaoDefaults();
      this.silenceMs=saved.silenceMs??2000;
      this.inputBinding=saved.asrBinding;this.outputBinding=saved.ttsBinding;
      this.connections=saved.asr||asrDefaults();this.tts=saved.tts||ttsDefaults();
      this.hasDeepKey=!!this.controller?.ports.profiles.document.profiles.some(profile=>profile.isBuiltIn===true&&
        profile.id==='builtin-deepseek'&&profile.hasApiKey===true&&/^https:\/\/api\.deepseek\.com(\/|$)/i.test(speechRoot(profile.baseUrl)));
      this.accountLoaded=true;this.lost=false;this.credentialFailure=undefined;
    }catch(error){
      this.controller?.log('storage',error instanceof SpeechCredentialsLost?'speech.credentials.read':'speech.settings.load',this.route);
      if(!this.disposed){
        this.credentialFailure=error instanceof SpeechCredentialsLost?error:undefined;
        this.lost=true;
      }
    }
  }
  private modified():void{
    this.change++;this.feedback=0;this.result='';this.controller?.voice.stop();
  }
  private label(engine:SpeechEngine):Resource{
    if(engine==='bound')return $r('app.string.speech_bound_source');
    if(engine==='qwenRealtime')return $r('app.string.speech_asr_qwen_realtime');
    if(engine==='doubao')return $r('app.string.speech_asr_doubao');
    if(engine==='mimo')return $r('app.string.speech_asr_mimo');
    if(engine==='deepseek')return $r('app.string.speech_asr_deepseek');
    if(engine==='openai')return $r('app.string.speech_asr_openai');
    return engine==='flash'?$r('app.string.speech_asr_qwen_flash'):engine==='file'?$r('app.string.speech_asr_qwen_file'):$r('app.string.speech_asr_system');
  }
  private async account():Promise<CloudAccount|undefined>{
    const token=this.change;
    const saved=await this.controller?.ports.cloudSpeech?.read();
    if(!saved||this.disposed||token!==this.change||!this.accountLoaded)return undefined;
    if(this.engine==='bound'){
      if(!this.inputBinding){this.feedback=-9;return undefined;}
      saved.asrBinding=copyBinding(this.inputBinding);
      try{
        const bound=await this.controller?.ports.cloudSpeech?.boundInput(saved);
        if(this.disposed||token!==this.change)return undefined;
        if(bound)return saved;
      }catch(_){this.controller?.log('storage','speech.asr.binding');}
      this.feedback=-9;return undefined;
    }
    if(isProviderEngine(this.engine)){
      const connection=this.connection();
      if(!speechRoot(connection.baseUrl)){this.feedback=-4;return undefined;}
      if(this.engine==='openai'&&!connection.model.trim()){this.feedback=-5;return undefined;}
      saved.asr=changeConnection(saved.asr,this.engine,connection);
      const effective=await this.controller?.ports.cloudSpeech?.effective(this.engine,saved);
      if(token!==this.change||this.disposed)return undefined;
      if(!effective||!cloudReady(this.engine,effective)){this.feedback=-2;return undefined;}
      return effective;
    }
    saved.silenceMs=this.silenceMs;
    if(this.engine==='doubao'){
      if(!speechRoot(this.doubaoAsr.baseUrl)){this.feedback=-4;return undefined;}
      if(!this.doubaoAsr.key.trim()){this.feedback=-2;return undefined;}
      if(this.doubaoAsr.legacyAuth&&!this.doubaoAsr.appId.trim()){this.feedback=-8;return undefined;}
      saved.doubaoAsr=copyDoubao(this.doubaoAsr,true);
      if(!cloudReady(this.engine,saved)){this.feedback=-2;return undefined;}
      return saved;
    }
    if(this.qwenAsr.baseUrl.trim()&&!speechRoot(this.qwenAsr.baseUrl)){this.feedback=-4;return undefined;}
    saved.qwenAsr=copyQwen(this.qwenAsr,true);
    saved.key=this.keyText.trim();saved.international=this.international;
    if(!cloudReady(this.engine,saved)){
      this.feedback=cloudReady('flash',saved)?-3:-2;return undefined;
    }
    return saved;
  }
  private async save():Promise<void>{
    if(this.saving||!this.controller)return;
    this.saving=true;this.feedback=0;
    try{
      if(this.route==='SpeechRecognition'){
        this.controller.voice.stop();
        if(this.recognition&&this.engine!=='system'){
          const account=await this.account();
          if(!account)return;
          if(this.engine==='bound'){
            await this.controller.ports.cloudSpeech?.save({asrBinding:account.asrBinding});
          }else if(isProviderEngine(this.engine)){
            const separate=changeConnection(account.asr,this.engine,this.connection());
            await this.controller.ports.cloudSpeech?.save({asr:separate});
          }else if(this.engine==='doubao'){
            await this.controller.ports.cloudSpeech?.save({doubaoAsr:account.doubaoAsr,silenceMs:account.silenceMs});
          }else await this.controller.ports.cloudSpeech?.save({key:account.key,international:account.international,
            qwenAsr:account.qwenAsr,silenceMs:account.silenceMs});
        }
        await this.controller.saveVoiceSettings({recognition:this.recognition,engine:this.engine,refineTranscript:this.refine});
      }
      else{
        this.controller.voice.stop();
        if(this.synthesis&&this.boundOutput){
          if(!await this.validateBoundOutput())return;
          await this.controller.ports.cloudSpeech?.save({ttsBinding:this.outputBinding});
        }else if(this.synthesis&&this.speaker!=='system'){
          const config=await this.validatedSpeaker();
          const store=this.controller.ports.cloudSpeech;
          if(!config||!store)return;
          const saved=await store.read();
          await store.save({tts:changeTts(saved.tts,this.speaker,config)});
        }
        await this.controller.saveVoiceSettings({synthesis:this.synthesis,tts:this.boundOutput?'bound':this.speaker,speed:this.speed});
      }
      this.feedback=1;
    }catch(_){this.controller?.log('storage','speech.settings.save',this.route);this.feedback=-1;}
    finally{this.saving=false;}
  }
  private async changeAssistant(autoSpeak:boolean,continuous:boolean):Promise<void>{
    if(!this.controller||this.saving)return;
    this.saving=true;this.feedback=0;
    try{await this.controller.saveVoiceSettings({autoSpeak,continuous});}
    catch(_){this.feedback=-1;}
    finally{this.saving=false;}
  }
  private async test():Promise<void> {
    if(this.voice.phase!=='idle'&&this.voice.phase!=='error'){
      if(this.voice.phase==='listening')void this.controller?.voice.finish();
      else this.controller?.voice.stop();
      return;
    }
    this.result='';this.feedback=0;
    if(this.route==='SpeechRecognition'){
      let account:CloudAccount|undefined=undefined;
      if(this.engine!=='system'){
        try{account=await this.account();}catch(_){this.controller?.log('storage','speech.asr.test.load');this.feedback=-1;}
        if(!account||this.disposed||this.saving)return;
      }
      this.controller?.previewRecognition((text:string)=>{this.result=text;},this.engine,account,this.refine);
    }
    else if(this.boundOutput){
      if(await this.validateBoundOutput())this.controller?.previewSpeech(this.sample,1,'bound',undefined,this.outputBinding);
    }
    else if(this.speaker==='system')this.controller?.previewSpeech(this.sample,this.speed);
    else{
      try{
        const preview=await this.validatedSpeaker();
        if(preview&&!this.saving&&!this.disposed)this.controller?.previewSpeech(this.sample,preview.speed,this.speaker,preview);
      }catch(_){this.controller?.log('storage','speech.tts.test.load');this.feedback=-1;}
    }
  }
  private testLabel():Resource{
    if(this.voice.phase==='idle'||this.voice.phase==='error')return this.route==='SpeechRecognition'?$r('app.string.speech_test_recognition'):$r('app.string.speech_preview_voice');
    return this.voice.phase==='listening'?$r('app.string.speech_test_finish'):$r('app.string.speech_preview_stop');
  }
  @Builder private note(text:ResourceStr,bottom:number=S.Dp8){
    Text(text).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
      .padding({left:S.Dp32,right:S.Dp32,top:S.Dp8,bottom:bottom})
  }
  @Builder private micIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_mic'),color:$r('app.color.eta_preference_blue')})
  }
  @Builder private speakerIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_volume_up'),color:$r('app.color.eta_preference_orange')})
  }
  @Builder private recognitionRow(){
    EtaArrowPreference({controlId:'speech-open-recognition',title:$r('app.string.speech_recognition_title'),
      summary:this.voice.preferences.recognition?this.label(this.voice.preferences.engine):$r('app.string.speech_recognition_disabled'),
      hasLeading:true,startAction:()=>{this.micIcon();},
      onAction:()=>{this.controller?.openLinePage('SpeechRecognition');}})
  }
  @Builder private synthesisRow(){
    EtaArrowPreference({controlId:'speech-open-synthesis',title:$r('app.string.speech_synthesis_title'),
      summary:this.voice.preferences.synthesis?this.ttsLabel(this.voice.preferences.tts||'system'):$r('app.string.speech_tts_none'),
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
        isEnabled:!this.saving&&(this.voice.preferences.engine==='system'||realtime(this.voice.preferences.engine))&&this.voice.preferences.recognition&&this.voice.preferences.synthesis&&this.voice.preferences.autoSpeak,
        onCheckedChange:(value:boolean)=>{void this.changeAssistant(this.voice.preferences.autoSpeak,value);}})
    }
  }
  @Builder private recognitionService(){
    EtaSwitchPreference({controlId:'speech-recognition-enabled',title:$r('app.string.speech_recognition_enabled'),
      summary:$r('app.string.speech_recognition_enabled_summary'),checked:this.recognition,isEnabled:!this.saving,
      onCheckedChange:(value:boolean)=>{this.recognition=value;this.modified();}}).padding({top:S.Dp2,bottom:S.Dp2})
  }
  @Builder private engineChoice(){
    EtaOverlayDropdownPreference({controlId:'speech-engine',title:$r('app.string.speech_service_and_model'),
      items:this.engines.map((engine:SpeechEngine):EtaDropdownItem=>new EtaDropdownItem(engine,this.label(engine))),
      selectedIndex:this.engines.indexOf(this.engine),
      onSelectedIndexChange:(i:number)=>{if(this.engines[i]){this.modified();this.customAsr=false;this.advancedAsr=false;this.engine=this.engines[i];}}})
  }
  private connection():AsrConnection{
    return connectionFor(this.connections,this.engine);
  }
  private editConnection(change:(draft:AsrConnection)=>void):void{
    const current=this.connection();
    const next:AsrConnection={key:current.key,baseUrl:current.baseUrl,model:current.model,language:current.language};
    change(next);
    this.modified();this.connections=changeConnection(this.connections,this.engine,next);
  }
  private asrNote():Resource{
    switch(this.engine){
      case 'doubao':
      case 'qwenRealtime':return $r('app.string.speech_asr_note_streaming');
      case 'mimo':return $r('app.string.speech_asr_note_mimo');
      case 'deepseek':return $r('app.string.speech_asr_note_deepseek');
      case 'openai':return $r('app.string.speech_asr_note_openai');
      case 'flash':return $r('app.string.speech_asr_note_flash');
      default:return $r('app.string.speech_asr_note_file');
    }
  }
  private connectionNote():Resource{
    if(this.engine==='deepseek')return this.hasDeepKey&&speechRoot(this.connection().baseUrl).toLowerCase()==='https://api.deepseek.com'?
      $r('app.string.speech_deepseek_asr_connection_note_with_provider'):$r('app.string.speech_deepseek_asr_connection_note');
    return this.engine==='mimo'?$r('app.string.speech_mimo_asr_connection_note'):$r('app.string.speech_openai_asr_connection_note');
  }
  @Builder private providerFields(){
    Column(){
      if(this.engine==='mimo'){
        EtaOverlayDropdownPreference({controlId:'speech-asr-language',title:$r('app.string.speech_recognition_language'),
          items:[new EtaDropdownItem('auto',$r('app.string.speech_language_auto')),new EtaDropdownItem('zh',$r('app.string.speech_language_chinese')),
            new EtaDropdownItem('en',$r('app.string.speech_language_english'))],selectedIndex:['auto','zh','en'].indexOf(this.connection().language),
          onSelectedIndexChange:(i:number)=>{if(i>=0&&i<3)this.editConnection(value=>{value.language=['auto','zh','en'][i];});}})
      }
      Column({space:S.Dp12}){
        SpeechField({controlId:'speech-provider-key',scope:this.engine,label:$r('app.string.speech_api_key'),value:this.connection().key,secret:true,
          change:(text:string)=>this.editConnection(value=>{value.key=text;})})
        SpeechField({controlId:'speech-provider-url',label:$r('app.string.speech_base_url'),value:this.connection().baseUrl,
          change:(text:string)=>this.editConnection(value=>{value.baseUrl=text;})})
        if(this.engine==='mimo'||this.engine==='openai'){
          SpeechModelField({engine:this.engine,value:this.connection().model,custom:this.customAsr,
            change:(text:string,manual:boolean)=>{this.customAsr=manual;this.editConnection(value=>{value.model=text;});}})
        }
        if(this.engine==='openai'){
          SpeechField({controlId:'speech-provider-language',label:$r('app.string.speech_language_hint'),value:this.connection().language,
            change:(text:string)=>this.editConnection(value=>{value.language=text;})})
        }
      }.width('100%').padding(S.Dp16)
    }
  }
  private changeQwen(change:(draft:QwenAsrConfig)=>void):void{
    const draft=copyQwen(this.qwenAsr);change(draft);this.modified();this.qwenAsr=draft;
  }
  private changeDoubao(change:(draft:DoubaoAsrConfig)=>void):void{
    const draft=copyDoubao(this.doubaoAsr);change(draft);this.modified();this.doubaoAsr=draft;
  }
  private asrModels():EtaDropdownItem[]{
    const items:EtaDropdownItem[]=[];
    if(this.engine==='doubao'){
      items.push(new EtaDropdownItem(doubaoAsrResource,$r('app.string.speech_model_doubao_asr_duration')));
      items.push(new EtaDropdownItem(doubaoConcurrent,$r('app.string.speech_model_doubao_asr_concurrent')));
    }else if(this.engine==='qwenRealtime')items.push(new EtaDropdownItem(qwenRealtimeModel,$r('app.string.speech_model_qwen_asr_realtime')));
    else if(this.engine==='flash')items.push(new EtaDropdownItem(flashModel,$r('app.string.speech_model_qwen_asr_flash')));
    else if(this.engine==='file')items.push(new EtaDropdownItem(fileModel,$r('app.string.speech_model_qwen_asr_file')));
    items.push(new EtaDropdownItem('custom',$r('app.string.speech_model_custom')));
    return items;
  }
  private asrModelValue():string{
    if(this.engine==='doubao')return this.doubaoAsr.resourceId;
    return this.engine==='qwenRealtime'?this.qwenAsr.model:this.engine==='flash'?this.qwenAsr.flashModel:this.qwenAsr.fileModel;
  }
  private asrModelIndex():number{
    const items=this.asrModels(),id=this.asrModelValue().trim();
    if(this.customAsr||this.engine==='doubao'&&this.doubaoAsr.model.trim()!==''&&this.doubaoAsr.model.trim()!==doubaoAsrModel)return items.length-1;
    if(!id)return 0;
    const index=items.findIndex((item:EtaDropdownItem)=>item.id===id);
    return index<0?items.length-1:index;
  }
  private writeAsrModel(id:string,preset:boolean=false):void{
    if(this.engine==='doubao'){
      this.changeDoubao((draft:DoubaoAsrConfig)=>{draft.resourceId=id;if(preset)draft.model='';});
    }else{
      this.changeQwen((draft:QwenAsrConfig)=>{
        if(this.engine==='qwenRealtime')draft.model=id;
        else if(this.engine==='flash')draft.flashModel=id;
        else draft.fileModel=id;
      });
    }
  }
  private chooseAsrModel(index:number):void{
    const items=this.asrModels(),selected=items[index];
    if(!selected)return;
    this.customAsr=selected.id==='custom';
    if(this.customAsr)this.writeAsrModel(this.asrModelValue().trim()||items[0].id);
    else this.writeAsrModel(selected.id,true);
  }
  @Builder private asrModelFields(){
    EtaOverlayDropdownPreference({controlId:'speech-asr-model',title:$r('app.string.speech_asr_model'),
      items:this.asrModels(),selectedIndex:this.asrModelIndex(),onSelectedIndexChange:(index:number)=>this.chooseAsrModel(index)})
    if(this.asrModelIndex()===this.asrModels().length-1){
      this.note($r('app.string.speech_model_custom_summary'))
      Column({space:S.Dp12}){
        SpeechField({controlId:'speech-asr-model-id',scope:this.engine,
          label:this.engine==='doubao'?$r('app.string.speech_resource_id_hint'):$r('app.string.speech_model_id'),
          value:this.asrModelValue(),change:(text:string)=>this.writeAsrModel(text)})
        if(this.engine==='doubao'){
          SpeechField({controlId:'speech-asr-submodel',label:$r('app.string.speech_doubao_asr_model_name_hint'),
            value:this.doubaoAsr.model,change:(text:string)=>this.changeDoubao((draft:DoubaoAsrConfig)=>{draft.model=text;})})
        }
      }.padding(S.Dp16).width('100%')
    }
  }
  @Builder private credentials(){
    Column(){
      if(this.engine==='doubao'){
        Column({space:S.Dp12}){
          SpeechField({controlId:'speech-asr-key',scope:this.doubaoAsr.legacyAuth?'legacy':'doubao',
            label:this.doubaoAsr.legacyAuth?$r('app.string.speech_access_token'):$r('app.string.speech_api_key'),
            value:this.doubaoAsr.key,secret:true,change:(text:string)=>this.changeDoubao((draft:DoubaoAsrConfig)=>{draft.key=text;})})
          if(this.doubaoAsr.legacyAuth){
            SpeechField({controlId:'speech-asr-app-id',label:$r('app.string.speech_app_id'),value:this.doubaoAsr.appId,
              change:(text:string)=>this.changeDoubao((draft:DoubaoAsrConfig)=>{draft.appId=text;})})
          }
        }.padding(S.Dp16).width('100%')
      }else{
        EtaOverlayDropdownPreference({controlId:'speech-cloud-region',title:$r('app.string.speech_region'),
          items:[new EtaDropdownItem('beijing',$r('app.string.speech_region_beijing')),
            new EtaDropdownItem('singapore',$r('app.string.speech_region_singapore'))],selectedIndex:this.international?1:0,
          onSelectedIndexChange:(i:number)=>{this.modified();this.international=i===1;}})
        SpeechField({controlId:'speech-asr-key',scope:'qwen',label:$r('app.string.voice_i18n_field_qwen_asr_api_key'),value:this.keyText,secret:true,
          change:(value:string)=>{this.modified();this.keyText=value;}}).padding(S.Dp16)
        if(this.engine==='file'){
          EtaArrowPreference({controlId:'speech-oss-open',title:$r('app.string.speech_oss_configure'),
            onAction:()=>{this.modified();this.controller?.openLinePage('SpeechOss');}})
        }
      }
      EtaArrowPreference({controlId:'speech-asr-advanced',title:$r('app.string.speech_advanced'),
        summary:this.advancedAsr?$r('app.string.speech_collapse'):$r('app.string.speech_expand'),
        onAction:()=>{this.advancedAsr=!this.advancedAsr;}})
      if(this.advancedAsr){
        if(this.engine==='doubao'){
          EtaSwitchPreference({controlId:'speech-asr-legacy',title:$r('app.string.speech_legacy_auth'),
            checked:this.doubaoAsr.legacyAuth,onCheckedChange:(value:boolean)=>this.changeDoubao((item:DoubaoAsrConfig)=>{item.legacyAuth=value;})})
          SpeechField({controlId:'speech-asr-url',label:$r('app.string.speech_base_url'),value:this.doubaoAsr.baseUrl,
            change:(value:string)=>this.changeDoubao((draft:DoubaoAsrConfig)=>{draft.baseUrl=value;})}).padding(S.Dp16)
          this.note($r('app.string.speech_doubao_connection_advanced_note'))
        }else{
          SpeechField({controlId:'speech-asr-url',label:$r('app.string.speech_qwen_base_url_hint'),value:this.qwenAsr.baseUrl,
            change:(value:string)=>this.changeQwen((draft:QwenAsrConfig)=>{draft.baseUrl=value;})}).padding(S.Dp16)
          this.note($r('app.string.speech_qwen_base_url_note'))
        }
      }
      if(this.engine!=='doubao'){
        SpeechField({controlId:'speech-asr-language-code',label:$r('app.string.speech_language_hint'),value:this.qwenAsr.language,
          change:(value:string)=>this.changeQwen((draft:QwenAsrConfig)=>{draft.language=value;})}).padding(S.Dp16)
      }
    }
  }
  private silenceItems():EtaDropdownItem[]{
    return sentenceSilenceValues.map((ms:number):EtaDropdownItem=>new EtaDropdownItem(String(ms),ms===0?
      $r('app.string.speech_auto_send_off'):$r('app.string.speech_auto_send_seconds',String(ms/1000))));
  }
  private choices(output:boolean):BoundChoice[]{
    const profiles=this.controller?.ports.profiles.document.profiles;
    return profiles?speechChoices(profiles,output):[];
  }
  private bindingIndex(output:boolean):number{
    const selected=output?this.outputBinding:this.inputBinding;
    return 1+this.choices(output).findIndex((item:BoundChoice)=>sameBinding(selected,item.binding));
  }
  private bindingItems(output:boolean):EtaDropdownItem[]{
    const selected=output?this.outputBinding:this.inputBinding;
    const items:EtaDropdownItem[]=[new EtaDropdownItem('none',selected&&this.bindingIndex(output)===0?
      $r('app.string.speech_bound_unavailable'):$r('app.string.speech_bound_choose'))];
    const choices=this.choices(output);
    for(let i=0;i<choices.length;i++)items.push(new EtaDropdownItem(String(i),choices[i].label));
    return items;
  }
  private selectBinding(index:number,output:boolean):void{
    const item=this.choices(output)[index-1],binding=item?copyBinding(item.binding):undefined;
    this.modified();
    if(output)this.outputBinding=binding;else this.inputBinding=binding;
  }
  private async validateBoundOutput():Promise<boolean>{
    const token=this.change;
    try{
      if(this.outputBinding&&this.accountLoaded&&await this.controller?.ports.cloudSpeech?.boundSpeaker(this.outputBinding))
        return !this.disposed&&token===this.change;
    }catch(_){this.controller?.log('storage','speech.tts.binding');}
    this.feedback=-9;return false;
  }
  @Builder private bindingSelector(output:boolean){
    EtaOverlayDropdownPreference({controlId:output?'speech-bound-output':'speech-bound-input',
      title:$r('app.string.speech_bound_source'),singleLineValue:true,items:this.bindingItems(output),selectedIndex:this.bindingIndex(output),
      isEnabled:this.choices(output).length>0,onSelectedIndexChange:(index:number)=>this.selectBinding(index,output)})
  }
  @Builder private boundFields(output:boolean){
    if(this.lost){
      SpeechCredentialWarning({controller:this.controller,failure:this.credentialFailure,retry:()=>this.loadAccount()})
    }else if(this.accountLoaded){
      if(!output){this.note($r('app.string.speech_bound_hint'),S.Dp10)}
      EtaPreferenceGroup({content:()=>{this.bindingSelector(output);}})
      if(this.choices(output).length===0){this.note($r('app.string.speech_bound_empty'))}
      else if(output){this.note($r('app.string.speech_bound_hint'),S.Dp10)}
    }
  }
  @Builder private resultSettings(){
    Column(){
      if(realtime(this.engine)){
        EtaOverlayDropdownPreference({controlId:'speech-silence',title:$r('app.string.speech_auto_send_title'),
          items:this.silenceItems(),selectedIndex:sentenceSilenceValues.indexOf(this.silenceMs),
          onSelectedIndexChange:(index:number)=>{if(index>=0&&index<sentenceSilenceValues.length){this.modified();this.silenceMs=sentenceSilenceValues[index];}}})
      }
      EtaSwitchPreference({controlId:'speech-refine',title:$r('app.string.speech_refine_title'),summary:$r('app.string.speech_refine_summary'),
        checked:this.refine,onCheckedChange:(enabled:boolean)=>{this.modified();this.refine=enabled;}}).padding({top:S.Dp2,bottom:S.Dp2})
    }.width('100%')
  }
  @Builder private systemRecognition(){
    Column(){
      EtaOverlayDropdownPreference({title:$r('app.string.speech_system_service'),controlId:'speech-system-service',isEnabled:false,
        items:[new EtaDropdownItem('auto',this.voice.available?$r('app.string.speech_system_auto_with',$r('app.string.speech_system_on_device')):
          $r('app.string.speech_system_auto'))],selectedIndex:0})
      SpeechSystemProbe({controller:this.controller,available:this.voice.available}).padding({top:S.Dp2,bottom:S.Dp2})
    }.width('100%')
  }
  @Builder private asrService(){
    Column(){
      this.engineChoice()
      if(this.accountLoaded&&this.engine!=='system'&&this.engine!=='bound'&&!isProviderEngine(this.engine)){this.asrModelFields()}
    }.width('100%')
  }
  @Builder private cloudSettings(){
    EtaPreferenceGroup({content:()=>{this.asrService();}})
    if(this.engine==='system'){
      this.note($r('app.string.speech_asr_note_system'),S.Dp10)
      EtaPreferenceGroup({content:()=>{this.systemRecognition();}})
      this.note(this.voice.available?$r('app.string.speech_system_only_on_device'):$r('app.string.speech_system_none'))
    }else if(this.engine==='bound'){this.boundFields(false)}else{
      this.note(this.asrNote())
      if(this.lost){
        SpeechCredentialWarning({controller:this.controller,failure:this.credentialFailure,retry:()=>this.loadAccount()})
      }else if(this.accountLoaded){
        EtaPreferenceGroupTitle({title:$r('app.string.speech_group_connection')})
        if(isProviderEngine(this.engine)){
          EtaPreferenceGroup({content:()=>{this.providerFields();}})
          this.note(this.connectionNote())
        }else{
          EtaPreferenceGroup({content:()=>{this.credentials();}})
        }
        if(this.engine==='file'){this.note($r('app.string.speech_oss_note'))}
      }
    }
    EtaPreferenceGroupTitle({title:$r('app.string.speech_group_result')})
    EtaPreferenceGroup({content:()=>{this.resultSettings();}})
    if(realtime(this.engine)){this.note($r('app.string.speech_auto_send_note'))}
    if(this.engine==='system'||this.engine==='bound'){
      EtaPreferenceGroupTitle({title:$r('app.string.speech_test_recognition')})
      EtaPreferenceGroup({content:()=>{this.systemTest();}})
      this.note($r('app.string.speech_test_note'))
    }else if(this.canTest()){
      EtaPreferenceGroupTitle({title:$r('app.string.speech_test_recognition')})
      this.note($r('app.string.speech_test_note'))
    }else{this.note($r('app.string.microphone_reason'))}
  }
  @Builder private systemTest(){
    if(this.canTest()||this.engine==='bound'){
      EtaPreferenceRow({controlId:'speech-test',isEnabled:this.canTest()&&this.accountLoaded,title:this.testLabel(),onAction:()=>{void this.test();}})
    }else{
      EtaPreferenceRow({controlId:'speech-test-unavailable',title:$r('app.string.speech_test_recognition'),isEnabled:false,
        summary:$r('app.string.voice_speech_no_service')})
    }
  }
  private canTest():boolean{
    return (this.route==='SpeechRecognition'?this.engine:this.boundOutput?'bound':this.speaker)!=='system'?this.voice.cloudAvailable:this.voice.available;
  }
  private saveFeedback():Resource{
    if(this.feedback===1)return $r('app.string.speech_saved');
    if(this.feedback===-9)return $r('app.string.speech_bound_unavailable');
    if(this.feedback===-2)return $r('app.string.voice_i18n_config_required_field','API Key');
    if(this.feedback===-4)return $r('app.string.voice_i18n_config_base_url_invalid');
    if(this.feedback===-6)return $r('app.string.voice_i18n_config_required_field',$r('app.string.voice_i18n_field_tts_model'));
    if(this.feedback===-8)return $r('app.string.voice_i18n_config_required_field',$r('app.string.speech_app_id'));
    if(this.feedback===-7)return $r('app.string.voice_i18n_config_required_field',$r('app.string.speech_voice_id'));
    if(this.feedback===-5)return $r('app.string.voice_i18n_field_asr_model');
    if(this.feedback===-3)return $r('app.string.speech_oss_configure');
    return $r('app.string.speech_save_retry');
  }
  private ttsLabel(engine:SpeechRenderer):Resource{
    if(engine==='bound')return $r('app.string.speech_bound_source');
    if(engine==='qwen')return $r('app.string.speech_tts_qwen');
    if(engine==='doubao')return $r('app.string.speech_tts_doubao');
    if(engine==='mimo')return $r('app.string.speech_tts_mimo');
    if(engine==='deepseek')return $r('app.string.speech_tts_deepseek');
    if(engine==='openai')return $r('app.string.speech_tts_openai');
    if(engine==='gemini')return $r('app.string.speech_tts_gemini');
    if(engine==='minimax')return $r('app.string.speech_tts_minimax');
    return $r('app.string.speech_asr_system');
  }
  private ttsNote():Resource{
    if(this.speaker==='deepseek')return this.hasDeepKey&&speechRoot(this.speechConfig().baseUrl).toLowerCase()==='https://api.deepseek.com'?
      $r('app.string.speech_deepseek_tts_connection_note_with_provider'):$r('app.string.speech_deepseek_tts_connection_note');
    if(this.speaker==='mimo')return $r('app.string.speech_mimo_tts_connection_note');
    if(this.speaker==='gemini')return $r('app.string.speech_gemini_connection_note');
    if(this.speaker==='minimax')return $r('app.string.speech_minimax_connection_note');
    return $r('app.string.speech_openai_tts_connection_note');
  }
  private speechConfig():TtsConnection{
    return this.tts[this.speaker==='system'?'openai':this.speaker];
  }
  private modifySpeaker(update:(value:TtsConnection)=>void):void{
    if(this.speaker==='system')return;
    const before=this.speechConfig();
    const next:TtsConnection={baseUrl:before.baseUrl,key:before.key,model:before.model,voice:before.voice,
      style:before.style,speed:before.speed,filterMarkdown:before.filterMarkdown,international:before.international,
      legacyAuth:before.legacyAuth,appId:before.appId,subModel:before.subModel,streamModel:before.streamModel};
    update(next);this.modified();
    const oldGroup=voiceGroup(this.speaker,before.model),newGroup=voiceGroup(this.speaker,next.model);
    if(oldGroup!==newGroup){
      this.editingVoice=false;
      next.voice=reconcileVoice(before.voice,oldGroup,newGroup);
    }
    this.tts=changeTts(this.tts,this.speaker,next);
  }
  private async validatedSpeaker():Promise<TtsConnection|undefined>{
    if(this.speaker==='system'||!this.accountLoaded)return undefined;
    const current=this.speechConfig(),token=this.change;
    if(!ttsRoot(this.speaker,current)){this.feedback=-4;return undefined;}
    if(this.speaker==='doubao'&&current.legacyAuth&&!current.appId?.trim()){this.feedback=-8;return undefined;}
    if(!ttsModel(this.speaker,current)&&this.speaker!=='deepseek'){this.feedback=-6;return undefined;}
    if(!current.voice.trim()){this.feedback=-7;return undefined;}
    const effective=await this.controller?.ports.cloudSpeech?.effectiveTts(this.speaker,current);
    if(this.disposed||token!==this.change)return undefined;
    if(!effective||!validTts(this.speaker,effective)){this.feedback=-2;return undefined;}
    // Never write an inherited DeepSeek key into the provider settings.
    return current;
  }
  private chooseSpeaker(index:number):void{
    this.modified();
    this.advancedSpeaker=false;this.editingVoice=false;this.customSpeaker=false;
    this.synthesis=index>0;
    const next=index>0?this.speakers[index-1]:'system';
    this.boundOutput=next==='bound';
    this.speaker=next==='bound'?'system':next;
  }
  private speakerItems():EtaDropdownItem[]{
    const options=this.speakers.map((engine:SpeechRenderer):EtaDropdownItem=>new EtaDropdownItem(engine,this.ttsLabel(engine)));
    options.unshift(new EtaDropdownItem('off',$r('app.string.speech_tts_none')));
    return options;
  }
  @Builder private synthesisService(){
    Column(){
      EtaOverlayDropdownPreference({controlId:'speech-tts-engine',title:$r('app.string.speech_tts_service'),
        items:this.speakerItems(),selectedIndex:this.synthesis?this.speakers.indexOf(this.boundOutput?'bound':this.speaker)+1:0,
        onSelectedIndexChange:(index:number)=>{this.chooseSpeaker(index);}})
      // Keep Harmony's local on/off shortcut beside the Android service menu.
      if(this.synthesis&&!this.boundOutput&&this.speaker==='system'){
        EtaRadioButtonPreference({title:$r('app.string.speech_tts_none'),selected:false,
          onAction:()=>{this.chooseSpeaker(0);}})
      }else if(!this.boundOutput){
        EtaRadioButtonPreference({title:$r('app.string.speech_asr_system'),selected:false,
          onAction:()=>{this.chooseSpeaker(1);}})
      }
    }
  }
  private hasCustomModel():boolean{
    const item=this.speechConfig();
    return this.customSpeaker||!!item.subModel?.trim()||!!item.streamModel?.trim()||
      !speechPresets(this.speaker,true).some((entry:EtaDropdownItem)=>entry.id===item.model);
  }
  @Builder private speakerModelPicker(){
    SpeechModelField({engine:this.speaker,synthesis:true,value:this.speechConfig().model,custom:this.hasCustomModel(),
      change:(text:string,manual:boolean)=>{
        this.customSpeaker=manual;
        this.modifySpeaker((draft:TtsConnection)=>{
          draft.model=text;
          if(!manual&&this.speaker==='qwen')draft.streamModel='';
          if(!manual&&this.speaker==='doubao')draft.subModel='';
        });
      }})
  }
  @Builder private speechModel(){
    Column({space:S.Dp12}){
      this.speakerModelPicker()
      if(this.speaker==='qwen'&&this.hasCustomModel()){
        SpeechField({controlId:'speech-tts-stream-model',label:$r('app.string.speech_qwen_stream_model_hint'),
          value:this.speechConfig().streamModel||'',change:(text:string)=>this.modifySpeaker((item:TtsConnection)=>{item.streamModel=text;})})
      }
      if(this.speaker==='doubao'){
        SpeechField({controlId:'speech-tts-sub-model',label:$r('app.string.speech_doubao_tts_sub_model_hint'),
          value:this.speechConfig().subModel||'',change:(text:string)=>this.modifySpeaker((item:TtsConnection)=>{item.subModel=text;})})
      }
    }.width('100%').padding(S.Dp16)
  }
  @Builder private voiceConnection(){
    Column(){
      if(this.speaker==='qwen'){
        EtaOverlayDropdownPreference({controlId:'speech-tts-region',title:$r('app.string.speech_region'),
          items:[new EtaDropdownItem('beijing',$r('app.string.speech_region_beijing')),
            new EtaDropdownItem('singapore',$r('app.string.speech_region_singapore'))],
          selectedIndex:this.speechConfig().international?1:0,
          onSelectedIndexChange:(index:number)=>this.modifySpeaker((item:TtsConnection)=>{item.international=index===1;})})
      }
      Column({space:S.Dp12}){
        SpeechField({controlId:'speech-tts-key',scope:this.speaker+(this.speechConfig().legacyAuth?'legacy':''),
          label:this.speechConfig().legacyAuth?$r('app.string.speech_access_token'):$r('app.string.speech_api_key'),
          value:this.speechConfig().key,secret:true,change:(text:string)=>this.modifySpeaker((item:TtsConnection)=>{item.key=text;})})
        if(this.speaker==='doubao'&&this.speechConfig().legacyAuth){
          SpeechField({controlId:'speech-tts-app-id',label:$r('app.string.speech_app_id'),value:this.speechConfig().appId||'',
            change:(text:string)=>this.modifySpeaker((item:TtsConnection)=>{item.appId=text;})})
        }
      }.width('100%').padding(S.Dp16)
      EtaArrowPreference({controlId:'speech-tts-advanced',title:$r('app.string.speech_advanced'),
        summary:this.advancedSpeaker?$r('app.string.speech_collapse'):$r('app.string.speech_expand'),
        onAction:()=>{this.advancedSpeaker=!this.advancedSpeaker;}})
      if(this.advancedSpeaker){
        if(this.speaker==='doubao'){
          EtaSwitchPreference({controlId:'speech-tts-legacy',title:$r('app.string.speech_legacy_auth'),
            checked:this.speechConfig().legacyAuth===true,
            onCheckedChange:(enabled:boolean)=>this.modifySpeaker((item:TtsConnection)=>{item.legacyAuth=enabled;})})
        }
        SpeechField({controlId:'speech-tts-url',label:this.speaker==='qwen'?
          $r('app.string.speech_qwen_base_url_hint'):$r('app.string.speech_base_url'),value:this.speechConfig().baseUrl,
          change:(text:string)=>this.modifySpeaker((item:TtsConnection)=>{item.baseUrl=text;})}).padding(S.Dp16)
      }
    }.width('100%')
  }
  @Builder private providerConnection(){
    Column({space:S.Dp12}){
      SpeechField({controlId:'speech-tts-key',scope:this.speaker,label:$r('app.string.speech_api_key'),value:this.speechConfig().key,secret:true,
        change:(value:string)=>{this.modifySpeaker((draft:TtsConnection)=>{draft.key=value;});}})
      SpeechField({controlId:'speech-tts-url',label:$r('app.string.speech_base_url'),value:this.speechConfig().baseUrl,
        change:(value:string)=>{this.modifySpeaker((draft:TtsConnection)=>{draft.baseUrl=value;});}})
      if(this.speaker!=='deepseek'){
        this.speakerModelPicker()
      }
    }.width('100%').padding(S.Dp16)
  }
  private cloudRates():number[]{
    const speed=this.speechConfig().speed,rates=speechSpeedChoices(speed);
    if(this.speaker==='openai'&&speed>=0.25&&speed<=4&&rates.indexOf(speed)<0){
      rates.push(speed);rates.sort((left:number,right:number)=>left-right);
    }
    return rates;
  }
  @Builder private delivery(){
    Column(){
      SpeechVoiceFields({speaker:this.speaker,config:this.speechConfig(),editing:this.editingVoice,
        change:(voice:string,manual:boolean)=>{
          this.editingVoice=manual;
          this.modifySpeaker((draft:TtsConnection)=>{draft.voice=voice;});
        }})
      if(this.speaker==='gemini'||this.speaker==='minimax'){
        SpeechAccountVoiceSheet({provider:this.speaker,config:this.speechConfig(),loader:this.controller?.ports.cloudSpeech?.voiceLoader,
          report:(code:string)=>this.controller?.log('http','speech.tts.listVoices',this.speaker+' '+code),
          onSelect:(id:string)=>{this.editingVoice=false;this.modifySpeaker((draft:TtsConnection)=>{draft.voice=id;});}})
      }
      if(ttsSpeed(this.speaker)){
        EtaOverlayDropdownPreference({controlId:'speech-tts-speed',title:$r('app.string.speech_speed'),
          items:this.cloudRates().map((speed:number):EtaDropdownItem=>new EtaDropdownItem(String(speed),speechSpeedLabel(speed))),
          selectedIndex:this.cloudRates().indexOf(this.speechConfig().speed),
          onSelectedIndexChange:(index:number)=>{
            const selection=this.cloudRates()[index];
            if(selection)this.modifySpeaker((draft:TtsConnection)=>{draft.speed=selection;});
          }})
      }
      if(ttsStyle(this.speaker,this.speechConfig().model)){
        TextArea({text:this.speechConfig().style,placeholder:$r('app.string.speech_style')}).id('speech-tts-style')
          .accessibilityText($r('app.string.speech_style')).maxLength(500).minLines(2).maxLines(5)
          .margin({left:S.Dp16,right:S.Dp16,bottom:S.Dp16})
          .onChange((value:string)=>{this.modifySpeaker((draft:TtsConnection)=>{draft.style=value;});})
      }
      if(this.speaker==='deepseek'){
        EtaSwitchPreference({controlId:'speech-tts-filter',title:$r('app.string.speech_filter_markdown'),
          checked:this.speechConfig().filterMarkdown,onCheckedChange:(value:boolean)=>{
            this.modifySpeaker((draft:TtsConnection)=>{draft.filterMarkdown=value;});
          }})
      }
    }.width('100%')
  }
  @Builder private cloudSpeaker(){
    if(this.lost){
      SpeechCredentialWarning({controller:this.controller,failure:this.credentialFailure,retry:()=>this.loadAccount()})
    }
    else if(this.accountLoaded){
      EtaPreferenceGroupTitle({title:$r('app.string.speech_group_connection')})
      if(this.speaker==='qwen'||this.speaker==='doubao'){
        EtaPreferenceGroup({content:()=>{this.voiceConnection();}})
        if(this.advancedSpeaker){
          this.note(this.speaker==='qwen'?$r('app.string.speech_qwen_base_url_note'):$r('app.string.speech_doubao_connection_advanced_note'))
        }
        EtaPreferenceGroup({content:()=>{this.speechModel();}})
      }else{
        EtaPreferenceGroup({content:()=>{this.providerConnection();}})
        Text(this.ttsNote()).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
        .id('speech-provider-note').padding({left:S.Dp32,right:S.Dp32,top:S.Dp8,bottom:S.Dp8})
      }
      EtaPreferenceGroupTitle({title:$r('app.string.speech_group_voice')})
      EtaPreferenceGroup({content:()=>{this.delivery();}})
      Text(voiceNote(this.speaker,this.speechConfig())).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
        .id('speech-voice-note').padding({left:S.Dp32,right:S.Dp32,top:S.Dp8,bottom:S.Dp8})
    }
  }
  private changeSample(text:string):void{
    if(this.voice.phase==='playing'||this.voice.phase==='paused'||this.voice.phase==='preparing')this.controller?.voice.stop();
    this.modified();this.sample=text;
  }
  @Builder private boundSample(){
    Column(){
      Row(){
        Column(){
          Text($r('app.string.speech_preview_text')).fontSize(F.Body2).lineHeight(T.FootnoteLineHeight+'fp')
            .width('100%').fontColor($r('app.color.pang_text_secondary'))
          TextArea({text:this.sample,placeholder:$r('app.string.speech_preview_text')}).id('speech-sample')
            .accessibilityText($r('app.string.speech_preview_text')).maxLength(500).minLines(3).maxLines(5)
            .fontSize(T.Body).lineHeight(T.BodyLineHeight+'fp').padding(0).backgroundColor(Color.Transparent)
            .fontColor($r('app.color.pang_text_primary')).onChange((text:string)=>{this.changeSample(text);})
        }.layoutWeight(1)
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_close')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_text_secondary'))
        }.width(S.Dp48).height(S.Dp48).padding(0).backgroundColor(Color.Transparent)
          .enabled(!!this.sample).id('speech-sample-clear').accessibilityText($r('app.string.tool_clear_text'))
          .onClick(()=>this.changeSample(''))
      }.width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp16,bottom:S.Dp16}).constraintSize({minHeight:140})
      EtaPreferenceDivider({hasLeading:false})
      EtaPreferenceRow({controlId:'speech-test',title:this.testLabel(),isEnabled:this.canTest()&&!!this.sample.trim(),
        summary:this.voice.phase==='error'?this.voice.text:this.voice.phase==='preparing'?$r('app.string.speech_preview_loading'):'',
        onAction:()=>{void this.test();}})
    }.width('100%')
  }
  @Builder private sampleFields(){
    Column(){
      if(!this.boundOutput&&this.speaker==='system'){
        EtaOverlayDropdownPreference({controlId:'speech-speed',title:$r('app.string.speech_speed'),
          items:this.speedItems,selectedIndex:this.speeds.indexOf(this.speed),
          onSelectedIndexChange:(i:number)=>{
            if(i>=0&&i<this.speeds.length&&this.speed!==this.speeds[i]){
              this.modified();this.speed=this.speeds[i];
            }
          }})
      }
      if(this.canTest()){
        TextArea({text:this.sample,placeholder:$r('app.string.speech_preview_text')}).id('speech-sample')
          .accessibilityText($r('app.string.speech_preview_text')).maxLength(500).minLines(2).maxLines(5)
          .margin({left:S.Dp16,right:S.Dp16,top:S.Dp16,bottom:S.Dp16})
          .onChange((text:string)=>{this.changeSample(text);})
      }
    }.width('100%')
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
        if(this.route==='SpeechRecognition'){
          EtaPreferenceGroup({content:()=>{this.recognitionService();}})
          if(this.recognition){
            EtaPreferenceGroupTitle({title:$r('app.string.speech_group_service')})
            if(this.controller?.ports.cloudSpeech){this.cloudSettings()}
          }else{this.note($r('app.string.speech_recognition_disabled_note'))}
        }else{
          EtaPreferenceGroupTitle({title:$r('app.string.speech_group_service')})
          EtaPreferenceGroup({content:()=>{this.synthesisService();}})
          if(this.synthesis){
            if(this.boundOutput){
              this.boundFields(true)
              EtaPreferenceGroupTitle({title:$r('app.string.speech_preview_voice')})
              EtaPreferenceGroup({content:()=>{this.boundSample();}})
              this.note($r('app.string.speech_preview_note'))
            }else{
              if(this.speaker!=='system'){this.cloudSpeaker()}
              if(this.canTest()&&this.speaker!=='system'){EtaPreferenceGroupTitle({title:$r('app.string.speech_preview_voice')})}
              if(this.speaker==='system'||this.canTest()){EtaPreferenceGroup({content:()=>{this.sampleFields();}})}
            }
          }
        }
        if(this.route==='SpeechRecognition'?this.recognition:this.synthesis&&!this.boundOutput){
          if(this.canTest()){
            if(this.route==='SpeechSynthesis'&&this.voice.phase==='preparing'){this.note($r('app.string.speech_preview_loading'))}
            if(this.voice.phase==='error'){this.note(this.voice.text||$r('app.string.voice_no_speech'))}
            else if(this.result||this.voice.text){this.note($r('app.string.speech_test_result',this.result||this.voice.text))}
            if(this.route==='SpeechSynthesis'){this.note($r('app.string.speech_preview_note'))}
            if(this.route!=='SpeechRecognition'||this.engine!=='system'&&this.engine!=='bound'){
              EtaTextButton({text:this.testLabel(),controlId:'speech-test',isEnabled:this.route==='SpeechRecognition'?this.accountLoaded:!!this.sample.trim(),
                onAction:()=>{void this.test();}}).padding(S.Dp12)
            }
          }else if(this.route!=='SpeechRecognition'||this.engine!=='system'&&this.engine!=='bound'){
            this.note(this.route==='SpeechRecognition'?$r('app.string.voice_speech_no_service'):$r('app.string.pang_speech_synthesis_unavailable'))
          }
        }
        EtaTextButton({text:$r('app.string.speech_save'),controlId:'speech-save',primary:true,
          isEnabled:!this.saving&&(this.accountLoaded||(this.route==='SpeechRecognition'?(!this.recognition||this.engine==='system'):(!this.synthesis||!this.boundOutput&&this.speaker==='system'))),onAction:()=>{void this.save();}}).padding(S.Dp12)
        // Put the result below the action so the form and save target do
        // not move when a field is missing or a write has to be retried.
        Text(this.feedback===0?' ':this.saveFeedback()).id('speech-save-feedback')
          .width('100%').fontSize(F.Body2).textAlign(TextAlign.Center)
          // Keep room for a two-line localized diagnostic without shifting the save target.
          .constraintSize({minHeight:this.route==='SpeechRecognition'&&this.engine==='system'?S.Dp48:S.Dp0})
          .fontColor(this.feedback<0?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary'))
          .padding({bottom:S.Dp12})
      }
    }.width('100%').enabled(!this.saving)
  }
  build(){
    MiuixScaffoldPage({title:this.route==='SpeechRecognition'?$r('app.string.speech_recognition_title'):
      this.route==='SpeechSynthesis'?$r('app.string.speech_synthesis_title'):$r('app.string.speech_settings_title'),
      tightTitle:this.route==='SpeechRecognition'||this.route==='SpeechSynthesis',tightTitleBottom:6,chevronBack:true,
      content:()=>{this.content();},onBack:()=>{this.controller?.back();}})
  }
}
