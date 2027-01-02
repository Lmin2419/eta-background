// Ported from ui/screens/subagent/SubagentSettingsScreen.kt (SubagentModelPickerContent and model rows).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { sheetBodyLimit } from '../../../core/pang/shell/sheetViewport';
import { window } from '@kit.ArkUI';
import { ModelProfile } from '../../../core/profiles';
import { AuxiliaryGroup, AuxiliaryOption, auxiliaryGroups, matchingAuxiliaryGroups } from '../../../core/pang/chat/auxiliaryModelPicker';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaDropdownItem, EtaOverlayDropdownPreference, dropdownTextScale } from '../../eta/components/EtaDropdownPreference';
import { modelBrandResource } from '../../eta/components/ModelBrandResources';

@Component
export struct SubagentModelPickerContent {
  @Prop @Watch('refreshGroups') profiles:ModelProfile[]=[];
  @Prop modelKey:string='';
  @Prop primaryModel:string='';
  @Prop primaryProvider:string='';
  @Prop inheritLabel:ResourceStr=$r('app.string.subagent_settings_follow_primary');
  onSelect:(key:string,profile:string,model:string)=>void=()=>{};
  @State private query:string='';
  @State private provider:string='';
  @State private groups:AuxiliaryGroup[]=[];
  private list:Scroller=new Scroller();

  @Prop sheetHeight:number=0;
  @State private windowHeight:number=0;
  private viewportLimit():number|undefined{return sheetBodyLimit(this.windowHeight,this.sheetHeight,0.68);}
  @State private unfilteredHeight:number=0;
  private owner:window.Window|undefined=undefined;
  private resized=(size:window.Size):void=>{
    if(size.height>0)this.windowHeight=this.getUIContext().px2vp(size.height);
  };
  aboutToAppear():void{
    this.refreshGroups();
    // Use the window until the centered sheet reports its own height.
    try{
      const name=this.getUIContext().getWindowName();
      if(name){
        this.owner=window.findWindow(name);
        this.resized(this.owner.getWindowProperties().windowRect);
        this.owner.on('windowSizeChange',this.resized);
      }
    }catch(_){this.owner=undefined;}
  }
  aboutToDisappear():void{
    try{this.owner?.off('windowSizeChange',this.resized);}catch(_){ /* window already closed */ }
    this.owner=undefined;
  }
  private refreshGroups():void{
    this.groups=auxiliaryGroups(this.profiles);
    if(!this.groups.some(g=>g.id===this.provider))this.provider='';
  }
  private filters():EtaDropdownItem[]{
    return [new EtaDropdownItem('',$r('app.string.model_picker_filter_all'))].concat(
      this.groups.map(g=>new EtaDropdownItem(g.id,g.name)));
  }
  private inherit():boolean{
    return !this.modelKey||!this.groups.some(g=>g.options.some(o=>o.key===this.modelKey));
  }
  @Builder private highlight(){
    Row().width('100%').height('100%').backgroundColor($r('app.color.miuix_primary')).opacity(0.10)
  }
  @Builder private option(key:string,profile:string,model:string,provider:string,title:ResourceStr,subtitle:ResourceStr,selected:boolean){
    Row({space:S.Dp12}){
      if(modelBrandResource(model,provider)!==null){
        Image(modelBrandResource(model,provider)!).width(S.Dp20).height(S.Dp20).objectFit(ImageFit.Contain).accessibilityLevel('no')
      }else{
        Image($r('app.media.ic_rounded_dns')).width(S.Dp20).height(S.Dp20)
          .fillColor($r('app.color.eta_preference_blue')).accessibilityLevel('no')
      }
      Column(){
        Text(title).fontSize(F.Body1).fontWeight(selected?600:FontWeight.Normal)
          .fontColor(selected?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        if(subtitle!==''){
          Text(subtitle).fontSize(F.Footnote2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        }
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      if(selected){
        Image($r('app.media.pang_symbol_check')).width(S.Dp18).height(S.Dp18)
          .fillColor($r('app.color.miuix_primary')).accessibilityLevel('no')
      }
    }.padding({left:S.Dp12,right:S.Dp12,top:S.Dp10,bottom:S.Dp10})
      .margin({left:S.Dp12,right:S.Dp12,top:S.Dp2,bottom:S.Dp2})
      .borderRadius(S.Dp14).clip(true).background(selected?this.highlight:undefined)
      .accessibilityGroup(true).id(key?'aux-option-'+key:'aux-inherit')
      .onClick(()=>this.onSelect(key,profile,key?model:''))
  }
  build(){
    Column(){
      Search({value:this.query,placeholder:$r('app.string.subagent_search_models')})
        .id('aux-search').fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_surface_container_highest'))
        .margin({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8})
        .onChange((value:string)=>{this.query=value;this.list.scrollEdge(Edge.Top);})
      if(this.groups.length>1){
        EtaOverlayDropdownPreference({controlId:'aux-provider',settingsScale:dropdownTextScale(this.getUIContext()),
          title:$r('app.string.model_picker_filter_all'),items:this.filters(),
          selectedIndex:this.groups.findIndex(g=>g.id===this.provider)+1,
          onSelectedIndexChange:(index:number)=>{this.provider=this.groups[index-1]?.id||'';this.list.scrollEdge(Edge.Top);}})
      }
      Scroll(this.list){Column(){
        if(!this.query.trim()&&!this.provider){
          Row(){
            this.option('','',this.primaryModel,this.primaryProvider,this.inheritLabel,
              this.primaryModel?$r('app.string.subagent_settings_follow_primary_current',this.primaryModel):
                $r('app.string.subagent_settings_follow_primary_hint'),this.inherit())
          }
        }
        ForEach(matchingAuxiliaryGroups(this.groups,this.query,this.provider),(group:AuxiliaryGroup)=>{
          if(!this.provider){
            Row(){
              Text(group.name).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
                .padding({left:S.Dp20,right:S.Dp20,top:S.Dp12,bottom:S.Dp4})
            }
          }
          ForEach(group.options,(o:AuxiliaryOption)=>{
            Row(){
              this.option(o.key,o.profile,o.model,o.provider,o.name,o.model.toLowerCase()===o.name.toLowerCase()?'':o.model,
                o.key===this.modelKey)
            }
          },(o:AuxiliaryOption)=>JSON.stringify([o.key,o.name,o.provider,this.modelKey]))
        },(g:AuxiliaryGroup)=>JSON.stringify([g.id,g.name,g.options,this.provider,this.modelKey]))
      }.alignItems(HorizontalAlign.Start).width('100%').padding({bottom:S.Dp16})}
        .width('100%').flexShrink(1).align(Alignment.Top)
    }.width('100%').constraintSize({maxHeight:this.viewportLimit(),
      minHeight:this.query||this.provider?Math.min(this.unfilteredHeight,this.viewportLimit()??this.unfilteredHeight):0})
      .onAreaChange((_:Area,area:Area)=>{
        if(!this.query&&!this.provider)this.unfilteredHeight=Number(area.height);
      })
  }
}
