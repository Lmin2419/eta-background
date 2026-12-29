// Android SpeechRecognitionScreen.kt, SystemSpeechProbeDialog @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { deviceInfo } from '@kit.BasicServicesKit';
import { pasteboard } from '@kit.BasicServicesKit';
import { FoundationController } from '../../../core/foundation/controller';
import { ProbeResult } from '../../../core/speech/systemSpeechProbe';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTypography as T,PangShapes as R } from '../../../core/eta/pangTokens';

@Component
export struct SpeechSystemProbe {
  controller:FoundationController|undefined=undefined;
  @Prop available:boolean=false;
  @State private phase:number=0;
  @State private showing:boolean=false;
  @State private report:ProbeResult={outcome:'none'};
  @State private copied:number=0;
  private generation:number=0;
  private cancel():void{
    this.generation++;
    if(this.phase)this.controller?.voice.stop();
    this.phase=0;this.showing=false;this.copied=0;
  }
  aboutToDisappear():void{this.cancel();}
  private async run():Promise<void>{
    if(this.phase||!this.controller)return;
    this.phase=1;this.copied=0;
    const token=++this.generation;
    try{
      const result=await this.controller.probeRecognition(()=>{if(token===this.generation)this.phase=2;});
      if(token!==this.generation||!result)return;
      this.report=result;
      this.showing=true;
    }catch(_){
      if(token!==this.generation)return;
      this.report={outcome:'failed'};
      this.showing=true;
      this.controller?.log('app','speech.probe');
    }finally{if(token===this.generation)this.phase=0;}
  }
  private note():Resource{
    if(this.phase===1)return $r('app.string.speech_probe_starting');
    if(this.phase===2)return $r('app.string.speech_probe_running',1,1);
    return $r('app.string.speech_probe_summary');
  }
  private outcome():Resource{
    switch(this.report.outcome){
      case 'ready':return $r('app.string.speech_probe_ready');
      case 'busy':return $r('app.string.speech_probe_busy');
      case 'denied':return $r('app.string.speech_probe_no_mic');
      case 'refused':return $r('app.string.speech_probe_refused');
      case 'language':return $r('app.string.speech_probe_language');
      case 'network':return $r('app.string.speech_probe_network');
      case 'audio':return $r('app.string.speech_probe_audio');
      case 'silent':return $r('app.string.speech_probe_silent');
      case 'none':return $r('app.string.speech_probe_none');
      default:return this.report.code===undefined?$r('app.string.speech_probe_failed'):$r('app.string.speech_probe_failed_code',this.report.code);
    }
  }
  private hint():Resource{
    return this.report.outcome==='ready'?$r('app.string.speech_probe_hint_on_device'):$r('app.string.speech_probe_hint_none');
  }
  private device():string{
    // Never put a device name, serial, account or captured words in a report.
    return 'HarmonyOS API '+deviceInfo.sdkApiVersion;
  }
  private async copy():Promise<void>{
    const token=this.generation;
    try{
      const manager=this.getUIContext().getHostContext()!.resourceManager;
      const label=this.available?manager.getStringSync($r('app.string.speech_system_on_device').id):manager.getStringSync($r('app.string.speech_system_service').id);
      const summary=this.report.code!==undefined&&this.report.outcome==='failed'?
        manager.getStringSync(this.outcome().id,this.report.code):manager.getStringSync(this.outcome().id);
      const data=pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN,[label,summary,this.device()].join('\n'));
      const options=data.getProperty();options.shareOption=pasteboard.ShareOption.LOCALDEVICE;
      data.setProperty(options);
      if(data.getProperty().shareOption!==pasteboard.ShareOption.LOCALDEVICE)throw Error('local clipboard');
      await pasteboard.getSystemPasteboard().setData(data);
      if(token===this.generation)this.copied=1;
    }catch(_){
      if(token!==this.generation)return;
      this.copied=-1;this.controller?.log('app','speech.probe.copy');
    }
  }
  @Builder private sheet(){
    Column(){
      Column({space:S.Dp12}){
        Text($r('app.string.speech_probe_result_title')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        Scroll(){
          Column({space:S.Dp10}){
            if(this.available){
              Row({space:S.Dp8}){
                Text($r('app.string.speech_system_on_device')).layoutWeight(1).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
                if(this.report.outcome==='ready'){
                  Text($r('app.string.speech_probe_in_use')).fontSize(T.Caption).fontColor($r('app.color.pang_accent'))
                }
              }.width('100%')
            }
            Text(this.outcome()).id('speech-probe-outcome').fontSize(T.Body).width('100%')
              .fontColor(this.report.outcome==='ready'?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
            Text(this.hint()).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).width('100%')
            Text(this.device()).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).width('100%')
          }.width('100%')
        }.constraintSize({maxHeight:480}).width('100%')
        if(this.copied!==0){
          Text(this.copied===1?$r('app.string.speech_probe_copied'):$r('app.string.eta_diagnostics_copy_failed'))
            .id('speech-probe-copy-result').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        }
        Row({space:S.Dp12}){
          EtaTextButton({controlId:'speech-probe-close',text:$r('app.string.action_close'),onAction:()=>this.cancel()}).layoutWeight(1)
          EtaTextButton({controlId:'speech-probe-copy',text:$r('app.string.speech_probe_copy'),primary:true,onAction:()=>{void this.copy();}}).layoutWeight(1)
        }.width('100%')
      }.width('100%').padding(S.Dp16).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Xl)
    }.width('100%').constraintSize({maxWidth:600}).padding({left:S.Dp8,right:S.Dp8,bottom:S.Dp8})
  }
  @Builder private arrow(){
    // EtaPreferenceStyle.kt reserves 8dp before the trailing 20dp glyph.
    Row(){
      Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp20).height(S.Dp20).translate({x:7})
        .fillColor($r('app.color.pang_text_tertiary')).matchTextDirection(true).accessibilityLevel('no')
    }.padding({left:S.Dp8})
  }
  build(){
    Column(){
      EtaPreferenceRow({title:$r('app.string.speech_probe_title'),summary:this.note(),controlId:'speech-probe-open',
        hasActions:true,endActions:()=>{this.arrow();},isEnabled:this.phase===0,onAction:()=>{void this.run();}})
    }.width('100%').bindSheet($$this.showing,this.sheet,{height:SheetSize.FIT_CONTENT,showClose:false,
      backgroundColor:$r('app.color.eta_transparent'),onDisappear:()=>this.cancel()})
  }
}
