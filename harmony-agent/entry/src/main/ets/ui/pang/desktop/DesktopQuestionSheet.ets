// Ported from DesktopQuestionSheet.kt and DesktopInlineCards.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DesktopClient} from '../../../core/pang/desktop/desktopClient';
import {DesktopQuestion,DesktopQuestionItem,DesktopQuestionOption,DesktopAnswer,blankAnswers,toggleOption,
  typeAnswer,reviewAnswer} from '../../../core/pang/desktop/desktopQuestions';
import {PangSpacing as S,PangShapes as R,PangTypography as T} from '../../../core/eta/pangTokens';

@Component
export struct DesktopAskCard {
  client?:DesktopClient;
  target:DesktopQuestion={sessionId:'',questionId:'',callId:'',items:[]};
  @Prop blocked:boolean=false;
  @State private open:boolean=false;
  @State private sending:boolean=false;
  @State private answers:DesktopAnswer[]=[];
  @State private failed:boolean=false;
  private isReview():boolean{return this.target.items.some(item=>item.review);}
  private isOrdinary():boolean{return this.target.items.some(item=>!item.review);}
  private closed():void{
    try{this.getUIContext().getPromptAction().showToast({message:$r('app.string.desktop_question_closed')});}catch(_){}
  }
  aboutToDisappear():void{
    if(this.open&&!this.sending)this.closed();
    this.open=false;
  }
  private picked(index:number,label:string):boolean{return !!this.answers[index]?.selected.includes(label);}
  private record(index:number,answer:DesktopAnswer):void{
    const next=this.answers.slice();next[index]=answer;this.answers=next;this.failed=false;
  }
  private async submit(index:number=-1,approve:boolean=false):Promise<void>{
    if(!this.client||!this.open||this.sending||this.blocked)return;
    const next=this.answers.slice();
    if(index>=0){
      const review=reviewAnswer(this.target.items[index],next[index],approve);
      if(!review)return;
      next[index]=review;
    }
    this.failed=false;this.sending=true;
    const outcome=await this.client.answerQuestion(this.target,next);
    if(outcome==='closed')this.closed();
    if(outcome==='error')this.failed=true;else this.open=false;
    this.sending=false;
  }
  @Builder private option(item:DesktopQuestionItem,index:number,choice:DesktopQuestionOption,offset:number){
    Row({space:S.Md}){
      Column(){
        Text(choice.label).width('100%').fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
        if(choice.description){
          Text(choice.description).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        }
      }.layoutWeight(1)
      if(this.picked(index,choice.label)){
        Image($r('app.media.pang_symbol_check_circle')).width(S.Xl).height(S.Xl).fillColor($r('app.color.pang_text_primary'))
      }
    }.width('100%').constraintSize({minHeight:52}).padding({left:S.Lg,right:S.Lg,top:S.Md,bottom:S.Md})
      .id('desktop-question-option-'+index+'-'+offset).backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Lg)
      .border({width:1.5,color:this.picked(index,choice.label)?$r('app.color.pang_text_primary'):Color.Transparent})
      .accessibilityGroup(true).accessibilitySelected(this.picked(index,choice.label))
      .enabled(!this.sending).onClick(()=>this.record(index,toggleOption(item,this.answers[index],choice.label)))
  }
  @Builder private question(item:DesktopQuestionItem,index:number){
    Column({space:S.Sm}){
      if(item.header){
        Text(item.header).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      }
      Text(item.question).fontSize(T.Body).lineHeight(T.Title3LineHeight+'fp').width('100%').fontColor($r('app.color.pang_text_primary'))
      if(item.detail){
        if(item.review){
          Text(item.detail).fontSize(T.Body).lineHeight(T.BodyLineHeight+'fp').width('100%')
            .fontColor($r('app.color.pang_text_primary')).copyOption(CopyOptions.LocalDevice)
        }
        else{Text(item.detail).width('100%').fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      }
      if(!item.review){
        ForEach(item.options,(choice:DesktopQuestionOption,offset:number)=>{
          this.option(item,index,choice,offset)
        },(choice:DesktopQuestionOption)=>choice.label)
      }
      TextArea({text:this.answers[index]?.custom||'',placeholder:item.review?$r('app.string.desktop_plan_feedback'):
        item.options.length?$r('app.string.desktop_question_other'):$r('app.string.desktop_question_answer')})
        .id('desktop-question-text-'+index).width('100%').constraintSize({minHeight:52}).fontSize(T.RowTitle)
        .backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Md).padding(S.Lg)
        .placeholderColor($r('app.color.pang_text_secondary')).fontColor($r('app.color.pang_text_primary'))
        .enabled(!this.sending).onChange((value:string)=>this.record(index,typeAnswer(item,this.answers[index],value)))
      if(item.review){
        Row({space:S.Sm}){
          Button(item.options.find((opt:DesktopQuestionOption)=>opt.label!==item.approve)?.label||$r('app.string.desktop_plan_revise'))
            .layoutWeight(1).id('desktop-question-revise-'+index).constraintSize({minHeight:S.MinTouchTarget-S.Xs})
            .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary'))
            .enabled(!this.blocked&&!this.sending).onClick(()=>{void this.submit(index,false);})
          Button(item.approve||$r('app.string.desktop_plan_approve')).layoutWeight(1).id('desktop-question-approve-'+index)
            .constraintSize({minHeight:S.MinTouchTarget-S.Xs}).backgroundColor($r('app.color.pang_primary_button'))
            .fontColor($r('app.color.pang_on_primary_button')).enabled(!!item.approve&&!this.blocked&&!this.sending)
            .onClick(()=>{void this.submit(index,true);})
        }.width('100%')
      }
    }.width('100%')
  }
  @Builder private title(){
    Column(){
      Row(){}.width(S.Huge).height(S.Xs).borderRadius(S.Xs).backgroundColor($r('app.color.pang_control_fill'))
      Text(this.isReview()?$r('app.string.desktop_plan_review_title'):$r('app.string.desktop_question_title'))
        .width('100%').fontSize(T.Headline).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
        .padding({top:S.Xl,left:S.MinTouchTarget,right:S.MinTouchTarget,bottom:S.Xxl+S.Xs})
    }.width('100%').padding({top:13})
  }
  @Builder private form(){
    Column(){
      this.title()
    Scroll(){
      Column({space:S.Lg}){
        if(this.target.callId&&!this.target.questionId){
          Text($r('app.string.desktop_question_later')).width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        }
        ForEach(this.target.items,(item:DesktopQuestionItem,index:number)=>{
          this.question(item,index)
        },(item:DesktopQuestionItem)=>item.id)
        if(this.failed){Text($r('app.string.desktop_err_request_failed')).fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))}
        if(this.isOrdinary()){
          Row({space:S.Sm}){
            Button($r('app.string.desktop_question_later_button')).id('desktop-question-later')
              .layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget-S.Xs}).backgroundColor(Color.Transparent)
              .fontColor($r('app.color.pang_text_primary')).enabled(!this.sending).onClick(()=>{this.open=false;})
            Button($r('app.string.desktop_question_submit')).id('desktop-question-submit')
              .layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget-S.Xs}).backgroundColor($r('app.color.pang_primary_button'))
              .fontColor($r('app.color.pang_on_primary_button')).enabled(!this.blocked&&!this.sending)
              .onClick(()=>{void this.submit();})
          }.width('100%')
        }
      }.width('100%').padding({left:S.Xxl,right:S.Xxl,bottom:S.Huge})
    }.width('100%').constraintSize({maxHeight:620})
    }.width('100%')
  }
  build(){
    Column({space:S.Md}){
      Text(this.isReview()?$r('app.string.desktop_ask_banner_plan'):$r('app.string.desktop_ask_banner',this.target.items.length))
        .width('100%').fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
      Button(this.isReview()?$r('app.string.desktop_plan_review_open'):$r('app.string.desktop_ask_open'))
        .id('desktop-question-open-'+(this.target.questionId||this.target.callId)).width('100%')
        .constraintSize({minHeight:S.MinTouchTarget-S.Xs}).backgroundColor($r('app.color.pang_primary_button'))
        .fontColor($r('app.color.pang_on_primary_button')).enabled(!this.sending&&!this.blocked)
        .onClick(()=>{this.answers=blankAnswers(this.target);this.failed=false;this.open=true;})
    }.width('100%').padding(S.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      .bindSheet($$this.open,this.form,{height:SheetSize.FIT_CONTENT,
        showClose:!this.isOrdinary(),dragBar:false,backgroundColor:$r('app.color.pang_surface')})
  }
}
