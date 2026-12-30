// Android SpeechRecognitionScreen.kt, SystemSpeechProbeDialog @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { deviceInfo } from '@kit.BasicServicesKit';
import { pasteboard } from '@kit.BasicServicesKit';
import { FoundationController } from '../../../core/foundation/controller';
import { ProbeResult } from '../../../core/speech/systemSpeechProbe';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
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
    this.measureHeader(this.availableWidth);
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
    try{
      const api=deviceInfo.sdkApiVersion;
      if(Number.isFinite(api)&&api>0)return 'HarmonyOS API '+api;
    }catch(_){}
    return 'HarmonyOS';
  }
  private reportCopy(success:boolean):void{
    this.copied=0;
    try{
      this.getUIContext().getPromptAction().showToast({
        message:success?$r('app.string.speech_probe_copied'):$r('app.string.pang_speech_probe_copy_failed')
      });
    }catch(_){this.copied=success?1:-1;}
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
      if(token===this.generation)this.reportCopy(true);
    }catch(_){
      if(token!==this.generation)return;
      this.reportCopy(false);this.controller?.log('app','speech.probe.copy');
    }
  }
  // EtaSheet.kt measures both actions before centering the heading. On narrow screens
  // or with large text keep the actions reachable and give the title its own row.
  @State private stacked:boolean=true;
  private availableWidth:number=0;
  private measureHeader(width:number):void{
    this.availableWidth=width;
    const ui=this.getUIContext();
    const texts:Resource[]=[
      $r('app.string.action_close'),$r('app.string.speech_probe_copy'),$r('app.string.speech_probe_result_title')
    ];
    const sizes:number[]=[];
    try{
      for(const label of texts){
        const measured=ui.getMeasureUtils().measureTextSize({textContent:label,fontSize:T.Headline+'fp',fontWeight:'600'});
        sizes.push(ui.px2vp(Number(measured.width)));
      }
    }catch(_){this.stacked=true;return;}
    const side=Math.max(S.Dp44,Math.max(sizes[0],sizes[1])+S.Dp16);
    this.stacked=!(sizes[2]>0&&sizes[2]+2*(side+S.Dp8)<=Math.min(600-S.Dp48,width-S.Dp16));
  }
  @Builder private action(copy:boolean){
    Button({type:ButtonType.Normal}){
      Text(copy?$r('app.string.speech_probe_copy'):$r('app.string.action_close'))
        .fontSize(T.Body).lineHeight(T.HeadlineLineHeight+'fp').fontWeight(copy?600:400)
        .textAlign(TextAlign.Center).fontColor($r('app.color.pang_text_primary'))
    }.padding({left:S.Dp8,right:S.Dp8,top:S.Dp10,bottom:S.Dp10}).backgroundColor(Color.Transparent)
      .constraintSize({minWidth:S.Dp44,minHeight:S.Dp44,maxWidth:'48%'})
      .id(copy?'speech-probe-copy':'speech-probe-close')
      .accessibilityText(copy?$r('app.string.speech_probe_copy'):$r('app.string.action_close'))
      .onClick(()=>{if(copy){void this.copy();}else{this.cancel();}})
  }
  @Builder private heading(){
    Text($r('app.string.speech_probe_result_title')).fontSize(T.Headline).lineHeight(T.HeadlineLineHeight+'fp')
      .fontWeight(600).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
      .id('speech-probe-heading')
  }
  @Builder private sheet(){
    Column(){
      Column(){
        Column(){}.width(S.Dp40).height(S.Dp4).borderRadius(S.Dp4).backgroundColor($r('app.color.miuix_divider_line'))
          .margin({top:S.Dp10,bottom:S.Dp12}).accessibilityLevel('no')
        Stack({alignContent:Alignment.Center}){
          if(!this.stacked){this.heading()}
          Row(){
            this.action(false)
            Blank().layoutWeight(1)
            this.action(true)
          }.width('100%')
        }.width('100%').constraintSize({minHeight:S.Dp44})
        if(this.stacked){this.heading()}
        Scroll(){
          Column(){
            Row({space:S.Dp8}){
              Text(this.available?$r('app.string.speech_system_on_device'):$r('app.string.speech_system_service'))
                .layoutWeight(1).fontSize(T.Body).lineHeight(T.HeadlineLineHeight+'fp').fontColor($r('app.color.pang_text_primary'))
              if(this.report.outcome==='ready'){
                Text($r('app.string.speech_probe_in_use')).fontSize(T.Caption).fontColor($r('app.color.pang_accent'))
              }
            }.width('100%')
            Text(this.outcome()).id('speech-probe-outcome').fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
              .width('100%').margin({top:S.Dp4})
              .fontColor(this.report.outcome==='ready'?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
            Text(this.hint()).fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp')
              .fontColor($r('app.color.pang_text_tertiary')).width('100%').margin({top:S.Dp16})
            Text(this.device()).fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp')
              .fontColor($r('app.color.pang_text_tertiary')).width('100%').margin({top:S.Dp8})
            if(this.copied!==0){
              Text(this.copied===1?$r('app.string.speech_probe_copied'):$r('app.string.pang_speech_probe_copy_failed'))
                .id('speech-probe-copy-result').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
            }
          }.width('100%')
        }.constraintSize({maxHeight:480}).width('100%').margin({top:S.Dp22})
      }.width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp16})
        .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Xl)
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
    }.width('100%').onAreaChange((_old,area)=>this.measureHeader(Number(area.width)))
      .bindSheet($$this.showing,this.sheet,{height:SheetSize.FIT_CONTENT,showClose:false,
      backgroundColor:$r('app.color.eta_transparent'),onDisappear:()=>this.cancel()})
  }
}
