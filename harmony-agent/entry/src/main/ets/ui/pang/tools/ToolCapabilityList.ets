// Ported from ui/screens/tools/{AgentToolsScreen,ToolCard}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { projectToolSections, ToolAvailability, ToolEntry, ToolGroup, ToolGroupId, ToolSection } from '../../../core/pang/tools/toolCapabilities';
import { EtaComponentSizes as S, EtaControlDefaults as C, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaPreferenceDivider, EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';

class ToolLabel {
  readonly title:Resource;
  readonly summary:Resource;
  readonly icon:Resource;
  constructor(title:Resource,summary:Resource,icon:Resource){
    this.title=title;this.summary=summary;this.icon=icon;
  }
}
function toolLabel(name:string):ToolLabel {
  switch(name){
    case 'web_search': return new ToolLabel($r('app.string.tool_web_search'),
      $r('app.string.pang_tool_desc_web_search'),$r('app.media.ic_rounded_search'));
    case 'web_fetch': return new ToolLabel($r('app.string.tool_fetch_url'),
      $r('app.string.pang_tool_desc_web_fetch'),$r('app.media.ic_rounded_language'));
    case 'browser_use': return new ToolLabel($r('app.string.tool_ui_agent_browser_a66bd5'),
      $r('app.string.pang_tool_desc_browser_use'),$r('app.media.ic_rounded_web_asset'));
    case 'time_now': return new ToolLabel($r('app.string.pang_tool_local_time'),
      $r('app.string.pang_tool_desc_time_now'),$r('app.media.ic_rounded_schedule'));
    case 'system_status': return new ToolLabel($r('app.string.tool_device_status'),
      $r('app.string.pang_tool_desc_system_status'),$r('app.media.ic_rounded_info'));
    case 'calendar_draft': return new ToolLabel($r('app.string.tool_ui_calendar_events_970349'),
      $r('app.string.pang_tool_desc_calendar_draft'),$r('app.media.ic_rounded_calendar_month'));
    case 'set_reminder': return new ToolLabel($r('app.string.port_reminder_create'),
      $r('app.string.pang_tool_desc_set_reminder'),$r('app.media.ic_rounded_alarm'));
    case 'list_reminders': return new ToolLabel($r('app.string.port_reminder_list'),
      $r('app.string.pang_tool_desc_list_reminders'),$r('app.media.ic_rounded_checklist'));
    case 'cancel_reminder': return new ToolLabel($r('app.string.port_reminder_cancel'),
      $r('app.string.pang_tool_desc_cancel_reminder'),$r('app.media.ic_rounded_notifications'));
    case 'generate_image': return new ToolLabel($r('app.string.tool_generate_image'),
      $r('app.string.tool_generate_image_description'),$r('app.media.ic_rounded_image'));
    case 'memory_get': return new ToolLabel($r('app.string.tool_ui_read_memory_979135'),
      $r('app.string.tool_ui_paged_to_read_or_retrieve_long_term_memory_in_me_88afc4'),$r('app.media.ic_rounded_menu_book'));
    case 'memory_write': return new ToolLabel($r('app.string.tool_ui_organize_memory_2b08eb'),
      $r('app.string.tool_ui_partially_update_append_or_clear_long_term_memor_c1bab6'),$r('app.media.ic_rounded_edit_note'));
    case 'character_memory_get': return new ToolLabel($r('app.string.ui_misc_tool_character_memory_get'),
      $r('app.string.ui_misc_tool_character_memory_get_desc'),$r('app.media.ic_rounded_notes'));
    case 'character_memory_write': return new ToolLabel($r('app.string.ui_misc_tool_character_memory_write'),
      $r('app.string.ui_misc_tool_character_memory_write_desc'),$r('app.media.ic_rounded_edit_note'));
    case 'file_list': return new ToolLabel($r('app.string.tool_list_directory'),
      $r('app.string.tool_ui_list_directory_contents_feff30'),$r('app.media.ic_rounded_folder_open'));
    case 'file_read': return new ToolLabel($r('app.string.tool_read_file'),
      $r('app.string.pang_tool_desc_file_read'),$r('app.media.ic_rounded_insert_drive_file'));
    case 'file_write': return new ToolLabel($r('app.string.tool_write_file'),
      $r('app.string.pang_tool_desc_file_write'),$r('app.media.ic_rounded_edit_note'));
    case 'file_edit': return new ToolLabel($r('app.string.tool_edit_file'),
      $r('app.string.pang_tool_desc_file_edit'),$r('app.media.ic_rounded_edit'));
    case 'file_search': return new ToolLabel($r('app.string.tool_grep_files'),
      $r('app.string.pang_tool_desc_file_search'),$r('app.media.ic_rounded_manage_search'));
    case 'file_delete': return new ToolLabel($r('app.string.action_delete'),
      $r('app.string.pang_tool_desc_file_delete'),$r('app.media.ic_rounded_delete_outline'));
    default: throw Error('Missing tool label: '+name);
  }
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
  entry:ToolEntry={name:'web_search',available:true};
  @Prop checked:boolean=false;
  @Prop isEnabled:boolean=true;
  onChange:(enabled:boolean)=>void=()=>{};
  private change(value:boolean):void{
    if(this.isEnabled&&this.checked!==value){
      this.onChange(value);
      EtaHaptics.perform(value?EtaHaptic.ToggleOn:EtaHaptic.ToggleOff);
    }
  }
  @Builder private start(){
    EtaPreferenceIcon({icon:toolLabel(this.entry.name).icon,optical:true,isEnabled:this.isEnabled,
      color:$r('app.color.miuix_on_surface_variant_summary')})
  }
  @Builder private end(){
    Toggle({type:ToggleType.Switch,isOn:this.checked})
      .width(C.SwitchWidth).height(C.SwitchHeight).selectedColor($r('app.color.eta_status_success'))
      .backgroundColor($r('app.color.miuix_secondary_variant')).switchPointColor(Color.White)
      .enabled(this.isEnabled).accessibilityLevel('no')
      .onChange((v:boolean)=>{this.change(v);})
  }
  build(){
    EtaPreferenceRow({controlId:'tool-'+this.entry.name,title:toolLabel(this.entry.name).title,
      summary:this.entry.available?toolLabel(this.entry.name).summary:$r('app.string.pang_tool_desc_not_available'),
      hasLeading:true,startAction:()=>{this.start();},hasActions:true,endActions:()=>{this.end();},
      isEnabled:this.isEnabled,onAction:()=>{this.change(!this.checked);}})
      .accessibilityRole(AccessibilityRoleType.SWITCH).accessibilityChecked(this.checked)
  }
}

@Component
export struct ToolCapabilityList {
  device:ToolAvailability={images:false,reminders:false,memory:false,roles:false,workspace:false};
  @Prop disabled:string[]=[];
  @Prop lost:boolean=false;
  @State private showAll:boolean=false;
  change:(name:string,enabled:boolean)=>void=()=>{};
  // EtaColors.segmentSelection composites textPrimary at 13.5% over surfaceRaised in dark mode.
  @Builder private tab(all:boolean){
    Text(all?$r('app.string.capability_all'):$r('app.string.capability_current_device'))
      .id(all?'tools-all':'tools-device').textAlign(TextAlign.Center).fontSize(F.Body2)
      .fontColor(all===this.showAll?$r('app.color.miuix_on_background'):$r('app.color.miuix_on_surface_variant_summary'))
      .backgroundColor(all===this.showAll?$r('app.color.pang_tools_segment_selection'):$r('app.color.eta_transparent'))
      .borderRadius(S.Dp24).layoutWeight(1).constraintSize({minHeight:S.Dp48})
      .padding({top:S.Dp6,bottom:S.Dp6,left:S.Dp4,right:S.Dp4})
      .accessibilityRole(AccessibilityRoleType.BUTTON).accessibilitySelected(all===this.showAll)
      .onClick(()=>{this.showAll=all;})
  }
  @Builder private entries(group:ToolGroup){
    Column(){
      ForEach(group.entries,(entry:ToolEntry,index:number)=>{
        if(index>0){EtaPreferenceDivider()}
        ToolCard({entry,checked:entry.available&&!this.disabled.includes(entry.name)&&
          !(this.lost&&(entry.name==='web_fetch'||entry.name==='web_search')),
          isEnabled:entry.available&&!this.lost,onChange:(v:boolean)=>{this.change(entry.name,v);}})
      },(entry:ToolEntry)=>entry.name)
    }.width('100%')
  }
  build(){
    Column(){
      Column(){
        Row(){
          this.tab(false)
          this.tab(true)
        }.width('100%').padding(S.Dp3).borderRadius(S.Dp28)
          .backgroundColor($r('app.color.pang_control_fill'))
      }.width('100%').padding({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp12})
      ForEach(projectToolSections(this.device,this.showAll),(section:ToolSection)=>{
        Column(){
          Text(){
            Span(section.general?$r('app.string.settings_general'):$r('app.string.desktop_advanced'))
            Span('  ·  '+section.count)
          }.width('100%').fontSize(F.Title3).fontWeight(FontWeight.Medium)
            .fontColor($r('app.color.miuix_on_background')).padding({left:S.Dp16,right:S.Dp16,top:S.Dp10,bottom:S.Dp10})
            .id(section.general?'tools-general-count':'tools-advanced-count')
          ForEach(section.groups,(group:ToolGroup)=>{
            EtaPreferenceGroupTitle({title:groupTitle(group.id)})
            EtaPreferenceGroup({content:()=>{this.entries(group);}})
          },(group:ToolGroup)=>group.id)
        }.width('100%')
      },(section:ToolSection)=>String(section.general)+'-'+section.count)
    }.width('100%')
  }
}
