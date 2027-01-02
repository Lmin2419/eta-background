// Ported from ui/screens/tools/{AgentToolsScreen,ToolCard}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { projectToolSections, ToolAvailability, ToolEntry, ToolGroup, ToolGroupId, ToolSection, ToolAccess, ToolDestination, ToolNotice, toolDestination, sharedToolRequirement } from '../../../core/pang/tools/toolCapabilities';
import { EtaComponentSizes as S, EtaControlDefaults as C, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaPreferenceDivider, EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { settingText } from '../shell/SettingText';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';

export interface ToolLabel {
  name:string;
  title:Resource;
  summary:Resource;
  icon:Resource;
}
function groupTitle(id:ToolGroupId):Resource{
  switch(id){
    case 'web': return $r('app.string.state_web_browsing_e56105');
    case 'app': return $r('app.string.state_applications_and_systems_9624e6');
    case 'device_direct': return $r('app.string.state_direct_access_to_equipment_eda92c');
    case 'file_vision': return $r('app.string.state_document_vision_6a65a7');
    case 'memory': return $r('app.string.state_memory_b55ff5');
    case 'terminal': return $r('app.string.state_terminal_and_files_ae7c54');
  }
}

@Component
struct ToolCard {
  label:ToolLabel={name:'web_search',title:$r('app.string.tool_web_search'),summary:$r('app.string.pang_tool_desc_web_search'),icon:$r('app.media.ic_rounded_search')};
  entry:ToolEntry={name:'web_search',available:true};
  @Prop checked:boolean=false;
  @Prop isEnabled:boolean=true;
  @Prop destination:ToolDestination|undefined=undefined;
  @Prop covered:boolean=false;
  open:(destination:ToolDestination)=>void=()=>{};
  onChange:(enabled:boolean)=>void=()=>{};
  private actionLabel():Resource{
    switch(this.destination){
      case 'WebToolsSettings':return $r('app.string.web_tools_configure_action');
      case 'ImageGenSettings':return $r('app.string.image_gen_configure_action');
      case 'Browser':return $r('app.string.action_open_browser');
      default:return $r('app.string.tools_manage_permissions');
    }
  }
  @Builder private title(){
    Text(this.label.title).width('100%').fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp')
      .fontWeight(FontWeight.Medium).fontColor(this.isEnabled?$r('app.color.miuix_on_background'):$r('app.color.miuix_disabled_on_secondary_variant'))
      .accessibilityLevel(this.destination?'yes':'no')
      .onClick(()=>{if(this.destination&&this.isEnabled)this.open(this.destination);})
    Text(this.entry.available?this.label.summary:$r('app.string.pang_tool_desc_not_available'))
      .width('100%').fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').padding({top:S.Dp2})
      .fontColor(this.isEnabled?$r('app.color.miuix_on_surface_variant_summary'):$r('app.color.miuix_disabled_on_secondary_variant'))
  }
  @Builder private action(){
    if(this.destination==='Permissions'){
      Text($r('app.string.scheduled_health_notification_title')).width('100%').fontSize(T.Footnote).padding({left:S.Dp40})
        .fontColor($r('app.color.pang_tool_attention_text'))
    }
    Text(this.actionLabel()).width('100%').fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
      .padding({left:S.Dp40})
      .fontColor($r('app.color.miuix_primary')).id('tool-action-'+this.entry.name)
      .accessibilityRole(AccessibilityRoleType.BUTTON)
      .onClick(()=>{if(this.destination&&this.isEnabled)this.open(this.destination);})
  }
  private change(value:boolean):void{
    if(this.isEnabled&&this.checked!==value){
      this.onChange(value);
      EtaHaptics.perform(value?EtaHaptic.ToggleOn:EtaHaptic.ToggleOff);
    }
  }
  @Builder private start(){
    EtaPreferenceIcon({icon:this.label.icon,optical:true,isEnabled:this.isEnabled&&!this.covered,
      color:$r('app.color.miuix_on_surface_variant_summary')})
  }
  @Builder private end(){
    Toggle({type:ToggleType.Switch,isOn:this.checked})
      .width(C.SwitchWidth).height(C.SwitchHeight).selectedColor($r('app.color.eta_status_success'))
      .responseRegion({x:(C.SwitchWidth-S.Dp48)/2,y:(C.SwitchHeight-S.Dp48)/2,width:S.Dp48,height:S.Dp48})
      .backgroundColor($r('app.color.miuix_secondary_variant')).borderRadius(C.SwitchHeight/2)
      .switchPointColor(Color.White)
      .enabled(this.isEnabled).accessibilityLevel('yes').accessibilityText(this.label.title)
      .accessibilityRole(AccessibilityRoleType.SWITCH).accessibilityChecked(this.checked)
      .id('tool-switch-'+this.entry.name)
      .onChange((v:boolean)=>{this.change(v);})
  }
  build(){
    EtaPreferenceRow({controlId:'tool-'+this.entry.name,title:this.label.title,
      hasCustomTitle:true,titleAction:()=>{this.title();},
      hasBottom:!!this.destination&&!this.covered,bottomAction:()=>{this.action();},
      hasLeading:true,startAction:()=>{this.start();},hasActions:true,endActions:()=>{this.end();},
      isEnabled:this.isEnabled,onAction:()=>{if(this.destination&&this.isEnabled)this.open(this.destination);}})
      .accessibilityGroup(false).accessibilityLevel('no')
  }
}

@Component
export struct ToolCapabilityList {
  labels:ToolLabel[]=[];
  private lookup(name:string):ToolLabel{
    const label=this.labels.find((item:ToolLabel)=>item.name===name);
    if(!label)throw Error('Missing tool label: '+name);
    return label;
  }
  device:ToolAvailability={images:false,reminders:false,memory:false,roles:false,workspace:false};
  @Prop disabled:string[]=[];
  @Prop access:ToolAccess={browser:true,notifications:true};
  open:(destination:ToolDestination)=>void=()=>{};
  @Prop lost:boolean=false;
  @State private showAll:boolean=false;
  @State private stacked:boolean=false;
  @State private dragging:number=-1;
  private trackWidth:number=0;
  private fitTabs(width:number):void{
    if(width<=0)return;
    this.trackWidth=width;
    const ui=this.getUIContext();
    const labels=['capability_current_device','capability_all'];
    let widest=0;
    for(const key of labels){
      const size=ui.getMeasureUtils().measureTextSize({textContent:settingText(ui,key),fontSize:T.Subhead+'fp',fontWeight:FontWeight.Medium});
      widest=Math.max(widest,ui.px2vp(Number(size.width)));
    }
    this.stacked=(widest+16)*2>width-6;
  }
  private follow(event:GestureEvent):void{
    if(this.stacked||!event.fingerList.length||this.trackWidth<=0)return;
    this.dragging=event.fingerList[0].localX>=this.trackWidth/2?1:0;
  }
  private selected(all:boolean):boolean{return this.dragging<0?this.showAll===all:this.dragging===Number(all);}
  change:(name:string,enabled:boolean)=>void=()=>{};
  // EtaColors.segmentSelection composites textPrimary at 13.5% over surfaceRaised in dark mode.
  @Builder private tab(all:boolean){
    Text(all?$r('app.string.capability_all'):$r('app.string.capability_current_device'))
      .id(all?'tools-all':'tools-device').textAlign(TextAlign.Center).fontSize(T.Subhead).fontWeight(FontWeight.Medium)
      .fontColor(this.selected(all)?$r('app.color.miuix_on_background'):$r('app.color.miuix_on_surface_variant_summary'))
      .backgroundColor(this.selected(all)?$r('app.color.pang_tools_segment_selection'):$r('app.color.eta_transparent'))
      .borderRadius(S.Dp24).width(this.stacked?'100%':'50%').constraintSize({minHeight:S.Dp38})
      .padding({top:S.Dp5,bottom:S.Dp5,left:S.Dp8,right:S.Dp8})
      .accessibilityRole(AccessibilityRoleType.BUTTON).accessibilitySelected(all===this.showAll)
      .onClick(()=>{this.showAll=all;})
  }
  @Builder private info(){
    Image($r('app.media.ic_rounded_info')).width(22).height(22)
      .fillColor($r('app.color.pang_tool_attention_text')).accessibilityLevel('no')
  }
  @Builder private noticeTitle(notice:ToolNotice){
    Text(notice.destination==='Tools'?$r('app.string.ui_enable_web_browsing_tools_8b6b03'):$r('app.string.scheduled_health_notification_title'))
      .fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp').fontWeight(FontWeight.Medium).width('100%').fontColor($r('app.color.pang_tool_attention_text'))
    Text($r('app.string.tools_shared_requirement',notice.count)).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').padding({top:S.Dp2}).width('100%')
      .fontColor($r('app.color.miuix_on_surface_variant_summary'))
  }
  @Builder private arrow(){
    Image($r('app.media.ic_miuix_basic_arrow_right')).width(S.Dp8).height(S.Dp14)
      .fillColor($r('app.color.eta_preference_arrow')).matchTextDirection(true).accessibilityLevel('no')
  }
  @Builder private groupNotice(notice:ToolNotice){
    EtaPreferenceRow({controlId:'tools-shared-'+notice.destination,
      hasCustomTitle:true,titleAction:()=>{this.noticeTitle(notice);},
      hasLeading:true,startAction:()=>{this.info();},hasActions:true,endActions:()=>{this.arrow();},
      onAction:()=>{this.open(notice.destination);}})
  }
  @Builder private entries(group:ToolGroup,notice:ToolNotice|undefined){
    Column(){
      if(notice){this.groupNotice(notice)}
      ForEach(group.entries,(entry:ToolEntry,index:number)=>{
        if(index>0||notice){EtaPreferenceDivider()}
        ToolCard({entry,label:this.lookup(entry.name),destination:toolDestination(entry,this.access),
          covered:!!notice&&notice.destination===toolDestination(entry,this.access),
          open:(destination:ToolDestination)=>{this.open(destination);},checked:entry.available&&!this.disabled.includes(entry.name)&&
          !(this.lost&&(entry.name==='web_fetch'||entry.name==='web_search')),
          isEnabled:entry.available&&!this.lost,onChange:(v:boolean)=>{this.change(entry.name,v);}})
      },(entry:ToolEntry)=>entry.name)
    }.width('100%')
  }
  build(){
    Column(){
      Column(){
        Flex({direction:this.stacked?FlexDirection.Column:FlexDirection.Row}){
          this.tab(false)
          this.tab(true)
        }.width('100%').padding(S.Dp3).borderRadius(S.Dp28)
          .backgroundColor($r('app.color.pang_control_fill'))
          .onAreaChange((_old,area)=>{this.fitTabs(Number(area.width));})
          .gesture(PanGesture({direction:PanDirection.Horizontal,distance:4})
            .onActionStart((e:GestureEvent)=>{this.follow(e);})
            .onActionUpdate((e:GestureEvent)=>{this.follow(e);})
            .onActionEnd(()=>{if(this.dragging>=0)this.showAll=this.dragging===1;this.dragging=-1;})
            .onActionCancel(()=>{this.dragging=-1;}))
      }.width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp12})
      ForEach(projectToolSections(this.device,this.showAll),(section:ToolSection)=>{
        Column(){
          Text(){
            Span(section.general?$r('app.string.settings_general'):$r('app.string.desktop_advanced'))
            Span('  ·  '+section.count)
          }.width('100%').fontSize(F.Title3).lineHeight('30fp').fontWeight(FontWeight.Medium)
            .fontColor($r('app.color.miuix_on_background')).padding({left:S.Dp16,right:S.Dp16,top:S.Dp10,bottom:S.Dp10})
            .id(section.general?'tools-general-count':'tools-advanced-count')
          ForEach(section.groups,(group:ToolGroup)=>{
            EtaPreferenceGroupTitle({title:groupTitle(group.id)})
            EtaPreferenceGroup({content:()=>{this.entries(group,sharedToolRequirement(group,this.access));}})
          },(group:ToolGroup)=>group.id)
        }.width('100%')
      },(section:ToolSection)=>String(section.general)+'-'+section.count)
    }.width('100%')
  }
}
