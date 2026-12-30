// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ProviderComponents.kt,
// ModelProviderDetailScreen.kt @ 3b1794d. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { isShortPageWindow } from '../../../../core/eta/adaptivePageLayout';
import { providerTextFp, providerCaptionInset, providerSideInset, catalogTitleInsets } from '../../../../core/pang/model/providerSizing';
import { PangTypography as T } from '../../../../core/eta/pangTokens';
import { TypedText } from '../../../../core/eta/typedText';
import { EtaComponentSizes as S, EtaPageDefaults as P, MiuixFontSizes as F } from '../../../../core/eta/tokens';
import { EmptyEtaSlot } from '../../components/EtaCard';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle } from '../../components/EtaPreferenceStyle';
import { AdaptiveTopAppBar } from '../../components/AdaptiveTopAppBar';
import { MiuixBackButton } from '../../components/MiuixBackButton';
import { TopBarBackdrop } from '../../components/TopBarBackdrop';
import { modelBrandResource } from '../../components/ModelBrandResources';
@Component
export struct ProviderSection {
  @Prop formCaption:boolean=false;
  @Prop title:ResourceStr='';@BuilderParam content:()=>void=EmptyEtaSlot;
  private fontScale():number{
    const ui=this.getUIContext();
    return ui.px2vp(ui.fp2px(F.Footnote1))/F.Footnote1;
  }
  private captionInset():number{return this.formCaption?providerCaptionInset(this.fontScale()):0;}
  private captionSize():number{return this.formCaption?providerTextFp(F.Footnote1,25,this.fontScale()):F.Subtitle;}
  @Builder private sectionBody(){
    // Paint the extra space inside the card without moving the first field.
    if(this.title!==''&&this.captionInset()>0){
      Column(){this.content()}.width('100%').padding({top:this.captionInset()*3/4})
    }else{
      this.content()
    }
  }
  build(){
    Column(){
      if(this.title!==''){
        EtaPreferenceGroupTitle({title:this.title,titleSize:this.captionSize()})
          .padding({top:this.captionInset()/4})
      }
      EtaPreferenceGroup({content:()=>{this.sectionBody();}})
    }.width('100%')
  }
}
@Component
export struct ProviderBrandIcon {
  @Prop source:string='';@Prop model:string='';
  build(){
    if(modelBrandResource(this.model,this.source)!==null){
      Image(modelBrandResource(this.model,this.source)!).width(S.Dp24).height(S.Dp24).borderRadius(S.Dp24).objectFit(ImageFit.Contain).accessibilityLevel('no')
    }else{
      Image($r('app.media.ic_rounded_dns')).width(S.Dp24).height(S.Dp24).borderRadius(S.Dp24).objectFit(ImageFit.Contain)
        .fillColor($r('app.color.eta_preference_blue')).accessibilityLevel('no')
    }
  }
}
@Component
export struct ProviderPage {
  @Provide('etaPreferenceTheme') preferenceTheme:boolean=true;
  @Prop title:ResourceStr='';
  @Prop compactTitle:boolean=false;
  @Prop maximumAction:ResourceStr='';
  @Prop blurEnabled:boolean=true;
  @BuilderParam content:()=>void=EmptyEtaSlot;
  @BuilderParam actions:()=>void=EmptyEtaSlot;
  onBack:()=>void=()=>{};
  private list:Scroller=new Scroller();
  @State private widthVp:number=0;
  @State private heightVp:number=0;
  @State private catalogScroll:number=0;
  @State private expanded:number=101;
  @State private actionsWidth:number=0;

