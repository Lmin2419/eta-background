import { ToolCapabilityList, ToolLabel } from './ToolCapabilityList';
import { ToolAvailability } from '../../../core/pang/tools/toolCapabilities';
import { TypedText } from '../../../core/eta/typedText';
// Ported from ui/screens/tools/{AgentToolsScreen,WebToolsSettingsScreen}.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { settingText } from '../shell/SettingText';
import { ToolSettings, Endpoint, Backend, toolDefaults, webIssue, WebIssue } from '../../../core/pang/tools/toolSettings';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle } from '../../eta/components/EtaPreferenceStyle';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
struct WebField {
  private typed:TypedText=new TypedText();
  @Prop label:ResourceStr='';
  @Prop secret:boolean=false;
  @Prop value:string='';
  change:(text:string)=>void=()=>{};
  build(){
    Column({space:S.Dp4}){
      Text(this.label).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface')).width('100%')
      TextInput({text:this.typed.show(this.value)}).type(this.secret?InputType.Password:InputType.Normal)
        .onChange((text:string)=>{this.change(this.typed.typed(text));})
    }.padding(S.Dp12).width('100%')
  }
}

@Component
struct WebServiceForm {
  private typed:TypedText=new TypedText();
  @Prop endpoint:Endpoint=toolDefaults().search;
  @Prop search:boolean=true;
  @State advanced:boolean=false;
  onEdit:(e:Endpoint)=>void=()=>{};
  private edited():void{this.onEdit(this.endpoint);}
  @Builder fields(){
    Column(){
      Row({space:S.Dp8}){
        Text($r('app.string.web_tools_http_method')).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
        Select([{value:'POST'},{value:'GET'}]).selected(this.endpoint.method==='GET'?1:0).value(this.endpoint.method)
          .onSelect((n:number)=>{this.endpoint.method=n===0?'POST':'GET';this.edited();})
      }.padding(S.Dp12)
      WebField({label:$r('app.string.web_tools_endpoint_url'),value:this.endpoint.url,change:(v:string)=>{this.endpoint.url=v;this.edited();}})
      WebField({label:$r('app.string.web_tools_api_key_optional'),secret:true,value:this.endpoint.key,change:(v:string)=>{this.endpoint.key=v;this.edited();}})
      EtaSwitchPreference({title:$r('app.string.web_tools_mapping_and_template'),checked:this.advanced,onCheckedChange:(v:boolean)=>{this.advanced=v;}})
      if(this.advanced){
        if(this.endpoint.method==='POST'){
          WebField({label:$r('app.string.web_tools_body_template'),value:this.endpoint.body,change:(v:string)=>{this.endpoint.body=v;this.edited();}})
        }
        WebField({label:this.search?$r('app.string.web_tools_results_path'):$r('app.string.web_tools_content_field'),value:this.endpoint.path,change:(v:string)=>{this.endpoint.path=v;this.edited();}})
        WebField({label:$r('app.string.web_tools_title_field'),value:this.endpoint.title,change:(v:string)=>{this.endpoint.title=v;this.edited();}})
        if(this.search){
          WebField({label:$r('app.string.web_tools_url_field'),value:this.endpoint.link,change:(v:string)=>{this.endpoint.link=v;this.edited();}})
          WebField({label:$r('app.string.web_tools_snippet_field'),value:this.endpoint.snippet,change:(v:string)=>{this.endpoint.snippet=v;this.edited();}})
        }
        TextArea({placeholder:$r('app.string.web_tools_custom_headers'),text:this.typed.show(this.endpoint.headers)})
          .onChange((v:string)=>{this.endpoint.headers=this.typed.typed(v);this.edited();})
      }
    }
  }
  build(){
    Column(){
      EtaPreferenceGroupTitle({title:this.search?$r('app.string.web_tools_group_custom_search'):$r('app.string.web_tools_group_custom_fetch')})
      EtaPreferenceGroup({content:()=>{this.fields();}})
    }
  }
}

