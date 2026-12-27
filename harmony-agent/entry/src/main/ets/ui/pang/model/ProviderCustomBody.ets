// Ported from ui/pages/providers/ProviderModelsTab.kt and CustomBodyFilter.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { customBodyError, formattedBody, hasThinkingKeys } from '../../../core/pang/model/customBody';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { TypedText } from '../../../core/eta/typedText';
import { EtaTextButton } from '../../eta/components/EtaControls';

@Component
export struct ProviderCustomBody{
  @Prop value:string='';
  @Prop isEnabled:boolean=true;
  forModel:boolean=false;
  @State private expanded:boolean=false;
  private typed:TypedText=new TypedText();
  change:(value:string)=>void=()=>{};
  aboutToAppear():void{this.expanded=!!this.value.trim();}
  private fieldId():string{return this.forModel?'model-body':'provider-body';}
  build(){
    Column({space:S.Dp8}){
      Row(){
        Text($r('app.string.provider_i18n_custom_body')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
        Image($r('app.media.ic_rounded_expand_more')).width(S.Dp24).height(S.Dp24)
          .fillColor($r('app.color.miuix_on_surface_variant_summary')).rotate({angle:this.expanded?180:0})
      }.width('100%').constraintSize({minHeight:S.Dp44}).id(this.fieldId()+'-toggle').onClick(()=>{this.expanded=!this.expanded;})
      if(this.expanded){
        Text(this.forModel?$r('app.string.provider_i18n_custom_body_model_summary'):$r('app.string.provider_i18n_custom_body_summary'))
          .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        TextArea({text:this.typed.show(this.value),placeholder:$r('app.string.provider_i18n_custom_body_hint')})
          .fontSize(F.Body2).fontFamily('monospace').width('100%').height(120).id(this.fieldId()+'-json')
          .enabled(this.isEnabled).onChange((v:string)=>this.change(this.typed.typed(v)))
        if(customBodyError(this.value)){
          Text(customBodyError(this.value)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_error'))
        }else if(hasThinkingKeys(this.value)){
          Text($r('app.string.provider_i18n_custom_body_thinking_hint')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        }
        EtaTextButton({controlId:this.fieldId()+'-format',text:$r('app.string.provider_i18n_custom_body_format'),
          isEnabled:this.isEnabled&&!!this.value.trim()&&!customBodyError(this.value),onAction:()=>{this.change(formattedBody(this.value));}})
      }
    }.alignItems(HorizontalAlign.Start).width('100%')
  }
}
