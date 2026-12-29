// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/imagegen/ImageGenSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangTypography as T, PangSpacing as P } from '../../../core/eta/pangTokens';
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
  private typed:TypedText=new TypedText();
  private newSource():void{this.typed=new TypedText();}
  build(){
    Row(){
      Column(){
        Text(this.label).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').width('100%')
          .fontColor($r('app.color.pang_text_secondary'))
        TextInput({text:this.typed.show(this.value),placeholder:this.saved?$r('app.string.port_key_saved'):''})
          .id(this.controlId).type(this.secret&&this.hidden?InputType.Password:InputType.Normal)
          .accessibilityText(this.label).width('100%').height(P.Xxl+P.Sm).padding(0).fontSize(T.Body)
          .showPasswordIcon(false).enableAutoFill(false).backgroundColor(Color.Transparent)
          .fontColor($r('app.color.pang_text_primary')).enterKeyType(EnterKeyType.Done)
          .onChange((text:string)=>this.change(this.typed.typed(text)))
      }.layoutWeight(1)
      if(this.secret||this.value){
        Button({type:ButtonType.Circle}){
          Image(this.secret?this.hidden?$r('app.media.ic_rounded_visibility'):$r('app.media.ic_rounded_visibility_off'):
            $r('app.media.ic_rounded_close')).width(P.Xl).height(P.Xl).fillColor($r('app.color.pang_text_secondary'))
        }.width(P.MinTouchTarget).height(P.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
          .id(this.controlId+(this.secret?'-reveal':'-clear'))
          .accessibilityText(this.secret?$r('app.string.imagegen_toggle_api_key_visibility'):$r('app.string.tool_clear_text'))
          .onClick(()=>{if(this.secret)this.reveal();else this.change(this.typed.typed(''));})
      }
    }.width('100%').constraintSize({minHeight:P.MinTouchTarget})
  }
}
