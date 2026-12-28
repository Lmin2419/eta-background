// Ported from ui/screens/mcp/McpServer{Host,Calls}Screen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { pasteboard } from '@kit.BasicServicesKit';
import { LocalCall } from '../../../core/pang/tools/localMcp';
import { FoundationController } from '../../../core/foundation/controller';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroupTitle } from '../../eta/components/EtaPreferenceStyle';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
@Component
export struct McpHostSettings {
  controller:FoundationController|undefined=undefined;
  showCalls:boolean=false;
  @State private listening:boolean=false;
  @State private hostEnabled:boolean=false;
  @State private portText:string='8790';
  @State private calls:LocalCall[]=[];
  @State private busy:boolean=false;
  @State private notice:ResourceStr='';
  @State private availableTools:string='';
  aboutToAppear():void{
    const host=this.controller?.ports.localMcp;
    if(!host)return;
    this.availableTools=host.toolNames().join(' · ');
    this.hostEnabled=host.settings().enabled;
    this.listening=host.active();
    this.portText=String(host.settings().port);
    this.calls=host.calls();
    if(this.hostEnabled&&!this.listening)this.notice=$r('app.string.mcp_host_status_bind_failed');
  }
  private async change(enabled:boolean,rotate:boolean=false):Promise<void>{
    const host=this.controller?.ports.localMcp;
    if(!host||this.busy)return;
    const port=Number(this.portText);
    if(!Number.isInteger(port)||port<1024||port>65535){this.notice=$r('app.string.mcp_host_port_invalid');return;}
    this.busy=true;this.notice='';
    try{await host.configure(enabled,port,rotate);this.notice=$r('app.string.speech_saved');}
    catch(_){this.notice=$r('app.string.mcp_host_status_bind_failed');}
    finally{this.listening=host.active();this.hostEnabled=host.settings().enabled;this.busy=false;}
  }
  private async copyConfig():Promise<void>{
    const host=this.controller?.ports.localMcp;
    if(!host?.active())return;
    try{
      const data=pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN,host.clientConfig());
      const options=data.getProperty();options.shareOption=pasteboard.ShareOption.LOCALDEVICE;data.setProperty(options);
      await pasteboard.getSystemPasteboard().setData(data);
      this.notice=$r('app.string.mcp_host_copied');
    }catch(_){this.notice=$r('app.string.speech_save_failed');}
  }
  @Builder private log(){
    if(!this.calls.length){Text($r('app.string.mcp_host_calls_empty')).id('local-mcp-empty').fontColor($r('app.color.pang_text_secondary'))}
    ForEach(this.calls,(item:LocalCall)=>{
      Text(new Date(item.time).toLocaleString()+'  '+item.name+(item.ok?'  ✓':'  ×')).fontSize(F.Body2)
        .width('100%').fontColor($r('app.color.pang_text_primary')).padding(S.Dp12)
    },(item:LocalCall,i:number)=>String(item.time)+'-'+i)
  }
  @Builder private prefs(){
    EtaSwitchPreference({title:$r('app.string.mcp_host_enable'),checked:this.hostEnabled,isEnabled:!this.busy&&!!this.controller?.ports.localMcp,
      controlId:'local-mcp-enable',onCheckedChange:(v:boolean)=>{void this.change(v);}})
    if(this.notice!==''){Text(this.notice).id('local-mcp-feedback').fontColor($r('app.color.pang_text_primary'))}
    if(this.listening){Text($r('app.string.mcp_host_status_running')).id('local-mcp-running').fontColor($r('app.color.pang_text_primary'))}
    EtaPreferenceGroupTitle({title:$r('app.string.mcp_host_group_connection')})
    Row(){
      Text($r('app.string.mcp_host_port')).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      TextInput({text:this.portText}).type(InputType.Number).maxLength(5).enabled(!this.hostEnabled&&!this.busy)
        .width('44%').id('local-mcp-port').onChange((s:string)=>{this.portText=s;})
    }.width('100%').padding(S.Dp12)
    Text('http://127.0.0.1:'+this.portText+'/mcp').fontColor($r('app.color.pang_text_secondary')).fontSize(F.Body2)
    if(this.listening){
      EtaTextButton({text:$r('app.string.mcp_host_copy_json'),onAction:()=>{void this.copyConfig();}})
      EtaTextButton({text:$r('app.string.mcp_host_token_regenerate'),onAction:()=>{void this.change(true,true);}})
      Text($r('app.string.mcp_host_token_regenerate_summary')).fontColor($r('app.color.pang_text_secondary')).fontSize(F.Body2)
    }
    EtaPreferenceGroupTitle({title:$r('app.string.mcp_host_group_tiers')})
    Text(this.availableTools||$r('app.string.mcp_no_tools')).fontColor($r('app.color.pang_text_primary')).fontSize(F.Body1)
    Button($r('app.string.mcp_host_calls')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48}).id('local-mcp-calls').margin(S.Dp12).onClick(()=>{this.controller?.openLinePage('McpServerCalls');})
  }
  @Builder private content(){
    if(this.showCalls){this.log()}else{this.prefs()}
  }
  build(){
    MiuixScaffoldPage({title:this.showCalls?$r('app.string.mcp_host_calls'):$r('app.string.mcp_host_title'),
      onBack:()=>{this.controller?.back();},content:()=>{this.content();}})
  }
}