  private compact():boolean{
    return this.compactTitle||this.widthVp>=P.WideScreenMinWidth||isShortPageWindow(this.heightVp);
  }
  private headingFont():number{
    const ui=this.getUIContext();
    return providerTextFp(F.Body1,27,ui.px2vp(ui.fp2px(F.Body1))/F.Body1);
  }
  private actionFont():number{
    const ui=this.getUIContext();
    return providerTextFp(T.Callout,24,ui.px2vp(ui.fp2px(T.Callout))/T.Callout);
  }
  private reservedHeight():number{
    if(this.maximumAction===''||this.widthVp<=0)return 52;
    try{
      const ui=this.getUIContext(),font=this.actionFont();
      const size=ui.getMeasureUtils().measureTextSize({textContent:this.maximumAction,fontSize:font+'fp',
        lineHeight:(font*T.CalloutLineHeight/T.Callout)+'fp',constraintWidth:Math.max(1,(this.widthVp-16)*0.42-20)+'vp'});
      const height=ui.px2vp(Number(size.height));
      return Number.isFinite(height)?Math.max(52,Math.ceil(height)+12):52;
    }catch(_){return 52;}
  }
  private titleInsets():Padding{
    try{return this.measuredInsets();}
    catch(_){
      const inset=Math.max(S.Dp48,this.actionsWidth)+S.Dp12;
      return {left:inset,right:inset};
    }
  }
  private measuredInsets():Padding{
    const ui=this.getUIContext();
    const last=this.maximumAction===''?0:ui.px2vp(Number(ui.getMeasureUtils().measureTextSize({
      textContent:this.maximumAction,fontSize:this.actionFont()+'fp'
    }).width));
    const name=ui.px2vp(Number(ui.getMeasureUtils().measureTextSize({
      textContent:this.title,fontSize:this.headingFont()+'fp',fontWeight:600
    }).width));
    const inset=catalogTitleInsets(this.widthVp,this.actionsWidth,last,name);
    return {left:inset.left,right:inset.right};
  }
  @Builder private back(){MiuixBackButton({chevron:true,onAction:this.onBack})}
  @Builder private bar(){
    if(this.compact()){
      Stack(){
        Text(this.title).fontSize(this.headingFont()).fontWeight(600).textAlign(TextAlign.Center)
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
          .width('100%').padding(this.titleInsets())
          .hitTestBehavior(HitTestMode.None)
        Row(){
          this.back()
          Blank()
          Row(){this.actions()}.constraintSize({maxWidth:'42%'})
            .onAreaChange((_old,area)=>{this.actionsWidth=Number(area.width);})
        }.width('100%').padding({left:S.Dp8,right:S.Dp8})
      }.width('100%').constraintSize({minHeight:this.reservedHeight()})
    }else{
      Column(){
        AdaptiveTopAppBar({title:this.title,capLargeHeading:true,tightTitle:true,tightTitleBottom:7,
          scrollOffset:this.catalogScroll,navigationIcon:()=>{this.back();},actions:()=>{this.actions();}})
      }.width('100%').onAreaChange((_old,area)=>{
        if(this.catalogScroll===0&&Number(area.height)>0)this.expanded=Number(area.height);
      })
    }
  }
  build(){
    // The compact catalog toolbar can gain a second line at large type or
    // when the selection count grows. Lay it out with the list in one pass.
    Column(){
      if(this.compactTitle){
        TopBarBackdrop({pageKind:'grouped',isEnabled:this.blurEnabled,content:()=>{this.bar();}})
        List({scroller:this.list}){this.content()}
          .width('100%').layoutWeight(1).edgeEffect(EdgeEffect.Spring).scrollBar(BarState.Auto)
          .contentStartOffset(S.Dp7).contentEndOffset(S.Dp24)
          .padding({left:providerSideInset(this.widthVp),right:providerSideInset(this.widthVp)})
      }else{
        Stack({alignContent:Alignment.Top}){
          // Keep the expanded list inset while the header collapses. Moving the
          // viewport edge during a swipe would change which row is under the finger.
          List({scroller:this.list}){this.content()}
            .width('100%').height('100%').edgeEffect(EdgeEffect.Spring).scrollBar(BarState.Auto)
            .contentStartOffset(this.compact()?S.Dp56:this.expanded)
            .contentEndOffset(S.Dp24)
            .padding({left:providerSideInset(this.widthVp),right:providerSideInset(this.widthVp)})
            .onDidScroll(()=>{
              const y=this.list.currentOffset().yOffset;
              if(Number.isFinite(y))this.catalogScroll=Math.min(this.expanded,Math.max(0,y));
            })
          TopBarBackdrop({pageKind:'grouped',isEnabled:this.blurEnabled,content:()=>{this.bar();}})
        }.width('100%').height('100%')
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.eta_settings_background'))
      .onAreaChange((_old,area)=>{this.widthVp=Number(area.width);this.heightVp=Number(area.height);})
  }
}
@Component
export struct ProviderTextField {
  @Prop controlId:string='';
  @Prop isRequired:boolean=false;
  private typedValue:TypedText=new TypedText();
  @Prop value:string='';@Prop label:ResourceStr='';@Prop isEnabled:boolean=true;@Prop secret:boolean=false;
  onChange:(value:string)=>void=()=>{};
  build(){Column({space:S.Dp4}){
    if(this.isRequired){
      Row({space:S.Dp8}){
        Text(this.label).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(1)
        Text($r('app.string.form_required')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_primary')).flexShrink(0)
      }.width('100%')
    }else{
      Text(this.label).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
    }
    TextInput({text:this.typedValue.show(this.value),placeholder:this.label})
      .id(this.controlId||'provider-field-'+(typeof this.label==='string'?this.label:String(this.label.id))).type(this.secret?InputType.Password:InputType.Normal).showPasswordIcon(true)
      .fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_secondary')).enabled(this.isEnabled).onChange((value:string)=>this.onChange(this.typedValue.typed(value)))
  }.width('100%')}
}
