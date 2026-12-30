// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/imagegen/ImageGenSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangTypography as T, PangSpacing as P, PangShapes as R } from '../../../core/eta/pangTokens';
import { TypedText } from '../../../core/eta/typedText';

@Component
export struct ImageSettingField {
  @Require @Prop label:Resource;
  @Prop controlId:string='';
  @Prop value:string='';
  @Prop @Watch('newSource') source:string='';
  @Prop hidden:boolean=false;
  @Prop secret:boolean=false;
  @Prop saved:boolean=false;
  change:(value:string)=>void=()=>{};
  reveal:()=>void=()=>{};
  @State private focused:boolean=false;
  private floating():boolean{return this.focused||this.saved||!!this.value;}
  private caption():ResourceStr{
    if(!this.value&&!this.saved)return this.label;
    try{
      const full=this.getUIContext().getHostContext()?.resourceManager.getStringSync(this.label.id);
      return full?.split(/[：:（(]/)[0].trim()||this.label;
    }catch(_){return this.label;}
  }
  private typed:TypedText=new TypedText();
  private newSource():void{this.typed=new TypedText();}
  build(){
    Row(){
      Stack({alignContent:Alignment.Start}){
        // The label reserves its wrapped height even while floating, so editing
        // a long URL hint does not push the next field around at large font sizes.
        Text(this.label).width('100%').fontSize(T.Body).lineHeight(T.RowTitleLineHeight+'fp')
          .fontColor($r('app.color.pang_text_secondary')).visibility(this.floating()?Visibility.Hidden:Visibility.Visible)
          .accessibilityLevel('no').hitTestBehavior(HitTestMode.None)
        Column(){
          if(this.floating()){
            Text(this.caption()).fontSize(T.Micro).lineHeight(T.MicroLineHeight+'fp').width('100%')
              .fontColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
          }
          TextInput({text:this.typed.show(this.value),placeholder:this.saved?$r('app.string.port_key_saved'):''})
            .id(this.controlId).type(this.secret&&this.hidden?InputType.Password:InputType.Normal)
            .accessibilityText(this.label).width('100%').height(T.BodyLineHeight+'fp').padding(0).fontSize(T.Body)
            .showPasswordIcon(false).enableAutoFill(false).backgroundColor(Color.Transparent)
            .caretColor($r('app.color.pang_text_primary')).fontColor($r('app.color.pang_text_primary')).enterKeyType(EnterKeyType.Done)
            .onFocus(()=>{this.focused=true;}).onBlur(()=>{this.focused=false;})
            .onChange((text:string)=>this.change(this.typed.typed(text)))
        }.width('100%')
      }.layoutWeight(1).constraintSize({minHeight:P.MinTouchTarget})
        .onClick(()=>{this.getUIContext().getFocusController().requestFocus(this.controlId);})
      if(this.secret||this.value){
        Button({type:ButtonType.Circle}){
          Image(this.secret?this.hidden?$r('app.media.ic_rounded_visibility'):$r('app.media.ic_rounded_visibility_off'):
            $r('app.media.ic_rounded_close')).width(P.Xl).height(P.Xl).fillColor($r('app.color.pang_text_secondary'))
        }.width(P.MinTouchTarget).height(P.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
          .id(this.controlId+(this.secret?'-reveal':'-clear'))
          .accessibilityText(this.secret?$r('app.string.imagegen_toggle_api_key_visibility'):$r('app.string.tool_clear_text'))
          .onClick(()=>{if(this.secret)this.reveal();else this.change(this.typed.typed(''));})
      }
    }.width('100%').constraintSize({minHeight:P.Jumbo})
      .padding({left:P.Lg,right:this.secret||this.value?P.Xs:P.Lg,top:P.Xs,bottom:P.Xs})
      .backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Md)
      .border({width:0.5,color:this.focused?$r('app.color.pang_outline_strong'):Color.Transparent})
  }
}
