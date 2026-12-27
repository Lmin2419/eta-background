import { TypedText } from '../../../core/eta/typedText';
// Ported from ui/screens/tools/{AgentToolsScreen,WebToolsSettingsScreen}.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { ToolSettings, Endpoint, Backend, toolDefaults } from '../../../core/pang/tools/toolSettings';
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
  private labelText(label:Resource,arg:string=''):string{
    const manager=this.getUIContext().getHostContext()?.resourceManager;
    if(!manager)return '';
    return arg?manager.getStringSync(label.id,arg):manager.getStringSync(label.id);
  }
  controller:FoundationController|undefined=undefined;
  @Prop web:boolean=false;
  @State config:ToolSettings=toolDefaults();
  @State saving:boolean=false;
  @State feedback:number=0;
  @State private lost:boolean=false;
  aboutToAppear():void{this.lost=!!this.controller?.ports.toolSettings?.credentialsLost;this.config=this.controller?.ports.toolSettings?.snapshot()||toolDefaults();}
  private async save():Promise<void>{
    const repo=this.controller?.ports.toolSettings;
    if(!repo||this.saving)return;
    this.feedback=0;this.saving=true;
    try{await repo.save(this.config);this.lost=false;this.feedback=1;}
    catch(_){this.feedback=-1;if(!this.web)this.config=repo.snapshot();}
    finally{this.saving=false;}
  }
  private switchTool(name:string,on:boolean):void{
    const disabled=this.config.disabled.filter(n=>n!==name);
    if(!on)disabled.push(name);
    this.config.disabled=disabled;void this.save();
  }
  @Builder private option(name:string,title:ResourceStr){
    EtaSwitchPreference({controlId:'tool-'+name,title,summary:name,checked:!this.config.disabled.includes(name),isEnabled:!this.saving&&!this.lost,
      onCheckedChange:(v:boolean)=>{this.switchTool(name,v);}})
  }
  @Builder private general(){
    Column(){
      this.option('web_search',$r('app.string.tool_web_search'))
      this.option('web_fetch',$r('app.string.tool_ui_read_web_pages_4f0bb9'))
    }
  }
  @Builder private system(){
    Column(){
      this.option('system_status',$r('app.string.tool_device_status'))
      this.option('calendar_draft',$r('app.string.tool_ui_calendar_events_970349'))
      this.option('set_reminder',this.labelText($r('app.string.port_reminder_create')))
      this.option('list_reminders',this.labelText($r('app.string.port_reminder_list')))
      this.option('cancel_reminder',this.labelText($r('app.string.port_reminder_cancel')))
      this.option('time_now',$r('app.string.time_now'))
    }
  }
  @Builder private memoryOptions(){
    Column(){
      this.option('memory_get',$r('app.string.tool_ui_read_memory_979135'))
      this.option('memory_write',$r('app.string.tool_ui_organize_memory_2b08eb'))
      this.option('character_memory_get',$r('app.string.ui_misc_tool_character_memory_get'))
      this.option('character_memory_write',$r('app.string.ui_misc_tool_character_memory_write'))
    }
  }
  @Builder private files(){
    Column(){
      this.option('file_list',$r('app.string.tool_list_directory'))
      this.option('file_read',$r('app.string.tool_read_file'))
      this.option('file_write',$r('app.string.tool_write_file'))
      this.option('file_edit',$r('app.string.tool_edit_file'))
      this.option('file_search',$r('app.string.tool_grep_files'))
      this.option('file_delete',$r('app.string.action_delete'))
    }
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
        .selected(this.indexOfBackend(search?this.config.search.backend:this.config.fetch.backend))
        .value(this.label(search?this.config.search.backend:this.config.fetch.backend))
        .onSelect((index:number)=>{
          const next:ToolSettings=JSON.parse(JSON.stringify(this.config));
          if(search)next.search.backend=this.backend(index);else next.fetch.backend=this.backend(index);
          this.config=next;this.feedback=0;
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
      WebField({label:$r('app.string.web_tools_endpoint_url'),value:this.config.deepUrl,change:(v:string)=>{this.config.deepUrl=v;this.feedback=0;}})
      WebField({label:$r('app.string.web_tools_api_key_optional'),secret:true,value:this.config.deepKey,change:(v:string)=>{this.config.deepKey=v;this.feedback=0;}})
    }
  }
  @Builder private content(){
    Column(){
      if(this.lost){
        Text($r('app.string.web_tools_credentials_lost')).fontColor($r('app.color.miuix_error')).padding(S.Dp12)
      }
      if(this.feedback!==0){
        Text(this.feedback>0?$r('app.string.speech_saved'):$r('app.string.speech_save_failed'))
          .fontColor($r('app.color.miuix_on_surface')).fontSize(F.Body2).padding(S.Dp12).id('tool-settings-result')
      }
      if(this.web){
        EtaPreferenceGroupTitle({title:$r('app.string.web_tools_group_service')})
        EtaPreferenceGroup({content:()=>{this.services();}})
        if(this.config.search.backend==='deepseek'||this.config.fetch.backend==='deepseek'){
          EtaPreferenceGroupTitle({title:$r('app.string.web_tools_backend_deepseek')})
          EtaPreferenceGroup({content:()=>{this.deep();}})
        }
        if(this.config.search.backend==='custom'){
          WebServiceForm({endpoint:this.config.search,search:true,onEdit:(e:Endpoint)=>{this.config.search=e;this.feedback=0;}})
        }
        if(this.config.fetch.backend==='custom'){
          WebServiceForm({endpoint:this.config.fetch,search:false,onEdit:(e:Endpoint)=>{this.config.fetch=e;this.feedback=0;}})
        }
        EtaTextButton({text:$r('app.string.speech_save'),controlId:'web-settings-save',primary:true,isEnabled:!this.saving,onAction:()=>{void this.save();}}).padding(S.Dp16)
      }else{
        EtaPreferenceGroupTitle({title:$r('app.string.settings_sec_web')})
        EtaPreferenceGroup({content:()=>{this.general();}})
        EtaPreferenceGroupTitle({title:$r('app.string.settings_sec_system')})
        EtaPreferenceGroup({content:()=>{this.system();}})
        if(this.controller?.ports.memory&&this.controller?.ports.approveMemory){
          EtaPreferenceGroupTitle({title:$r('app.string.state_memory_b55ff5')})
          EtaPreferenceGroup({content:()=>{this.memoryOptions();}})
        }
        EtaPreferenceGroupTitle({title:$r('app.string.settings_sec_files')})
        EtaPreferenceGroup({content:()=>{this.files();}})
      }
    }.width('100%').enabled(!this.saving)
  }
  build(){
    MiuixScaffoldPage({title:this.web?$r('app.string.web_tools_settings_title'):$r('app.string.ui_tool_ability_9f0f80'),
      content:()=>{this.content();},onBack:()=>{this.controller?.back();}})
  }
}
