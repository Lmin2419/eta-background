// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/AskCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { i18n } from '@kit.LocalizationKit';
import { LengthMetrics } from '@kit.ArkUI';
import { FoundationController } from '../../../core/foundation/controller';
import { AskState } from '../../../core/pang/shell/askSession49';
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
    return !!reply&&!reply.busy&&!reply.failed&&!!reply.body.trim();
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
      Scroll(){this.card()}.constraintSize({maxWidth:480,maxHeight:'calc(100% - 24vp)'}).width('calc(100% - 24vp)')
        .borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface_raised')).clip(true)
        .id('ask-card').scrollBar(BarState.Auto)
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_scrim'))
  }
}
