// Ported from ui/components/EtaRenderDiagnostics.kt and EtaAppOverlayHost.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { FrameWindowStats, RenderSubscription, renderSources } from '../../../core/diagnostic/renderMetrics';
import { renderDevice, RenderTiming } from '../../../platform/RenderTiming';
import { copyEtaText } from '../../../platform/EtaTextActions';
import { settingText } from './SettingText';

@Component
export struct RenderDiagnosticsOverlay {
  controller:FoundationController|undefined=undefined;
  @Prop blurEnabled:boolean=false;
  @State private hz:number=0;
  @State private stats:FrameWindowStats={frames:0,late:0,avgMs:0,maxMs:0};
  @State private sources:number=0;
  @State private failed:boolean=false;
  @State private result:string='';
  private timing:RenderSubscription|undefined=undefined;
  private watchdog:number=-1;
  private alive:boolean=false;
  private feedback:number=-1;

  aboutToAppear():void{this.alive=true;this.start();}
  aboutToDisappear():void{this.alive=false;this.stop();}
  private record(stage:string):void{
    this.controller?.ports.diagnostics?.record('app',stage,'ArkUI');
  }
  private stop():void{
    if(this.feedback>=0){clearTimeout(this.feedback);this.feedback=-1;}
    if(this.watchdog>=0){clearTimeout(this.watchdog);this.watchdog=-1;}
    this.timing?.stop();this.timing=undefined;
  }
  private start():void{
    this.stop();this.failed=false;this.result='';this.hz=0;
    const update=(hz:number,stats:FrameWindowStats):void=>{
      if(!this.alive)return;
      this.hz=hz;this.stats=stats;this.sources=renderSources.total();
    };
    const fail=(stage:string):void=>{
      this.record(stage);
      if(this.alive)this.failed=true;
    };
    const factory=this.controller?.ports.renderFactory;
    this.timing=factory?factory(update,fail):new RenderTiming(this.getUIContext(),update,fail);
    this.timing.start();
    this.watchdog=setTimeout(()=>{
      if(this.alive&&!this.failed&&this.hz===0){
        this.stop();this.record('render no draw signal');this.failed=true;
      }
    },2000);
  }
  private text(key:string):string{return settingText(this.getUIContext(),key);}
  private report():string{
    const s=this.stats;
    return [
      'PANG · '+this.text('appearance_render_diagnostics'),
      renderDevice(),
      this.hz+'Hz · '+this.text('appearance_blur')+' '+(this.blurEnabled?'✓':'–'),
      this.text('render49_scope'),
      this.text('eta_render_diag_line').replace('%1$d',String(this.hz)).replace('%2$d',String(s.frames))
        .replace('%3$d',String(s.late)).replace('%4$s',s.avgMs.toFixed(1)).replace('%5$d',String(renderSources.total())),
      this.text('render49_longest')+' '+s.maxMs.toFixed(1)+'ms',
      this.text('render49_sources')+' '+(renderSources.summary()||'—')
    ].join('\n');
  }
  private async copy():Promise<void>{
    let stage='render report';
    let message:Resource=$r('app.string.eta_render_diag_copied');
    try{
      const report=this.report();
      stage='render clipboard';
      await copyEtaText(report);
      if(this.alive)this.result='copied';
    }catch(_){
      this.record(stage);message=$r('app.string.eta_diagnostics_copy_failed');
      if(this.alive)this.result='failed';
    }
    if(this.alive){
      if(this.feedback>=0)clearTimeout(this.feedback);
      this.feedback=setTimeout(()=>{if(this.alive)this.result='';},4500);
      try{this.getUIContext().getPromptAction().showToast({message});}
      catch(_){this.record('render result toast');}
    }
  }
  build(){
    Button({type:ButtonType.Normal}){
      Text(this.result==='copied'?$r('app.string.eta_render_diag_copied'):
        this.result==='failed'?$r('app.string.eta_diagnostics_copy_failed'):this.failed?$r('app.string.render49_retry'):this.hz===0?$r('app.string.render49_sampling'):
        $r('app.string.eta_render_diag_line',this.hz,this.stats.frames,this.stats.late,this.stats.avgMs.toFixed(1),this.sources))
        .fontSize(11).fontColor(Color.White).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        .id(this.result==='copied'?'render-copy-ok':this.result==='failed'?'render-copy-error':this.failed?'render-unavailable':this.hz===0?'render-sampling':'render-reading')
    }.padding({left:10,right:10,top:4,bottom:4}).backgroundColor($r('app.color.render49_scrim')).borderRadius(100)
      .margin({top:62}).constraintSize({maxWidth:'98%'}).enabled(this.hz>0||this.failed)
      .id('render-diagnostics').accessibilityDescription(this.result==='copied'?this.text('eta_render_diag_copied'):
        this.result==='failed'?this.text('eta_diagnostics_copy_failed'):this.text('layout_appearance_render_diagnostics_summary'))
      .onClick(()=>{if(this.failed)this.start();else if(this.hz>0)void this.copy();})
  }
}
