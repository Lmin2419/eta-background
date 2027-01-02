// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/AskCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { i18n } from '@kit.LocalizationKit';
import { LengthMetrics } from '@kit.ArkUI';
import { FoundationController } from '../../../core/foundation/controller';
import { common } from '@kit.AbilityKit';
import { AssistantLinkHost, AssistantTarget, openAssistantTarget } from '../../../core/pang/shell/assistantLinks53';
import { VoiceState, emptyVoice, canDictate } from '../../../core/speech/voiceSession';
import { Asked, AskState } from '../../../core/pang/shell/askSession49';
import { questionText, previewQuestionPrompt } from '../../../core/pang/shell/askActivity49';
import { PangSpacing as G, PangTypography as T, PangShapes as R } from '../../../core/eta/pangTokens';
import { MarkdownRenderSession } from '../../../core/eta/markdown/markdownRendering';
import { parseEtaMarkdown } from '../../../platform/EtaMarkdownParser';
import { StreamingMarkdown } from '../../eta/markdown/StreamingMarkdown';
import { hideKeyboard } from '../../../platform/EtaKeyboard';

@Component
struct AskResponse49 {
  @Prop text:string='';
  @Prop busy:boolean=false;
  private session:MarkdownRenderSession=new MarkdownRenderSession(parseEtaMarkdown);
  aboutToDisappear():void{this.session.dispose();}
  build(){
    StreamingMarkdown({content:this.text,streaming:this.busy,tone:'Answer',session:this.session})
  }
}

