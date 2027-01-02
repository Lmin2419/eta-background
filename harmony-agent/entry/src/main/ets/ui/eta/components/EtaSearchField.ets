// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaSearchField.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { providerTextFp } from '../../../core/pang/model/providerSizing';
import { TypedText } from '../../../core/eta/typedText';
import { hideKeyboard } from '../../../platform/EtaKeyboard';

@Component
export struct EtaSearchField {
  @Prop value:string='';
  @Prop label:Resource=$r('app.string.ui_search_model_df5586');
  @Prop controlId:string='';
  onValueChange:(value:string)=>void=()=>{};
  @State private focused:boolean=false;
  private typed:TypedText=new TypedText();

  private scaled(base:number,large:number):number{
    const ui=this.getUIContext();
    const scale=ui.px2vp(ui.fp2px(base))/base;
    return Number.isFinite(scale)&&scale>0?providerTextFp(base,large,scale)*scale:base;
  }
  private fieldHeight():number{return Math.max(S.Dp44,S.Dp20+this.scaled(20,40));}
  private clear():void{
    this.onValueChange(this.typed.typed(''));
    this.getUIContext().getFocusController().requestFocus(this.controlId);
  }
  private cancel():void{
    this.onValueChange(this.typed.typed(''));
    hideKeyboard(this.getUIContext());
  }
  build(){
    Row(){
      Row({space:S.Dp8}){
        Image($r('app.media.pang_symbol_search')).width(S.Dp20).height(S.Dp20)
          .fillColor($r('app.color.pang_text_tertiary')).accessibilityLevel('no')
        Stack({alignContent:Alignment.Start}){
          // Keep the focus owner mounted. Only the drawn, separately measurable hint wraps.
          if(!this.value.length){
            Text(this.label).width('100%').fontSize(this.scaled(T.Subhead,27)+'vp')
              .lineBreakStrategy(LineBreakStrategy.BALANCED).fontColor($r('app.color.pang_text_tertiary'))
              .padding({top:S.Dp10,bottom:S.Dp10}).accessibilityLevel('no').hitTestBehavior(HitTestMode.None)
          }
          TextInput({text:this.typed.show(this.value),placeholder:this.label}).id(this.controlId)
          .fontSize(this.scaled(T.Subhead,27)+'vp').placeholderFont({size:this.scaled(T.Subhead,27)+'vp'})
          .fontColor($r('app.color.pang_text_primary'))
          .caretColor($r('app.color.pang_text_primary')).placeholderColor(Color.Transparent)
          .enterKeyType(EnterKeyType.Search).height(this.fieldHeight())
          .backgroundColor($r('app.color.eta_transparent')).width('100%')
          .padding({left:0,right:0,top:S.Dp10,bottom:S.Dp10}).accessibilityText(this.label)
          .onFocus(()=>{this.focused=true;}).onBlur(()=>{this.focused=false;})
          .onChange((value:string)=>this.onValueChange(this.typed.typed(value)))
        }.layoutWeight(1)
        if(this.value.length){
          Button({type:ButtonType.Normal}){
            Image($r('app.media.pang_symbol_close')).width(S.Dp20).height(S.Dp20)
              .fillColor($r('app.color.pang_text_tertiary')).accessibilityLevel('no')
          }.width(S.Dp48).height(S.Dp44).padding(0).backgroundColor($r('app.color.eta_transparent'))
            .focusOnTouch(false).id(this.controlId+'-clear').accessibilityText($r('app.string.eta_clear_search'))
            .onClick(()=>this.clear())
        }
      }.layoutWeight(1).constraintSize({minHeight:S.Dp44}).borderRadius(this.fieldHeight()/2)
        .backgroundColor($r('app.color.pang_control_fill')).padding({left:S.Dp14,right:S.Dp4})
      if(this.focused){
        Button($r('app.string.action_cancel')).fontSize(this.scaled(T.Subhead,27)+'vp')
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.eta_transparent'))
          .padding({left:S.Dp8,right:S.Dp8}).constraintSize({minHeight:S.Dp44})
          .focusOnTouch(false).id(this.controlId+'-cancel').onClick(()=>this.cancel())
      }
    }.width('100%')
  }
}