@Component
export struct ToolPreferences {
  controller:FoundationController|undefined=undefined;
  @Prop web:boolean=false;
  @State config:ToolSettings=toolDefaults();
  @State saving:boolean=false;
  @State feedback:number=0;
  @State private lost:boolean=false;
  @State private loadFailed:boolean=false;
  @State private loading:boolean=false;
  @State private issue:WebIssue='save';
  private revision:number=0;
  private viewId:number=0;
  private feedbackTimer:number=-1;
  private option(name:string,title:Resource,summary:Resource,icon:Resource):ToolLabel{
    return {name,title,summary,icon};
  }
  private options():ToolLabel[]{
    return [
      this.option('web_search',$r('app.string.tool_web_search'),
        $r('app.string.pang_tool_desc_web_search'),$r('app.media.ic_rounded_search')),
      this.option('web_fetch',$r('app.string.tool_fetch_url'),
        $r('app.string.pang_tool_desc_web_fetch'),$r('app.media.ic_rounded_language')),
      this.option('browser_use',$r('app.string.tool_ui_agent_browser_a66bd5'),
        $r('app.string.pang_tool_desc_browser_use'),$r('app.media.ic_rounded_web_asset')),
      this.option('time_now',$r('app.string.pang_tool_local_time'),
        $r('app.string.pang_tool_desc_time_now'),$r('app.media.ic_rounded_schedule')),
      this.option('system_status',$r('app.string.tool_device_status'),
        $r('app.string.pang_tool_desc_system_status'),$r('app.media.ic_rounded_info')),
      this.option('calendar_draft',$r('app.string.tool_ui_calendar_events_970349'),
        $r('app.string.pang_tool_desc_calendar_draft'),$r('app.media.ic_rounded_calendar_month')),
      this.option('set_reminder',$r('app.string.port_reminder_create'),
        $r('app.string.pang_tool_desc_set_reminder'),$r('app.media.ic_rounded_alarm')),
      this.option('list_reminders',$r('app.string.port_reminder_list'),
        $r('app.string.pang_tool_desc_list_reminders'),$r('app.media.ic_rounded_checklist')),
      this.option('cancel_reminder',$r('app.string.port_reminder_cancel'),
        $r('app.string.pang_tool_desc_cancel_reminder'),$r('app.media.ic_rounded_notifications')),
      this.option('generate_image',$r('app.string.tool_generate_image'),
        $r('app.string.tool_generate_image_description'),$r('app.media.ic_rounded_image')),
      this.option('memory_get',$r('app.string.tool_ui_read_memory_979135'),
        $r('app.string.tool_ui_paged_to_read_or_retrieve_long_term_memory_in_me_88afc4'),$r('app.media.ic_rounded_menu_book')),
      this.option('memory_write',$r('app.string.tool_ui_organize_memory_2b08eb'),
        $r('app.string.tool_ui_partially_update_append_or_clear_long_term_memor_c1bab6'),$r('app.media.ic_rounded_edit_note')),
      this.option('character_memory_get',$r('app.string.ui_misc_tool_character_memory_get'),
        $r('app.string.ui_misc_tool_character_memory_get_desc'),$r('app.media.ic_rounded_notes')),
      this.option('character_memory_write',$r('app.string.ui_misc_tool_character_memory_write'),
        $r('app.string.ui_misc_tool_character_memory_write_desc'),$r('app.media.ic_rounded_edit_note')),
      this.option('file_list',$r('app.string.tool_list_directory'),
        $r('app.string.tool_ui_list_directory_contents_feff30'),$r('app.media.ic_rounded_folder_open')),
      this.option('file_read',$r('app.string.tool_read_file'),
        $r('app.string.pang_tool_desc_file_read'),$r('app.media.ic_rounded_insert_drive_file')),
      this.option('file_write',$r('app.string.tool_write_file'),
        $r('app.string.pang_tool_desc_file_write'),$r('app.media.ic_rounded_edit_note')),
      this.option('file_edit',$r('app.string.tool_edit_file'),
        $r('app.string.pang_tool_desc_file_edit'),$r('app.media.ic_rounded_edit')),
      this.option('file_search',$r('app.string.tool_grep_files'),
        $r('app.string.pang_tool_desc_file_search'),$r('app.media.ic_rounded_manage_search')),
      this.option('file_delete',$r('app.string.action_delete'),
        $r('app.string.pang_tool_desc_file_delete'),$r('app.media.ic_rounded_delete_outline')),
    ];
  }
  private capabilities():ToolAvailability{
    const ports=this.controller?.ports;
    return {reminders:!!ports?.reminders,images:!!ports?.images,workspace:!!ports?.workspace,
      memory:!!ports?.memory&&!!ports?.approveMemory,roles:!!ports?.localRoles};
  }
  aboutToDisappear():void{this.viewId++;clearTimeout(this.feedbackTimer);}
  aboutToAppear():void{void this.restore();}
  private async restore():Promise<void>{
    const view=++this.viewId;
    const repo=this.controller?.ports.toolSettings;
    if(!repo){this.loadFailed=true;return;}
    if(repo.loadFailed||repo.credentialsLost){
      this.loading=true;
      try{await repo.load();}
      catch(_){this.controller?.log('app','tools.settings.reload','');}
      if(view!==this.viewId)return;
      this.loading=false;
    }
    this.loadFailed=repo.loadFailed;
    this.lost=repo.credentialsLost;
    this.config=repo.snapshot();this.feedback=0;
  }
  private edited():void{this.revision++;this.feedback=0;}
  private issueKey():string{
    switch(this.issue){
      case 'deepKey':return 'ui_misc_web_deepseek_key_required';
      case 'deepUrl':return 'ui_misc_web_deepseek_url_invalid';
      case 'searchRequired':return 'ui_misc_web_custom_search_url_required';
      case 'searchUrl':return 'ui_misc_web_custom_search_url_invalid';
      case 'searchHeaders':return 'ui_misc_web_custom_search_headers_invalid';
      case 'fetchRequired':return 'ui_misc_web_custom_fetch_url_required';
      case 'fetchUrl':return 'ui_misc_web_custom_fetch_url_invalid';
      case 'fetchHeaders':return 'ui_misc_web_custom_fetch_headers_invalid';
      case 'body':return 'pang_web_invalid_body';
      default:return 'speech_save_retry';
    }
  }
  private message():ResourceStr{
    if(this.feedback>0)return this.feedback===2?$r('app.string.speech_saved_with_pending'):$r('app.string.speech_saved');
    const format=settingText(this.getUIContext(),'speech_save_failed');
    const reason=settingText(this.getUIContext(),this.issueKey());
    return format&&reason?format.replace('%1$s',()=>reason):$r('app.string.speech_save_retry');
  }
  private async save():Promise<void>{
    const repo=this.controller?.ports.toolSettings;
    if(!repo||this.saving||this.loading||this.loadFailed)return;
    const pending=this.revision,view=this.viewId;
    clearTimeout(this.feedbackTimer);this.feedback=0;this.saving=true;
    try{
      await repo.save(this.config);
      this.controller?.changed();
      if(view===this.viewId){this.lost=false;this.feedback=pending===this.revision?1:2;}
    }catch(error){
      if(view!==this.viewId)return;
      this.issue=webIssue(error as Error);
      this.controller?.log('app','tools.settings.save.'+this.issue,'');
      this.feedback=-1;
      if(!this.web)this.config=repo.snapshot();
    }finally{
      if(view===this.viewId){
        this.saving=false;
        if(this.feedback>0)this.feedbackTimer=setTimeout(()=>{this.feedback=0;},3000);
      }
    }
  }
  private switchTool(name:string,on:boolean):void{
    if(this.saving||this.lost)return;
    const disabled=this.config.disabled.filter(n=>n!==name);
    if(!on)disabled.push(name);
    this.config.disabled=disabled;void this.save();
  }
  private indexOfBackend(b:Backend):number{return b==='builtin'?0:b==='deepseek'?1:2;}
  private backend(index:number):Backend{return index===0?'builtin':index===1?'deepseek':'custom';}
  private label(b:Backend):Resource{
    return b==='builtin'?$r('app.string.web_tools_backend_builtin'):b==='deepseek'?$r('app.string.web_tools_backend_deepseek'):$r('app.string.web_tools_backend_custom');
  }
  @Builder private service(search:boolean){
    Row(){
      Text(search?$r('app.string.web_tools_search_service'):$r('app.string.web_tools_fetch_service'))
        .fontColor($r('app.color.miuix_on_surface')).fontSize(F.Body1).layoutWeight(1)
      Select([{value:this.label('builtin')},{value:this.label('deepseek')},{value:this.label('custom')}])
        .id(search?'web-backend-search':'web-backend-fetch')
        .selected(this.indexOfBackend(search?this.config.search.backend:this.config.fetch.backend))
        .value(this.label(search?this.config.search.backend:this.config.fetch.backend))
        .onSelect((index:number)=>{
          const next:ToolSettings=JSON.parse(JSON.stringify(this.config));
          if(search)next.search.backend=this.backend(index);else next.fetch.backend=this.backend(index);
          this.config=next;this.edited();
        })
    }.width('100%').padding(S.Dp12)
  }
  @Builder private services(){
    Column(){
      this.service(true)
      this.service(false)
    }
  }
  @Builder private deep(){
    Column(){
      WebField({label:$r('app.string.web_tools_endpoint_url'),value:this.config.deepUrl,change:(v:string)=>{this.config.deepUrl=v.trim();this.edited();}})
      WebField({label:$r('app.string.web_tools_api_key_optional'),secret:true,value:this.config.deepKey,change:(v:string)=>{this.config.deepKey=v.trim();this.edited();}})
    }
  }
  @Builder private content(){
    Column(){
      if(this.loading){LoadingProgress().width(32).height(32).margin(16)}
      if(this.loadFailed){
        Text($r('app.string.web_tools_load_failed')).id('web-settings-load-failed')
          .fontColor($r('app.color.miuix_error')).padding(S.Dp16)
      }
      if(this.lost){
        Text($r('app.string.web_tools_credentials_lost')).fontColor($r('app.color.miuix_error')).padding(S.Dp12)
      }
      if(!this.loading&&!this.loadFailed&&this.web){
        EtaPreferenceGroupTitle({title:$r('app.string.web_tools_group_service')})
        EtaPreferenceGroup({content:()=>{this.services();}})
        if(this.config.search.backend==='deepseek'||this.config.fetch.backend==='deepseek'){
          EtaPreferenceGroupTitle({title:$r('app.string.web_tools_backend_deepseek')})
          EtaPreferenceGroup({content:()=>{this.deep();}})
        }
        if(this.config.search.backend==='custom'){
          WebServiceForm({endpoint:this.config.search,search:true,onEdit:(e:Endpoint)=>{this.config.search=e;this.edited();}})
        }
        if(this.config.fetch.backend==='custom'){
          WebServiceForm({endpoint:this.config.fetch,search:false,onEdit:(e:Endpoint)=>{this.config.fetch=e;this.edited();}})
        }
        EtaTextButton({text:$r('app.string.speech_save'),controlId:'web-settings-save',primary:true,isEnabled:!this.saving,onAction:()=>{void this.save();}}).padding(S.Dp16)
      }else if(!this.loading&&!this.loadFailed){
        ToolCapabilityList({labels:this.options(),device:this.capabilities(),disabled:this.config.disabled,lost:this.lost,
          change:(name:string,enabled:boolean)=>{this.switchTool(name,enabled);}})
      }
    }.width('100%').enabled(this.web||!this.saving)
  }
  @Builder private result(){
    if(this.feedback!==0){
      // HitTestMode.None on the parent still allows its descendants to
      // consume touches. A full-height Blank blocked subsequent tool rows.
      Column(){
        Text(this.message())
          .fontColor(this.feedback>0?$r('app.color.miuix_on_surface'):$r('app.color.miuix_error'))
          .fontSize(F.Body2).padding(S.Dp12).borderRadius(S.Dp16)
          .backgroundColor($r('app.color.miuix_surface_container_high')).id('tool-settings-result')
          .hitTestBehavior(HitTestMode.None)
      }.width('100%').height('100%').padding(S.Dp24)
        .justifyContent(FlexAlign.End).hitTestBehavior(HitTestMode.None)
    }
  }
  build(){
    MiuixScaffoldPage({title:this.web?$r('app.string.web_tools_settings_title'):$r('app.string.ui_tool_ability_9f0f80'),
      content:()=>{this.content();},overlayContent:()=>{this.result();},onBack:()=>{this.controller?.back();}})
  }
}