@Component
export struct AskCard49 {
  @Prop @Watch('onCard') view:AskState={serial:0,selection:'',files:0,opening:false,openError:false,unreadable:false};
  @Prop voice:VoiceState=emptyVoice();
  @Provide('assistantLinks53') private assistantLinks:AssistantLinkHost={
    active:():boolean=>!!this.view.assistant,
    open:(url:string):void=>this.openAssistantLink(url)
  };
  private messages:Scroller=new Scroller();
  private followReply:boolean=true;
  @Prop preview:boolean=false;
  @Prop language:string='';
  controller:FoundationController|undefined=undefined;
  @State private question:string='';
  private serial:number=0;
  aboutToAppear():void{this.restoreQuestion();}
  private restoreQuestion():void{
    this.serial=this.view.serial;
    this.question=this.view.assistant?'':(this.controller?.ask.question(this.serial)??'');
  }
  private onCard():void{
    if(this.serial!==this.view.serial)this.restoreQuestion();
  }
  private active():boolean{return !this.view.opening&&!this.view.reply?.busy;}
  private changed():boolean{return !!this.question.trim()&&this.question.trim()!==this.view.reply?.command;}
  private replace():boolean{return this.view.reply?.replace===true&&!this.changed();}
  private complete():boolean{
    const reply=this.view.reply;
    return !!reply&&!reply.busy&&!reply.failed&&!reply.stopped&&!!reply.body.trim();
  }
  private canAsk():boolean{return this.view.files===0&&(this.changed()||!this.complete());}
  private openLabel():Resource{return this.complete()?$r('app.string.ask_chat'):$r('app.string.ask_continue');}
  private mainLabel():Resource{
    return this.replace()?$r('app.string.ask_replace'):this.canAsk()?$r('app.string.ask_pang'):this.openLabel();
  }
  private prompt(res:Resource,index:number):string{
    if(this.preview){
      const lang=!this.language||this.language==='default'?i18n.System.getSystemLanguage():this.language;
      return previewQuestionPrompt(lang,index);
    }
    try{return this.getUIContext().getHostContext()?.resourceManager.getStringSync(res.id)||'';}
    catch(_){return '';}
  }
  private close():void{
    if(!this.view.opening){hideKeyboard(this.getUIContext());this.controller?.ask.close();}
  }
  private prepare(replace:boolean=false):void{
    if(!this.active())return;
    hideKeyboard(this.getUIContext());
    void this.controller?.ask.prepare(this.question,replace);
  }
  private ask(command:string,rewrite:boolean=false):void{
    if(!this.active())return;
    hideKeyboard(this.getUIContext());
    if(this.view.files){this.prepare();return;}
    void this.controller?.ask.submit(command,rewrite,this.prompt($r('app.string.ask_policy'),4));
  }
  @Builder private quick(label:Resource,index:number){
    Button(label,{type:ButtonType.Capsule}).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
      .backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:36}).enabled(this.active())
      .id('ask-quick-'+index).onClick(()=>this.ask(this.prompt(label,index),index===3))
  }
  @Builder private answer(){
    if(this.view.reply?.body){
      Column(){
        AskResponse49({text:this.view.reply?.body||'',busy:this.view.reply?.busy===true})
      }.width('100%').id('ask-reply')
    }else if(this.view.reply?.busy){
      Row({space:G.Sm}){
        LoadingProgress().width(G.Lg).height(G.Lg)
        Text($r('app.string.ask_busy')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      }.id('ask-busy')
    }
    if(this.view.reply?.failed){
      Text($r('app.string.ask_error')).fontSize(T.Subhead).fontColor($r('app.color.miuix_error')).id('ask-error')
    }
    if(this.view.openError){
      Text($r('app.string.ask_open_error')).fontSize(T.Subhead).fontColor($r('app.color.miuix_error')).id('ask-open-error')
    }
  }
  @Builder private actions(){
    Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.End,space:{main:LengthMetrics.vp(4),cross:LengthMetrics.vp(4)}}){
      if((!this.view.assistant||this.complete())&&(this.canAsk()||this.replace())){
        Button(this.openLabel()).id('ask-continue').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
          .backgroundColor($r('app.color.eta_transparent')).enabled(this.active()).onClick(()=>this.prepare())
      }
      Button({type:ButtonType.Capsule}){
        Row({space:G.Sm}){
        if(this.view.opening){LoadingProgress().width(G.Xl).height(G.Xl).color($r('app.color.pang_on_primary_button'))}
        Text(this.mainLabel()).fontSize(T.Body).fontColor($r('app.color.pang_on_primary_button'))
        }
      }.id('ask-main').backgroundColor($r('app.color.pang_primary_button'))
        .padding({left:G.Lg,right:G.Lg,top:10,bottom:10}).constraintSize({minHeight:44})
        .enabled(this.active()&&(!this.canAsk()||!!this.question.trim())).onClick(()=>{
          if(this.replace())this.prepare(true);
          else if(this.canAsk())this.ask(this.question);
          else this.prepare();
        })
    }.width('100%')
  }
  // EtaVoicePanel @ 263f2bc56. Measure input and actions before the message
  // viewport. Following streamed text must never fight a reader scrolling up.
  private openAssistantLink(raw:string):void{
    const host=this.controller,ui=this.getUIContext(),serial=this.view.serial;
    if(!host||!this.view.assistant||this.view.opening)return;
    const context=ui.getHostContext() as common.UIAbilityContext;
    void openAssistantTarget(raw,():boolean=>{
      const state=host.ask.snapshot();
      if(!state?.assistant||state.serial!==serial||state.opening)return false;
      hideKeyboard(ui);return host.ask.close();
    },async(target:AssistantTarget):Promise<void>=>{
      await context.startAbility({action:target.action,uri:target.uri});
    },()=>{
      try{ui.getPromptAction().showToast({message:$r('app.string.search_open_failed')});}catch(_){}
    });
  }
  private capturing():boolean{
    return this.voice.phase==='opening'||this.voice.phase==='listening'||this.voice.phase==='recognizing';
  }
  private dictateAssistant():void{
    if(!this.active()||this.capturing())return;
    hideKeyboard(this.getUIContext());
    const serial=this.view.serial;
    this.controller?.dictateAssistant((text:string)=>{
      if(serial===this.view.serial&&this.view.assistant)this.question+=text;
    });
  }
  private submitAssistant():void{
    const host=this.controller,serial=this.view.serial,question=this.question;
    if(!host||!this.active()||this.capturing())return;
    if(!question.trim()){
      if(this.complete())this.prepare();
      return;
    }
    hideKeyboard(this.getUIContext());this.followReply=true;
    if(this.voice.phase==='error')host.voice.stop();
    void host.ask.submit(question,false,this.prompt($r('app.string.ask_policy'),4)).then(()=>{
      const state=host.ask.snapshot(),reply=state?.reply;
      if(state?.serial===serial&&reply&&!reply.busy&&!reply.failed&&!reply.stopped&&
        reply.command===question.trim()&&this.question===question)this.question='';
    });
  }
  @Builder private assistantQuestion(command:string){
    Row(){
      Text(command).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        .backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({maxWidth:'80%'})
        .borderRadius(R.Lg).padding({left:G.Lg,right:G.Lg,top:G.Md,bottom:G.Md}).copyOption(CopyOptions.LocalDevice)
    }.width('100%').justifyContent(FlexAlign.End)
  }
  @Builder private assistantInput(){
    Row({space:G.Sm}){
      TextArea({text:this.capturing()?this.voice.text||this.question:this.view.reply?.busy?'':this.question,
        placeholder:$r('app.string.ask_task')})
        .fontColor($r('app.color.pang_text_primary')).fontSize(T.Body).enterKeyType(EnterKeyType.Send)
        .enableAutoFill(false).enabled(this.active()&&!this.capturing()).maxLines(4)
        .constraintSize({minHeight:48,maxHeight:104}).layoutWeight(1).id('ask-question')
        .onChange((value:string)=>{if(this.active()&&!this.capturing())this.question=value;})
        .onSubmit(()=>this.submitAssistant())
      if(this.view.reply?.busy){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.pang_native_stop')).width(20).height(20).fillColor($r('app.color.pang_on_primary_button'))
        }.width(48).height(48).padding(0).backgroundColor($r('app.color.pang_primary_button'))
          .id('assistant-stop').accessibilityText($r('app.string.action_stop')).onClick(()=>this.controller?.ask.stopAssistant())
      }else if(this.capturing()){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.pang_symbol_close')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
        }.width(48).height(48).padding(0).backgroundColor($r('app.color.pang_surface_sunken'))
          .id('assistant-mic-cancel').accessibilityText($r('app.string.action_cancel')).onClick(()=>this.controller?.voice.stop())
        Button({type:ButtonType.Circle}){
          if(this.voice.phase==='listening'){
            Image($r('app.media.ic_rounded_check')).width(20).height(20).fillColor($r('app.color.pang_on_primary_button'))
          }else{
            LoadingProgress().width(20).height(20).color($r('app.color.pang_on_primary_button'))
          }
        }.width(48).height(48).padding(0).backgroundColor($r('app.color.pang_primary_button'))
          .id('assistant-mic-finish').accessibilityText($r('app.string.speech_dictation_finish'))
          .enabled(this.voice.phase==='listening').onClick(()=>{void this.controller?.voice.finish();})
      }else{
        if(canDictate(this.voice)){
          Button({type:ButtonType.Circle}){
            Image($r('app.media.ic_rounded_mic')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
          }.width(48).height(48).padding(0).backgroundColor($r('app.color.pang_surface_sunken'))
            .id('assistant-mic').enabled(this.active()).accessibilityText($r('app.string.voice_tap_to_speak'))
            .onClick(()=>this.dictateAssistant())
        }
        Button({type:ButtonType.Circle}){
          if(this.view.opening){
            LoadingProgress().width(20).height(20).color($r('app.color.pang_on_primary_button'))
          }else{
            Image(!this.question.trim()&&this.complete()?$r('app.media.pang_symbol_open_in_new'):$r('app.media.pang_native_arrow_upward'))
              .width(20).height(20).fillColor($r('app.color.pang_on_primary_button'))
          }
        }.width(48).height(48).padding(0).backgroundColor($r('app.color.pang_primary_button'))
          .enabled(this.active()&&(this.complete()||!!this.question.trim())).id('ask-main')
          .accessibilityText(!this.question.trim()&&this.complete()?this.openLabel():$r('app.string.ask_pang'))
          .onClick(()=>this.submitAssistant())
      }
    }.width('100%')
  }
  @Builder private assistantCard(){
    Column({space:G.Sm}){
      Row(){
        Text($r('app.string.ask_pang')).fontSize(T.Body).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        Button({type:ButtonType.Circle}){
          Image($r('app.media.pang_symbol_close')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
        }.width(48).height(48).padding(0).backgroundColor($r('app.color.eta_transparent'))
          .enabled(!this.view.opening).id('ask-close').accessibilityText($r('app.string.action_close')).onClick(()=>this.close())
      }.width('100%')
      Scroll(this.messages){
        Column({space:G.Md}){
          ForEach(this.view.earlier||[],(turn:Asked)=>{
            this.assistantQuestion(turn.command)
            AskResponse49({text:turn.body})
          },(_turn:Asked,index:number)=>String(this.view.serial)+'-'+(this.view.earlierCount||0)+'-'+index)
          if(this.view.reply){
            this.assistantQuestion(this.view.reply.command)
            this.answer()
            if(this.view.reply.stopped){
              Text($r('app.string.system_notice_stopped')).fontSize(T.Subhead)
                .fontColor($r('app.color.pang_text_secondary')).id('assistant-stopped')
            }
          }
          if(this.voice.phase==='error'){
            Text(this.voice.text||$r('app.string.voice_failed')).fontSize(T.Subhead)
              .fontColor($r('app.color.miuix_error')).id('assistant-voice-error')
          }
        }.alignItems(HorizontalAlign.Start).width('100%').onAreaChange(()=>{
          if(this.followReply)this.messages.scrollEdge(Edge.Bottom);
        })
      }.width('100%').layoutWeight(1).id('assistant-messages').scrollBar(BarState.Auto)
        .align(Alignment.Bottom).onDidScroll((_x:number,y:number)=>{if(y<0)this.followReply=false;})
        .onReachEnd(()=>{this.followReply=true;})
      this.assistantInput()
    }.width('calc(100% - 24vp)').height('calc(100% - 24vp)').constraintSize({maxWidth:480,maxHeight:600})
      .padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Md})
      .borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface_raised')).clip(true).id('ask-card')
  }
  @Builder private card(){
    Column({space:10}){
      Row(){
        Text($r('app.string.ask_pang')).fontSize(T.Body).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        Button({type:ButtonType.Circle}){
          Image($r('app.media.pang_symbol_close')).width(24).height(24).fillColor($r('app.color.pang_text_primary'))
        }.width(48).height(48).padding(0).backgroundColor($r('app.color.eta_transparent'))
          .enabled(!this.view.opening).id('ask-close').accessibilityText($r('app.string.action_close')).onClick(()=>this.close())
      }.width('100%')
      if(this.view.unreadable){
        Text(this.view.files||this.view.selection?$r('app.string.ask_unreadable'):$r('app.string.ask_nothing_readable')).fontColor($r('app.color.miuix_error')).id('ask-unreadable')
      }
      if(this.view.assistant||this.view.files>0||this.view.selection){
        if(this.view.files>0){
          Text($r('app.plural.ask_files',this.view.files,this.view.files)).fontColor($r('app.color.pang_text_secondary')).id('ask-files')
        }
        if(this.view.selection){
          Text(this.view.selection).maxLines(4).textOverflow({overflow:TextOverflow.Ellipsis}).fontSize(T.Footnote)
            .fontColor($r('app.color.pang_text_secondary')).width('100%').id('ask-quotation')
        }
        TextInput({text:this.question,placeholder:$r('app.string.ask_task')}).width('100%')
          .fontColor($r('app.color.pang_text_primary')).fontSize(T.Body).enterKeyType(EnterKeyType.Send)
          .enableAutoFill(false).enabled(this.active()).id('ask-question')
          .onChange((value:string)=>{
            this.question=questionText(value);
            if(!this.view.assistant)this.controller?.ask.retainQuestion(this.serial,this.question);
          }).onSubmit(()=>this.ask(this.question))
        if(!this.view.assistant&&!this.view.files&&!this.view.reply){
          Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(4),cross:LengthMetrics.vp(4)}}){
            this.quick($r('app.string.ask_explain'),0)
            this.quick($r('app.string.ask_translate'),1)
            this.quick($r('app.string.ask_summarize'),2)
            this.quick($r('app.string.ask_rewrite'),3)
          }.width('100%')
        }
        this.answer()
        if(!this.view.reply?.busy){this.actions()}
      }
    }.alignItems(HorizontalAlign.Start).width('100%').padding({left:G.Lg,right:G.Lg,top:G.Md,bottom:G.Md})
  }
  build(){
    Stack(){
      Column().width('100%').height('100%').onClick(()=>this.close())
      if(this.view.assistant){
        this.assistantCard()
      }else{
        Scroll(){this.card()}.constraintSize({maxWidth:480,maxHeight:'calc(100% - 24vp)'}).width('calc(100% - 24vp)')
          .borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface_raised')).clip(true)
          .id('ask-card').scrollBar(BarState.Auto)
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_scrim'))
  }
}
