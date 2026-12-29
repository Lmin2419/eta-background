// Ported from ui/screens/mcp/McpServer{Host,Calls}Screen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { pasteboard } from '@kit.BasicServicesKit';
import { LocalCall,ClientFormat } from '../../../core/pang/tools/localMcp';
import { FoundationController } from '../../../core/foundation/controller';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroup,EtaPreferenceGroupTitle,EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaDialogContent } from '../../eta/components/EtaDialogs';

interface HostAction {title:ResourceStr;summary?:ResourceStr;controlId:string;isEnabled?:boolean;onAction:()=>void;}

@CustomDialog
struct RotateMcpTokenDialog {
  controller?:CustomDialogController;
  confirm:()=>void=()=>{};
  @Builder private actions(){
    Column({space:S.Dp8}){
      EtaTextButton({text:$r('app.string.mcp_host_token_regenerate'),controlId:'local-mcp-confirm',destructive:true,fill:true,
        onAction:()=>{this.controller?.close();this.confirm();}})
      EtaTextButton({text:$r('app.string.action_cancel'),controlId:'local-mcp-cancel',fill:true,onAction:():void=>{this.controller?.close();}})
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:$r('app.string.mcp_host_token_regenerate'),summary:$r('app.string.mcp_host_token_regenerate_summary'),
      content:()=>{this.actions();}}).margin(S.Dp16)
  }
}

@CustomDialog
struct LocalHostChoice {
  controller?:CustomDialogController;
  tier:boolean=false;
  headline:ResourceStr='';
  messageText:ResourceStr='';
  accept:()=>void=()=>{};
  copyValue:(format:ClientFormat)=>void=()=>{};
  private choose(value:ClientFormat):void{this.controller?.close();this.copyValue(value);}
  @Builder private actions(){
    Column({space:8}){
      if(this.tier){
        EtaTextButton({text:$r('app.string.mcp_host_enable_action'),primary:true,fill:true,controlId:'local-tier-confirm',
          onAction:()=>{this.controller?.close();this.accept();}})
      }else{
        EtaTextButton({text:$r('app.string.mcp_host_copy_claude_code'),fill:true,controlId:'local-client-command',onAction:()=>this.choose('command')})
        EtaTextButton({text:$r('app.string.mcp_host_copy_json'),fill:true,controlId:'local-client-json',onAction:()=>this.choose('json')})
        EtaTextButton({text:$r('app.string.mcp_host_copy_token'),fill:true,controlId:'local-client-token',onAction:()=>this.choose('token')})
        EtaTextButton({text:$r('app.string.mcp_host_token_regenerate'),fill:true,controlId:'local-client-rotate',
          onAction:()=>{this.controller?.close();this.accept();}})
      }
      EtaTextButton({text:$r('app.string.action_cancel'),fill:true,controlId:'local-choice-cancel',onAction:()=>{this.controller?.close();}})
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:this.headline,summary:this.messageText,content:()=>{this.actions()}}).margin(16)
  }
}

