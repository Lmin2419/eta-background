// Adapted from ui/voice/SpeechAccountVoiceSheet.kt and SpeechSettingsStore.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AccountVoice,AccountVoiceQuery,VoiceKind,VoiceLoader,filterVoices,voiceCategories } from '../../../core/speech/accountVoices';
import { TtsEngine,TtsConnection,ttsDefaults } from '../../../core/speech/providerTts';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaListDataSource } from '../../eta/components/EtaListDataSource';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTypography as T,PangShapes as R } from '../../../core/eta/pangTokens';

@Component
export struct SpeechAccountVoiceSheet {
  @Prop @Watch('reset') provider:TtsEngine='system';
  @Prop @Watch('changed') config:TtsConnection=ttsDefaults().gemini;
  loader:VoiceLoader|undefined=undefined;
  report:(code:string)=>void=()=>{};
  onSelect:(id:string)=>void=()=>{};
  @State private searchFocused:boolean=false;
  private trackWidth:number=0;
  @State private showing:boolean=false;
  @State private loading:boolean=false;
  @State private failure:string='';
  @State private query:string='';
  @State private category:string='';
  @State private kinds:VoiceKind[]=[];
  @State private count:number=0;
  @State private results:number=0;
  private request:AccountVoiceQuery=new AccountVoiceQuery();
  private all:AccountVoice[]=[];
  private source:EtaListDataSource<AccountVoice>=new EtaListDataSource<AccountVoice>();
  private generation:number=0;
  private base:string='';
  private credential:string='';
  private changed():void{
    if(this.base!==this.config.baseUrl||this.credential!==this.config.key)this.reset();
  }
  private reset():void{
    this.close();this.base='';this.credential='';this.all=[];this.source.replace([]);
    this.kinds=[];this.count=0;this.results=0;
  }
  aboutToDisappear():void{this.reset();}
  private close():void{
    this.generation++;this.request.cancel();this.loading=false;this.showing=false;
  }
  private open():void{
    this.searchFocused=false;this.query='';this.category='';this.showing=true;
    if(this.count&&!this.failure)this.filter();
    else void this.refresh();
  }
  private filter():void{
    const rows=filterVoices(this.all,this.query,this.category);
    this.results=rows.length;this.source.replace(rows);
  }
  private async refresh():Promise<void>{
    const token=++this.generation;
    this.loading=true;this.failure='';
    this.base=this.config.baseUrl;this.credential=this.config.key;
    try{
      const voices=await this.request.request(this.provider,this.base,this.credential,this.loader);
      if(token!==this.generation)return;
      this.all=voices;this.count=voices.length;this.kinds=voiceCategories(voices);
      if(!this.kinds.some(kind=>kind===this.category))this.category='';
      this.filter();
    }catch(error){
      if(token===this.generation){
        const code=(error as Error).message;
        this.failure=/^(missing|url|unsupported|timeout|auth|rate|unreadable|http [0-9]{3})$/.test(code)?code:'network';
        this.report(this.failure);
      }
    }finally{if(token===this.generation)this.loading=false;}
  }
  private message():Resource{
    if(this.failure==='missing')return $r('app.string.voice_i18n_config_required_field',
      this.provider==='gemini'?$r('app.string.voice_i18n_field_gemini_tts_api_key'):$r('app.string.voice_i18n_field_minimax_tts_api_key'));
    if(this.failure==='url')return $r('app.string.voice_i18n_config_base_url_invalid');
    if(this.failure==='unsupported')return $r('app.string.voice_i18n_account_voices_unsupported');
    if(this.failure==='timeout')return $r('app.string.voice_i18n_service_timeout');
    if(this.failure==='auth')return $r('app.string.voice_i18n_http_auth_failed');
    if(this.failure==='rate')return $r('app.string.voice_i18n_http_rate_limited');
    if(this.failure==='unreadable')return $r('app.string.voice_i18n_service_unreadable_data');
    if(this.failure.startsWith('http '))return $r('app.string.voice_i18n_http_request_failed',Number(this.failure.slice(5)));
    return $r('app.string.voice_i18n_network_unavailable');
  }
  private label(kind:string):Resource{
    if(kind==='cloned')return $r('app.string.speech_account_voice_cat_cloned');
    if(kind==='designed')return $r('app.string.speech_account_voice_cat_designed');
    if(kind==='system')return $r('app.string.speech_account_voice_cat_system');
    if(kind==='other')return $r('app.string.speech_account_voice_cat_other');
    return $r('app.string.speech_account_voice_cat_all');
  }
  @Builder private segment(kind:string){
    Button({type:ButtonType.Normal}){
      Text(this.label(kind)).fontSize(T.Footnote).textAlign(TextAlign.Center).fontColor($r('app.color.pang_text_primary'))
    }.id('account-category-'+(kind||'all')).layoutWeight(1).constraintSize({minHeight:S.Dp38})
    .borderRadius(R.Md).padding(S.Dp4)
    .backgroundColor(this.category===kind?$r('app.color.pang_surface'):$r('app.color.eta_transparent'))
    .onClick(()=>{this.category=kind;this.filter();})
  }
  @Builder private row(item:AccountVoice){
    Row({space:S.Dp8}){
      Column({space:S.Dp2}){
        Text(item.name).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp').fontColor($r('app.color.pang_text_primary'))
        Text(){
          Span(this.label(item.category))
          if(item.language){Span(' · '+item.language)}
          if(item.id!==item.name){Span(' · '+item.id)}
          if(item.description){Span('\n'+item.description)}
        }.fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontColor($r('app.color.pang_text_secondary'))
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      if(this.config.voice===item.id){
        Image($r('app.media.ic_rounded_check')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_accent'))
          .accessibilityText($r('app.string.speech_account_voice_selected'))
      }
    }.id('account-voice-'+item.id).width('100%').constraintSize({minHeight:S.Dp48})
    .padding({left:S.Dp16,right:S.Dp16,top:S.Dp10,bottom:S.Dp10})
    .onClick(()=>{this.close();this.onSelect(item.id);})
  }
  @Builder private empty(title:Resource,action:Resource,id:string,handle:()=>void){
    Column({space:S.Dp12}){
      Text(title).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center).id('account-empty')
      EtaTextButton({text:action,controlId:id,primary:!!this.failure,onAction:handle})
    }.width('100%').padding(S.Dp16)
  }
  @Builder private search() {
    Row(){
      Row({space:S.Dp8}){
        Image($r('app.media.pang_symbol_search')).width(S.Dp20).height(S.Dp20)
          .fillColor($r('app.color.pang_text_tertiary')).accessibilityLevel('no')
        TextInput({text:this.query,placeholder:$r('app.string.speech_account_voices_search_hint')})
          .fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).caretColor($r('app.color.pang_text_primary'))
          .placeholderColor($r('app.color.pang_text_tertiary')).enterKeyType(EnterKeyType.Search)
          .backgroundColor($r('app.color.eta_transparent')).layoutWeight(1).padding({top:S.Dp10,bottom:S.Dp10})
          .accessibilityText($r('app.string.speech_account_voices_search_hint')).id('account-search')
          .onFocus(()=>{this.searchFocused=true;}).onBlur(()=>{this.searchFocused=false;})
          .onChange((v:string)=>{this.query=v;this.filter();})
        if(this.query.length){
          Button({type:ButtonType.Normal}){
            Image($r('app.media.ic_rounded_close')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_text_tertiary'))
          }.width(S.Dp44).height(S.Dp44).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
            .focusOnTouch(false).id('account-search-clear').accessibilityText($r('app.string.eta_clear_search'))
            .onClick(()=>{this.query='';this.filter();this.getUIContext().getFocusController().requestFocus('account-search');})
        }
      }.layoutWeight(1).constraintSize({minHeight:S.Dp44}).borderRadius(S.Dp24)
        .id('account-search-box').backgroundColor($r('app.color.miuix_secondary')).padding({left:S.Dp14,right:S.Dp4})
      if(this.searchFocused){
        Button($r('app.string.action_cancel')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
          .backgroundColor($r('app.color.eta_transparent')).padding({left:S.Dp8,right:S.Dp8})
          .constraintSize({minHeight:S.Dp44}).focusOnTouch(false).id('account-search-cancel')
          .onClick(()=>{this.query='';this.filter();hideKeyboard(this.getUIContext());})
      }
    }.layoutWeight(1)
  }
  private drag(local:number):void{
    if(this.trackWidth<=0)return;
    const index=Math.max(0,Math.min(this.kinds.length,Math.floor(local*(this.kinds.length+1)/this.trackWidth)));
    this.category=index>0?this.kinds[index-1]:'';
    this.filter();
  }
  @Builder private sheet(){
    Column(){
    Column(){
      Stack(){
        Row(){}.width(S.Dp40).height(S.Dp4).borderRadius(S.Dp2).backgroundColor($r('app.color.pang_text_tertiary'))
      }.width('100%').height(S.Dp24)
      Stack({alignContent:Alignment.End}){
        Text($r('app.string.speech_account_voices_title')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
          .width('100%').padding({left:S.Dp48,right:S.Dp48}).textAlign(TextAlign.Center).id('account-title')
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_close')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_text_primary'))
        }.id('account-close').width(S.Dp44).height(S.Dp44).backgroundColor($r('app.color.eta_transparent'))
          .accessibilityText($r('app.string.action_close')).onClick(()=>this.close())
      }.width('100%').constraintSize({minHeight:S.Dp44})
      if(this.loading){
        Column({space:S.Dp12}){
          ForEach([0,1,2],(slot:number)=>{
            Column(){}.id('account-loading-'+slot).width('100%').height(S.Dp48).borderRadius(R.Md)
              .backgroundColor($r('app.color.pang_surface_sunken'))
          },(slot:number)=>String(slot))
        }.width('100%').padding(S.Dp16)
      }else if(this.failure){
        this.empty(this.message(),$r('app.string.speech_account_voices_retry'),'account-retry',()=>{void this.refresh();})
      }else if(!this.count){
        this.empty($r('app.string.speech_account_voices_empty'),$r('app.string.speech_account_voices_refresh'),
          'account-refresh-empty',()=>{void this.refresh();})
      }else{
        Row({space:S.Dp8}){
          this.search()
          Button($r('app.string.speech_account_voices_refresh')).id('account-refresh').fontSize(T.Subhead)
            .fontColor($r('app.color.pang_accent')).backgroundColor($r('app.color.eta_transparent')).constraintSize({minHeight:S.Dp44,minWidth:S.Dp44})
            .padding({left:S.Dp8,right:S.Dp8}).onClick(()=>{void this.refresh();})
        }.width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8})
        if(this.kinds.length>1){
          Row(){
            this.segment('')
            ForEach(this.kinds,(kind:VoiceKind)=>{this.segment(kind)},(kind:VoiceKind)=>kind)
          }.padding(S.Dp3).borderRadius(R.Xl).id('account-categories')
          .onAreaChange((_old,area)=>{this.trackWidth=Number(area.width);})
          .gesture(PanGesture({direction:PanDirection.Horizontal}).onActionEnd((event:GestureEvent)=>{
            if(event.fingerList.length)this.drag(event.fingerList[0].localX);
          }))
          .backgroundColor($r('app.color.pang_surface_sunken'))
          .margin({left:S.Dp16,right:S.Dp16,top:S.Dp4,bottom:S.Dp4})
        }
        if(!this.results){
          this.empty($r('app.string.speech_account_voices_no_match'),$r('app.string.eta_clear_search'),
            'account-clear',()=>{this.query='';this.category='';this.filter();})
        }else{
          List(){
            LazyForEach(this.source,(item:AccountVoice)=>{
              ListItem(){this.row(item)}
            },(item:AccountVoice)=>item.id)
          }.width('100%').constraintSize({maxHeight:420}).id('account-list')
        }
      }
    }.width('100%').padding({bottom:S.Dp16}).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Xl)
    }.width('100%').constraintSize({maxWidth:600}).padding({left:S.Dp8,right:S.Dp8,bottom:S.Dp8})
  }
  build(){
    Column(){
      EtaArrowPreference({title:$r('app.string.speech_account_voices_action'),summary:$r('app.string.speech_account_voices_summary'),
        controlId:'speech-account-voices',onAction:()=>this.open()})
    }.width('100%').bindSheet($$this.showing,this.sheet,{height:SheetSize.FIT_CONTENT,showClose:false,
      backgroundColor:$r('app.color.eta_transparent'),onDisappear:()=>this.close()})
  }
}
