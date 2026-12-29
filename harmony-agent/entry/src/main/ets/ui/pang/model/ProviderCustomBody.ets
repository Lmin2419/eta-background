// Ported from ui/pages/providers/ProviderCustomBodyEditor.kt and CustomBodyFilter.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { RequestBodySummary, requestBodySummary, formattedBody } from '../../../core/pang/model/customBody';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { TypedText } from '../../../core/eta/typedText';
import { EtaTextButton } from '../../eta/components/EtaControls';

@Component
export struct ProviderCustomBody{
  @Prop value:string='';
  @Prop isEnabled:boolean=true;
  @Prop thinkingEnabled:boolean=true;
  forModel:boolean=false;
  @State private expanded:boolean=false;
  @Prop canRevert:boolean=false;
  revert:()=>void=()=>{};
  private typed:TypedText=new TypedText();
  change:(value:string)=>void=()=>{};
  aboutToAppear():void{this.expanded=!!this.value.trim();}
  private fieldId():string{return this.forModel?'model-body':'provider-body';}
  private lastRaw?:string;
  private lastSummary:RequestBodySummary={count:0,thinking:false};
  private summary():RequestBodySummary{
    if(this.value!==this.lastRaw){
      this.lastRaw=this.value;
      this.lastSummary=requestBodySummary(this.value);
    }
    return this.lastSummary;
  }
  private canFormat():boolean{
    if(!this.isEnabled||this.summary().issue||!this.summary().count)return false;
    return formattedBody(this.value)!==this.value;
  }
  private helper():ResourceStr{
    if(this.summary().issue)return this.warning();
    if(!this.summary().thinking)return $r('app.string.provider_i18n_custom_body_hint');
    return this.thinkingEnabled?$r('app.string.provider_i18n_custom_body_thinking_hint'):
      $r('app.string.provider_i18n_custom_body_thinking_disabled_hint');
  }
  private warning():ResourceStr{
    const issue=this.summary().issue;
    if(!issue)return '';
    switch(issue.kind){
      case 'size':return $r('app.string.provider_i18n_custom_body_err_too_large');
      case 'object':return $r('app.string.provider_i18n_custom_body_err_not_object');
      case 'blank':return $r('app.string.provider_i18n_custom_body_err_blank_key');
      case 'protected':return $r('app.string.provider_i18n_custom_body_err_protected_key',issue.key);
      case 'number':return $r('app.string.pang_model_body_number_out_of_range');
      default:return $r('app.string.provider_i18n_custom_body_err_invalid_json');
    }
  }
  private statusLabel():ResourceStr{
    const state=this.summary();
    if(state.issue)return $r('app.string.provider_i18n_custom_body_invalid_title');
    if(!state.count)return $r('app.string.provider_i18n_custom_body_unset');
    return $r('app.plural.provider_i18n_custom_body_count',state.count,state.count);
  }
  build(){
    Column({space:S.Dp8}){
      Row(){
        Column({space:S.Dp4}){
          if(this.forModel){
            Text($r('app.string.provider_i18n_custom_body')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
          }
          Text(this.statusLabel()).id(this.fieldId()+'-status').fontSize(this.forModel?F.Footnote1:F.Body1)
            .fontColor(this.summary().issue?$r('app.color.miuix_error'):this.forModel?$r('app.color.miuix_on_surface_variant_summary'):$r('app.color.miuix_on_surface'))
          if(!this.forModel){
            Text($r('app.string.provider_i18n_custom_body_summary')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
          }
        }.alignItems(HorizontalAlign.Start).layoutWeight(1)
        Image($r('app.media.ic_rounded_expand_more')).width(S.Dp24).height(S.Dp24)
          .accessibilityText(this.expanded?$r('app.string.speech_collapse'):$r('app.string.speech_expand'))
          .fillColor($r('app.color.miuix_on_surface_variant_summary')).rotate({angle:this.expanded?180:0})
          .animation({duration:200,curve:Curve.EaseInOut})
      }.width('100%').constraintSize({minHeight:S.Dp48}).enabled(this.isEnabled).id(this.fieldId()+'-toggle').onClick(()=>{this.expanded=!this.expanded;})
      if(this.forModel){
        Text($r('app.string.provider_i18n_custom_body_model_summary'))
          .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      }
      if(this.expanded){
        if(!this.forModel){
          EtaTextButton({controlId:'provider-body-revert',text:$r('app.string.pang_model_body_revert'),
            isEnabled:this.isEnabled&&this.canRevert,onAction:()=>{this.typed=new TypedText();this.revert();}})
        }
        TextArea({text:this.typed.show(this.value),placeholder:'{"temperature": 0.7}'})
          .fontSize(F.Body2).fontFamily('monospace').width('100%').minLines(4).maxLines(12).id(this.fieldId()+'-json')
          .enableAutoFill(false).enabled(this.isEnabled).onChange((v:string)=>this.change(this.typed.typed(v)))
        Text(this.helper()).id(this.fieldId()+(this.summary().issue?'-error':'-helper')).fontSize(F.Footnote1)
          .fontColor(this.summary().issue?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary'))
          .padding({left:S.Dp4})
        EtaTextButton({controlId:this.fieldId()+'-format',text:$r('app.string.provider_i18n_custom_body_format'),
          isEnabled:this.canFormat(),onAction:()=>{this.change(this.typed.typed(formattedBody(this.value)));}})
      }
    }.alignItems(HorizontalAlign.Start).width('100%')
  }
}
