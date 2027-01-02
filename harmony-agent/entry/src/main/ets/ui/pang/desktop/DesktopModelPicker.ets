// Ported from Android DesktopSessionSheet and EtaEffortSlider @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { DeskModelState, DeskProvider, DeskModel, DeskModelSelection, desktopProviderSource,
  modelEfforts, readCatalog, selectableModel } from '../../../core/pang/desktop/desktopModels';
import { renderKey } from '../../../core/eta/renderKey';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaOverlayDropdownPreference, EtaDropdownItem } from '../../eta/components/EtaDropdownPreference';
import { modelBrandResource } from '../../eta/components/ModelBrandResources';

@Component
export struct DesktopModelPicker {
  client:DesktopClient|undefined=undefined;
  @Prop sessionId:string='';
  @Prop ready:boolean=false;
  @Prop overview:boolean=false;
  @Prop state:DeskModelState={catalog:readCatalog(),model:null};
  @State private draft:number=-1;
  private dragSession:string='';
  private dragSelection:DeskModelSelection|null=null;
  private dragLevels:string[]=[];

  private selection():DeskModelSelection|null{return selectableModel(this.state);}
  private index(group:DeskProvider):number{
    const current=this.selection();
    if(!current||current.provider!==group.id)return -1;
    return group.models.findIndex((item:DeskModel)=>item.id===current.model);
  }
  private effortIndex():number{
    const levels=modelEfforts(this.state);
    return this.draft>=0&&this.draft<levels.items.length?this.draft:Math.max(0,levels.items.indexOf(levels.current));
  }
  private label(value:string):Resource{
    switch(value){
      case 'off':return $r('app.string.eta_effort_off');
      case 'minimal':return $r('app.string.eta_effort_minimal');
      case 'low':return $r('app.string.eta_effort_low');
      case 'medium':return $r('app.string.eta_effort_medium');
      case 'high':return $r('app.string.eta_effort_high');
      case 'xhigh':return $r('app.string.eta_effort_xhigh');
      case 'max':return $r('app.string.eta_effort_max');
      default:return $r('app.string.eta_effort_auto');
    }
  }
  private change(value:number,mode:SliderChangeMode):void{
    if(mode===SliderChangeMode.Begin||mode===SliderChangeMode.Click){
      this.dragSession=this.sessionId;
      this.dragSelection=this.selection();
      this.dragLevels=modelEfforts(this.state).items;
    }
    if(mode===SliderChangeMode.Moving){this.draft=value;return;}
    if(mode!==SliderChangeMode.End&&mode!==SliderChangeMode.Click)return;
    const selected=this.dragSelection,level=this.dragLevels[value];
    this.dragSelection=null;this.draft=-1;
    if(!this.ready||!selected||!level||this.dragSession!==this.sessionId||level===modelEfforts(this.state).current)return;
    void this.client?.selectModel(this.sessionId,{provider:selected.provider,model:selected.model,reasoningEffort:level});
  }
  @Builder private logo(provider:string){
    if(modelBrandResource('',desktopProviderSource(provider))!==null){
      Image(modelBrandResource('',desktopProviderSource(provider))!).width(28).height(28).accessibilityLevel('no')
    }
  }
  @Builder private group(group:DeskProvider){
    if(this.state.catalog.groups.length>1){
      Text(group.name).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
    }
    EtaOverlayDropdownPreference({title:group.name,controlId:'desktop-model-'+group.id,
      items:group.models.map((item:DeskModel)=>new EtaDropdownItem(item.id,item.name)),
      hasLeading:!this.overview&&modelBrandResource('',desktopProviderSource(group.id))!==null,startAction:()=>{this.logo(group.id);},
      isEnabled:this.ready,selectedIndex:this.index(group),onSelectedIndexChange:(index:number):void=>{
        const item=group.models[index];
        if(this.ready&&item&&index!==this.index(group))void this.client?.selectModel(this.sessionId,{provider:group.id,model:item.id});
      }})
  }
  @Builder private slider(){
    Column(){
      Row({space:S.Sm}){
        Text($r('app.string.hig_reasoning')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        Text(this.label(modelEfforts(this.state).items[this.effortIndex()])).fontSize(T.Subhead)
          .fontColor($r('app.color.pang_text_secondary')).id('desktop-effort-value')
      }.width('100%')
      if(modelEfforts(this.state).items.length>1){
        Slider({min:0,max:modelEfforts(this.state).items.length-1,value:this.effortIndex(),step:1,style:SliderStyle.OutSet})
          .width('100%').height(44).responseRegion({x:0,y:-2,width:'100%',height:S.MinTouchTarget})
          .trackThickness(4).blockSize({width:26,height:26}).selectedColor($r('app.color.pang_text_primary')).showSteps(true).stepSize(8).stepColor($r('app.color.pang_text_primary')).showTips(false)
          .enabled(this.ready).id('desktop-effort').accessibilityText($r('app.string.hig_reasoning'))
          .onChange((value:number,mode:SliderChangeMode)=>this.change(value,mode))
        Row(){
          Text($r('app.string.eta_effort_faster')).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
          Text($r('app.string.eta_effort_deeper')).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
        }.width('100%').justifyContent(FlexAlign.SpaceBetween)
      }
    }.width('100%').backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Lg)
      .padding({left:16,right:16,top:14,bottom:12})
  }
  build(){
    Column({space:this.overview?10:S.Sm}){
      Column({space:this.overview?4:S.Sm}){
        Text($r('app.string.desktop_models')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_tertiary'))
          .margin({top:this.overview?12:0,left:this.overview?16:0})
        Column({space:S.Sm}){
          ForEach(this.state.catalog.groups,(group:DeskProvider)=>{
            this.group(group)
          },(group:DeskProvider)=>renderKey(group.id,group))
        }.width('100%').alignItems(HorizontalAlign.Start)
      }.width('100%').alignItems(HorizontalAlign.Start)
      if(modelEfforts(this.state).items.some((item:string)=>item!=='off')){this.slider()}
    }.width('100%').alignItems(HorizontalAlign.Start)
      .padding({left:this.overview?16:0,right:this.overview?16:0})
  }
}
