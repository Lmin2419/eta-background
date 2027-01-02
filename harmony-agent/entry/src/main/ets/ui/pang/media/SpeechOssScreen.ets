import { SpeechCredentialsLost } from '../../../core/speech/cloudSpeech';
import { SpeechCredentialWarning } from './SpeechCredentialWarning';
// Adapted from ui/voice/SpeechOssScreen.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { OssConfig,emptyCloud,validOss,normalizeOssEndpoint } from '../../../core/speech/cloudSpeech';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle } from '../../eta/components/EtaPreferenceStyle';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { common } from '@kit.AbilityKit';
import { PangTypography as T, PangSpacing as G } from '../../../core/eta/pangTokens';
import { TypedText } from '../../../core/eta/typedText';
import { speechFormLength,stackSpeechLabel } from '../../../core/speech/speechSettingsDraft';

@Component
export struct SpeechField {
  // Stable across route changes, independent of user data, locale and focus.
  @Prop controlId:string='';
  @Prop label:Resource=$r('app.string.speech_oss_title');
  @Prop value:string='';
  @Prop secret:boolean=false;
  private typed:TypedText=new TypedText();
  change:(value:string)=>void=()=>{};
  @State private revealed:boolean=false;
  @State private stackLabel:boolean=false;
  @Prop @Watch('switchAccount') scope:string='';
  private switchAccount():void{this.revealed=false;this.typed=new TypedText();}
  aboutToAppear():void{
    const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
    this.stackLabel=stackSpeechLabel(this.controlId,context?.config?.fontSizeScale||1);
  }
  private fieldLength(base:number):string{
    if(!this.controlId.startsWith('speech-oss-'))return base+'fp';
    const ui=this.getUIContext();
    return speechFormLength(base,T.Body,ui.px2vp(ui.fp2px(16))/16);
  }
  @Builder private input(){
    if(this.controlId==='speech-oss-endpoint'){
      TextArea({text:this.typed.show(this.value)})
        .id(this.controlId).accessibilityText(this.label).layoutWeight(this.stackLabel?1:58).padding(this.controlId.startsWith('speech-oss-')?0:G.Xs)
        .fontSize(this.fieldLength(T.Body)).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.eta_transparent'))
        .lineHeight(this.fieldLength(T.BodyLineHeight))
        // Offset the leading inside the editable field, leaving the clear button centred.
        .translate({y:-3.5}).maxLines(5).wordBreak(WordBreak.BREAK_WORD).enterKeyType(EnterKeyType.Next)
        .onSubmit(()=>{this.getUIContext().getFocusController().requestFocus('speech-oss-bucket');})
        .onChange((value:string)=>this.change(this.typed.typed(normalizeOssEndpoint(value))))
    }else{
      TextInput({text:this.typed.show(this.value)}).type(this.secret&&!this.revealed?InputType.Password:InputType.Normal)
        .id(this.controlId).accessibilityText(this.label).layoutWeight(this.stackLabel?1:58).padding(this.controlId.startsWith('speech-oss-')?0:G.Xs)
        .fontSize(this.fieldLength(T.Body)).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.eta_transparent'))
        .enableAutoFill(false).showPasswordIcon(false).enterKeyType(EnterKeyType.Next)
        .onChange((value:string)=>this.change(this.typed.typed(value.trim())))
    }
    if(this.secret||this.value.length>0){
      Button({type:ButtonType.Circle}){
        Image(this.secret?(this.revealed?$r('app.media.ic_rounded_visibility'):$r('app.media.ic_rounded_visibility_off')):$r('app.media.ic_rounded_close'))
          .width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_secondary'))
      }.width(G.MinTouchTarget).height(G.MinTouchTarget).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .id(this.controlId+(this.secret?'-reveal':'-clear'))
        .accessibilityText(this.secret?(this.revealed?$r('app.string.page_hide_bb0e7e'):$r('app.string.page_show_71b677')):$r('app.string.tool_clear_text'))
        .onClick(()=>{if(this.secret)this.revealed=!this.revealed;else this.change(this.typed.typed(''));})
    }
  }
  build(){
    if(this.stackLabel){
      Column(){
        Text(this.label).fontSize(T.Footnote).lineHeight((this.controlId==='speech-oss-endpoint'?16:T.FootnoteLineHeight)+'fp').fontColor($r('app.color.pang_text_secondary')).width('100%')
        Row(){this.input()}.width('100%').constraintSize({minHeight:S.Dp44})
      }.width('100%').padding({
        // TextArea includes leading above and below its two wrapped lines.
        top:this.controlId==='speech-oss-endpoint'?S.Dp3:S.Dp6,
        bottom:this.controlId==='speech-oss-endpoint'?S.Dp2:S.Dp6
      })
    }else{
      Row({space:G.Sm}){
        Text(this.label).layoutWeight(42).fontSize(this.fieldLength(T.RowTitle)).wordBreak(WordBreak.BREAK_WORD)
          .lineHeight(this.controlId.startsWith('speech-oss-')?this.fieldLength(T.RowTitleLineHeight):undefined)
          .fontColor($r('app.color.pang_text_primary'))
        this.input()
      }.width('100%').constraintSize({minHeight:G.MinTouchTarget})
    }
  }
}
@Component
export struct SpeechOssScreen {
  controller:FoundationController|undefined=undefined;
  @State private oss:OssConfig=emptyCloud().oss;
  @State private ready:boolean=false;
  @State private lost:boolean=false;
  @State private saving:boolean=false;
  @State private feedback:ResourceStr='';
  private credentialFailure:SpeechCredentialsLost|undefined=undefined;
  private disposed:boolean=false;
  aboutToAppear():void{this.disposed=false;void this.load();}
  aboutToDisappear():void{this.disposed=true;this.oss=emptyCloud().oss;}
  private async load():Promise<void>{
    try{
      await this.controller?.ports.voicePreferences?.afterPageWrites();
      if(this.disposed)return;
      const account=await this.controller?.ports.cloudSpeech?.read();
      if(this.disposed)return;
      if(!account)throw Error('cloud speech');
      this.oss=account.oss;this.ready=true;this.lost=false;this.credentialFailure=undefined;
    }catch(error){
      this.controller?.log('storage',error instanceof SpeechCredentialsLost?'speech.oss.credentials':'speech.oss.load');
      if(!this.disposed){
        this.credentialFailure=error instanceof SpeechCredentialsLost?error:undefined;
        this.lost=true;
      }
    }
  }
  private async save():Promise<void>{
    const store=this.controller?.ports.cloudSpeech;
    if(!store||this.saving||!this.ready)return;
    if(!validOss(this.oss)){
      this.feedback=this.oss.endpoint!=='https://oss-'+this.oss.region+'.aliyuncs.com'?$r('app.string.voice_i18n_oss_endpoint_invalid'):
        !this.oss.bucket||!this.oss.accessId||!this.oss.accessSecret?$r('app.string.voice_i18n_config_required_field','Bucket / AccessKey'):
        $r('app.string.voice_i18n_config_oss_bucket_prefix_invalid');
      return;
    }
    this.saving=true;
    try{
      const write=store.save({oss:this.oss});
      this.controller?.ports.voicePreferences?.trackPageWrite(write);
      await write;
      if(!this.disposed)this.feedback=$r('app.string.speech_saved');}
    catch(_){this.controller?.log('storage','speech.oss.save');if(!this.disposed)this.feedback=$r('app.string.speech_save_retry');}
    finally{if(!this.disposed)this.saving=false;}
  }
  @Builder private storage(){
    Column({space:S.Dp12}){
      SpeechField({controlId:'speech-oss-region',label:$r('app.string.speech_oss_region'),value:this.oss.region,
        change:(value:string)=>{
          if(this.oss.endpoint==='https://oss-'+this.oss.region+'.aliyuncs.com')this.oss.endpoint='https://oss-'+value+'.aliyuncs.com';
          this.oss.region=value;this.feedback='';
        }})
      SpeechField({controlId:'speech-oss-endpoint',label:$r('app.string.pang_oss_endpoint'),value:this.oss.endpoint,change:(v:string)=>{this.oss.endpoint=v;this.feedback='';}})
      SpeechField({controlId:'speech-oss-bucket',label:$r('app.string.pang_oss_bucket'),value:this.oss.bucket,change:(v:string)=>{this.oss.bucket=v;this.feedback='';}})
      SpeechField({controlId:'speech-oss-prefix',label:$r('app.string.speech_oss_prefix'),value:this.oss.prefix,change:(v:string)=>{this.oss.prefix=v;this.feedback='';}})
    }.width('100%').padding(S.Dp16)
  }
  @Builder private credentials(){
    Column({space:S.Dp12}){
      SpeechField({controlId:'speech-oss-access-id',label:$r('app.string.pang_oss_access_id'),secret:true,value:this.oss.accessId,change:(v:string)=>{this.oss.accessId=v;this.feedback='';}})
      SpeechField({controlId:'speech-oss-access-secret',label:$r('app.string.pang_oss_access_secret'),secret:true,value:this.oss.accessSecret,change:(v:string)=>{this.oss.accessSecret=v;this.feedback='';}})
    }.width('100%').padding(S.Dp16)
  }
  @Builder private content(){
    Column(){
      Text($r('app.string.speech_oss_note')).width('100%').fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({left:32,right:32,top:7,bottom:11})
      if(this.lost){
        SpeechCredentialWarning({controller:this.controller,failure:this.credentialFailure,retry:()=>this.load()})
      }else if(this.ready){
        EtaPreferenceGroupTitle({title:$r('app.string.speech_group_storage')})
        EtaPreferenceGroup({content:()=>{this.storage();}})
        EtaPreferenceGroupTitle({title:$r('app.string.speech_group_credentials')}).margin({top:S.Dp3,bottom:-S.Dp2})
        EtaPreferenceGroup({content:()=>{this.credentials();}})
        EtaTextButton({text:$r('app.string.speech_save'),controlId:'speech-oss-save',primary:true,
          isEnabled:!this.saving,onAction:()=>{void this.save();}}).padding(S.Dp12)
      }
      Text(this.feedback||' ').id('speech-oss-feedback').fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).padding(S.Dp12)
    }.width('100%').enabled(!this.saving)
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.speech_oss_title'),tightTitle:true,tightTitleTop:1,tightTitleBottom:9,
      titleLength:(base:number,scale:number)=>speechFormLength(base,T.LargeTitle,scale),content:()=>{this.content();},onBack:()=>{this.controller?.back();}})
  }
}