@Component
export struct McpHostSettings {
  @Provide('pangSettingsRows49') private useSettingsStyle:boolean=true;
  controller:FoundationController|undefined=undefined;
  showCalls:boolean=false;
  @State private listening:boolean=false;
  @State private hostEnabled:boolean=false;
  @State private portText:string='8790';
  @State private calls:LocalCall[]=[];
  @State private busy:boolean=false;
  @State private notice:ResourceStr='';
  @State private availableTools:string='';
  @State private basic:boolean=true;
  @State private unavailable:boolean=false;
  @State private retries:number=0;
  private visible:boolean=false;
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{this.visible=true;this.refreshSettings();}
  private async retryRead():Promise<void>{
    const host=this.controller?.ports.localMcp;
    if(!host||this.busy)return;
    this.busy=true;
    try{
      await host.retrySettingsRead();
      if(this.visible)this.refreshSettings();
    }catch(_){if(this.visible)this.retries++;}
    finally{this.busy=false;}
  }
  private refreshSettings():void{
    const host=this.controller?.ports.localMcp;
    this.unsubscribe?.();this.unsubscribe=undefined;
    if(!host||host.settingsUnavailable){this.unavailable=true;return;}
    this.unavailable=false;this.retries=0;
    this.availableTools=host.toolNames().join(' · ');this.basic=host.basicEnabled();
    this.hostEnabled=host.settings().enabled;
    this.listening=host.active();
    this.portText=String(host.settings().port);
    this.calls=host.calls();
    if(this.hostEnabled&&!this.listening)this.notice=$r('app.string.mcp_host_inactive');
    this.unsubscribe=host.observeActivity((visible:boolean)=>{
      this.basic=host.basicEnabled();this.availableTools=host.toolNames().join(' · ');
      this.listening=host.active();
      this.hostEnabled=host.settings().enabled;
      this.calls=host.calls();
      if(!visible){
        this.confirmation?.close();
        this.confirmation=undefined;
      }
      if(!this.busy)this.notice=visible&&this.hostEnabled&&!this.listening?$r('app.string.mcp_host_inactive'):'';
    });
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
  private confirmation:CustomDialogController|undefined;
  aboutToDisappear():void{
    this.visible=false;
    this.unsubscribe?.();this.unsubscribe=undefined;
    this.confirmation?.close();this.confirmation=undefined;
  }
  private confirmRotate():void{
    if(!this.listening||this.busy)return;
    this.confirmation=new CustomDialogController({
      builder:RotateMcpTokenDialog({confirm:()=>{
        if(this.controller?.ports.localMcp?.active())void this.change(true,true);
      }}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.confirmation.open();
  }
  private async setTier(value:boolean):Promise<void>{
    const host=this.controller?.ports.localMcp;
    if(!host||this.busy)return;
    this.busy=true;
    try{
      await host.setBasic(value);
      this.basic=host.basicEnabled();this.availableTools=host.toolNames().join(' · ');
      this.notice=$r('app.string.speech_saved');
    }catch(_){this.notice=$r('app.string.speech_save_failed');}
    finally{this.busy=false;}
  }
  private showOptions(tier:boolean):void{
    if(this.busy||!tier&&!this.listening)return;
    this.confirmation=new CustomDialogController({
      builder:LocalHostChoice({tier:tier,
        headline:tier?$r('app.string.mcp_host_tier_enable_title'):$r('app.string.mcp_host_token'),
        messageText:tier?$r('app.string.mcp_host_tier_enable_message'):$r('app.string.mcp_host_token_summary'),
        accept:()=>{if(tier)void this.setTier(true);else this.confirmRotate();},
        copyValue:(kind:ClientFormat)=>{void this.copyConfig(kind);}}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.confirmation.open();
  }
  private async copyConfig(kind:ClientFormat='json'):Promise<void>{
    const host=this.controller?.ports.localMcp;
    if(!host?.active())return;
    try{
      const data=pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN,host.clientConfig(kind));
      const options=data.getProperty();options.shareOption=pasteboard.ShareOption.LOCALDEVICE;data.setProperty(options);
      await pasteboard.getSystemPasteboard().setData(data);
      this.notice=$r('app.string.mcp_host_copied');
    }catch(_){this.notice=$r('app.string.pang_mcp_config_copy_failed');}
  }
  private callClock(item:LocalCall):string{
    const stamp=new Date(item.time);
    return String(stamp.getHours()).padStart(2,'0')+':'+String(stamp.getMinutes()).padStart(2,'0');
  }
  @Builder private log(){
    if(!this.calls.length){
      Column({space:12}){
        Image($r('app.media.ic_rounded_hub')).width(48).height(48).fillColor($r('app.color.pang_text_secondary'))
        Text($r('app.string.mcp_host_calls_empty')).id('local-mcp-empty')
          .fontSize(17).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
        EtaTextButton({text:$r('app.string.mcp_host_title'),controlId:'local-calls-return',onAction:()=>this.controller?.back()})
      }.width('100%').padding(32)
    }else{
      EtaPreferenceGroup({content:()=>{this.logRows()}}).margin({top:8})
    }
  }
  @Builder private logRows(){
    ForEach(this.calls,(item:LocalCall,i:number)=>{
      if(i>0){EtaPreferenceDivider({hasLeading:false})}
      Column({space:2}){
        Text(item.name).fontSize(17).fontColor($r('app.color.pang_text_primary'))
        Text(){
          Span(new Date(item.time).toDateString()===new Date().toDateString()?
            $r('app.string.pang_mcp_call_today'):$r('app.string.pang_mcp_call_yesterday'))
          Span($r('app.string.mcp_host_call_summary',this.callClock(item),item.client||'unknown'))
          Span(item.ok?$r('app.string.mcp_host_call_ok'):(item.code||'ERROR'))
          Span($r('app.string.pang_mcp_call_duration',item.duration??0))
        }.fontSize(13).fontColor($r('app.color.pang_text_secondary')).id('mcp-call-detail-'+i)
      }.width('100%').alignItems(HorizontalAlign.Start).padding({left:16,right:16,top:12,bottom:12})
    },(item:LocalCall,i:number)=>String(i)+JSON.stringify(item))
  }
  @Builder private stateRow(){
    EtaSwitchPreference({title:$r('app.string.mcp_host_enable'),checked:this.hostEnabled,isEnabled:!this.busy&&!!this.controller?.ports.localMcp,
      controlId:'local-mcp-enable',onCheckedChange:(v:boolean)=>{void this.change(v);}})
    Row({space:S.Dp8}){
      if(this.listening){
        Text($r('app.string.mcp_host_status_running')).id('local-mcp-running').fontColor($r('app.color.pang_text_primary')).fontSize(F.Body2)
      }
      if(this.notice!==''){
        Text(this.notice).id('local-mcp-feedback').layoutWeight(1).fontColor($r('app.color.pang_text_secondary')).fontSize(F.Body2)
      }
    }.width('100%').constraintSize({minHeight:S.Dp32}).padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp8})
  }
  @Builder private connection(){
    Column({space:S.Dp4}){
      Text($r('app.string.mcp_host_url')).fontSize(F.Body1).fontColor($r('app.color.pang_text_primary'))
      Text('http://127.0.0.1:'+this.portText+'/mcp').fontColor($r('app.color.pang_text_secondary')).fontSize(F.Body2)
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Dp16)
    EtaPreferenceDivider({hasLeading:false})
    Row(){
      Text($r('app.string.mcp_host_port')).fontSize(F.Body1).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      TextInput({text:this.portText}).type(InputType.Number).maxLength(5).enabled(!this.hostEnabled&&!this.busy)
        .width('44%').constraintSize({minHeight:48}).id('local-mcp-port').accessibilityText($r('app.string.mcp_host_port'))
        .onChange((s:string)=>{this.portText=s;this.notice='';})
    }.width('100%').padding(S.Dp16)
  }
  @Builder private capabilities(){
    EtaSwitchPreference({title:$r('app.string.mcp_tier_basic'),summary:$r('app.string.mcp_tier_basic_summary'),
      controlId:'local-mcp-basic',checked:this.basic,isEnabled:!this.busy&&!!this.controller?.ports.localMcp,
      onCheckedChange:(value:boolean)=>{if(value)this.showOptions(true);else void this.setTier(false);}})
    Text(this.availableTools||$r('app.string.mcp_no_tools')).fontColor($r('app.color.pang_text_primary')).fontSize(F.Body1)
      .width('100%').padding({left:16,right:16,bottom:8}).id('local-published-tools')
  }
  @Builder private action(item:HostAction){
    Button({type:ButtonType.Normal}){
      Row({space:S.Dp8}){
        Column(){
          Text(item.title).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
          if(item.summary){Text(item.summary).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))}
        }.layoutWeight(1).alignItems(HorizontalAlign.Start)
        Image($r('app.media.ic_miuix_basic_arrow_right')).width(S.Dp8).height(S.Dp14)
          .fillColor($r('app.color.eta_preference_arrow')).matchTextDirection(true).accessibilityLevel('no')
      }.width('100%').constraintSize({minHeight:48}).padding({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp12})
    }.width('100%').backgroundColor(Color.Transparent).padding(0).id(item.controlId)
      .enabled(item.isEnabled!==false).onClick(item.onAction)
  }
  @Builder private security(){
    this.action({title:$r('app.string.mcp_host_calls'),summary:$r('app.string.mcp_host_calls_summary',this.calls.length),
      controlId:'local-mcp-calls',onAction:()=>{this.controller?.openLinePage('McpServerCalls');}})
    EtaPreferenceDivider({hasLeading:false})
    this.action({title:$r('app.string.mcp_host_copy_json'),isEnabled:this.listening&&!this.busy,
      controlId:'local-mcp-copy',onAction:()=>{void this.copyConfig();}})
    EtaPreferenceDivider({hasLeading:false})
    this.action({title:$r('app.string.mcp_host_token_regenerate'),summary:$r('app.string.mcp_host_token_regenerate_summary'),
      isEnabled:this.listening&&!this.busy,controlId:'local-mcp-rotate',onAction:()=>this.confirmRotate()})
    EtaPreferenceDivider({hasLeading:false})
    this.action({title:$r('app.string.mcp_host_token'),summary:$r('app.string.mcp_host_token_summary'),
      controlId:'local-mcp-client',isEnabled:this.listening&&!this.busy,onAction:()=>this.showOptions(false)})
  }
  @Builder private prefs(){
    EtaPreferenceGroup({content:()=>{this.stateRow();}})
    EtaPreferenceGroupTitle({title:$r('app.string.mcp_host_group_connection')})
    EtaPreferenceGroup({content:()=>{this.connection();}})
    EtaPreferenceGroupTitle({title:$r('app.string.mcp_host_group_tiers')})
    EtaPreferenceGroup({content:()=>{this.capabilities();}})
    EtaPreferenceGroupTitle({title:$r('app.string.mcp_host_group_security')})
    EtaPreferenceGroup({content:()=>{this.security();}})
  }
  @Builder private content(){
    if(this.unavailable){
      Column({space:12}){
        Text($r('app.string.mcp_host_read_failed')).id('mcp-host-read-failed')
          .fontSize(16).fontColor($r('app.color.miuix_error'))
        if(this.retries>0){
          Text($r('app.string.tool_settings_retry_failed',this.retries)).fontSize(14)
            .fontColor($r('app.color.pang_text_secondary'))
        }
        if(this.controller?.ports.localMcp){
          EtaTextButton({text:$r('app.string.action_retry'),controlId:'mcp-host-read-retry',onAction:()=>{void this.retryRead();}})
            .enabled(!this.busy)
        }
      }.width('100%').padding(24)
    }else if(this.showCalls){this.log()}else{this.prefs()}
  }
  build(){
    MiuixScaffoldPage({chevronBack:true,settingsInsets:true,capLargeHeading:true,title:this.showCalls?$r('app.string.mcp_host_calls'):$r('app.string.mcp_host_title'),
      onBack:()=>{this.controller?.back();},content:()=>{this.content();}})
  }
}
