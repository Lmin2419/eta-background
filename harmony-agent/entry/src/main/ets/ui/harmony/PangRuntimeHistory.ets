// Ported from ui/LocalDiagnosticsScreen.kt, ui/components/DataHeadline.kt,
// ui/screens/permissions/EngineSmokeReportPreference.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { settingText } from '../pang/shell/SettingText';
import { common } from '@kit.AbilityKit';
import { pasteboard } from '@kit.BasicServicesKit';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';
import { HealthHistory,Incident,StartTiming,coldMedian,healthHistory } from '../../core/diagnostic/runtimeHealth';
import { EngineStep } from '../../core/diagnostic/engineSmokeReport';
import { RuntimeHealth } from '../../platform/RuntimeHealth';
import { EngineDocuments } from '../../platform/HealthFiles';
import { EtaDialogContent,MiuixDialogActions } from '../eta/components/EtaDialogs';
import { EtaArrowPreference } from '../eta/components/EtaPreferenceRow';

@CustomDialog
struct HealthDialog {
  controller?:CustomDialogController;
  clear:boolean=false;
  text:string='';
  approve:()=>void=()=>{};
  @Builder private actions(){
    if(this.clear||this.text){
      MiuixDialogActions({confirmId:'health-confirm',destructive:this.clear,confirmText:this.clear?$r('app.string.local_crashes_clear'):$r('app.string.pang49_copy_summary'),
        cancelText:this.clear?$r('app.string.action_cancel'):$r('app.string.action_close'),
        onCancel:()=>{this.controller?.close();},onConfirm:()=>{this.controller?.close();this.approve();}})
    }else{
      Button($r('app.string.action_close')).onClick(()=>this.controller?.close())
    }
  }
  build(){
    EtaDialogContent({title:this.clear?$r('app.string.local_crashes_clear'):$r('app.string.engine_smoke_report'),
      summary:this.clear?$r('app.string.local_crashes_confirm'):this.text?this.text:$r('app.string.engine_smoke_invalid'),
      content:()=>{this.actions();}})
  }
}

@Component
export struct PangRuntimeHistory {
  @Prop active:number=0;
  @State private data:HealthHistory=healthHistory();
  @State private loading:boolean=true;
  @State private failed:boolean=false;
  @State private notice:ResourceStr='';
  @State private detail:number=-1;
  @State private busy:boolean=false;
  @State private summary:string='';
  @Prop @Watch('refresh') revision:number=0;
  private generation:number=0;
  private clearDialog:CustomDialogController=new CustomDialogController({
    builder:HealthDialog({clear:true,approve:()=>{void this.clear();}}),customStyle:true,autoCancel:true});
  private smokeDialog:CustomDialogController=new CustomDialogController({
    builder:HealthDialog({text:this.summary,approve:()=>{void this.copyEngine();}}),customStyle:true,autoCancel:true});
  aboutToAppear():void{this.refresh();}
  aboutToDisappear():void{this.generation++;this.smokeDialog.close();this.clearDialog.close();}
  private context():common.UIAbilityContext{return this.getUIContext().getHostContext() as common.UIAbilityContext;}
  private refresh():void{
    if(this.busy)return;
    this.notice='';this.detail=-1;
    const token=++this.generation;
    void RuntimeHealth.snapshot(this.context()).then(data=>{
      if(token!==this.generation)return;
      this.data=data;this.failed=false;this.loading=false;
    }).catch(()=>{
      if(token!==this.generation)return;
      this.failed=true;this.loading=false;console.warn('Health history: read failed');
    });
  }
  private async clear():Promise<void>{
    if(this.busy)return;
    const token=++this.generation;
    this.busy=true;
    try{
      await RuntimeHealth.clear(this.context(),Date.now());
      if(token!==this.generation)return;
      this.busy=false;this.refresh();
    }catch(_){
      if(token!==this.generation)return;
      this.busy=false;this.notice=$r('app.string.pang49_clear_failed');console.warn('Health history: clear failed');
    }
  }
  private async save():Promise<void>{
    if(this.busy)return;
    const token=this.generation;
    this.busy=true;this.notice='';
    try{
      const data=await RuntimeHealth.snapshot(this.context());
      if(token!==this.generation)return;
      const json=JSON.stringify({activeTasks:this.active,startups:data.starts,incidents:data.incidents},null,2);
      const saved=await EngineDocuments.save(this.context(),json);
      if(token===this.generation)this.notice=saved?$r('app.string.background_diagnostics_saved'):$r('app.string.status_cancelled');
    }catch(_){
      console.warn('Health history: export failed');
      if(token===this.generation)this.notice=$r('app.string.background_diagnostics_failed');
    }finally{if(token===this.generation)this.busy=false;}
  }
  private phrase(key:string):string{
    const value=settingText(this.getUIContext(),key);
    if(!value)throw Error('diagnostic label unavailable');
    return value;
  }
  private engineText(rows:EngineStep[]):string{
    return rows.map((s:EngineStep,i:number)=>this.phrase('engine_smoke_steps'+i)+' · '+this.phrase('engine_smoke_states'+s)).join('\n');
  }
  private async loadEngine():Promise<void>{
    if(this.busy)return;
    const token=this.generation;
    this.busy=true;this.notice='';this.summary='';
    try{
      const rows=await EngineDocuments.select(this.context());
      if(rows===null||token!==this.generation)return;
      if(rows)this.summary=this.engineText(rows);
    }catch(_){console.warn('Health history: report selection or read failed');}
    finally{if(token===this.generation)this.busy=false;}
    if(token===this.generation)this.smokeDialog.open();
  }
  private async copyEngine():Promise<void>{
    if(!this.summary)return;
    const token=this.generation;
    try{
      const data=pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN,this.summary);
      const property=data.getProperty();property.shareOption=pasteboard.ShareOption.LOCALDEVICE;
      data.setProperty(property);
      if(data.getProperty().shareOption!==pasteboard.ShareOption.LOCALDEVICE)throw Error('local copy unavailable');
      await pasteboard.getSystemPasteboard().setData(data);
      if(token===this.generation)this.notice=$r('app.string.copy_copied');
    }catch(_){if(token===this.generation)this.notice=$r('app.string.pang_local_diag_copy_failed');}
  }
  private headline():Resource{
    if(this.failed)return $r('app.string.layout_unavailable');
    if(this.loading)return $r('app.string.local_crashes_loading');
    if(!this.data.incidents.length)return $r('app.string.local_crashes_empty');
    return $r('app.string.layout_incidents',this.data.incidents.length);
  }
  private recent():StartTiming[]{return this.data.starts.slice(0,5);}
  private peak():number{return this.recent().reduce((max:number,t:StartTiming)=>Math.max(max,t.total),0);}
  private seconds(ms:number):string{return (ms/1000).toFixed(2);}
  private date(time:number):string{
    const d=new Date(time);
    const lang=settingText(this.getUIContext(),'pang_local_diag_locale');
    const locale=lang.startsWith('en')?'en-US':lang==='zh-Hant'?'zh-TW':'zh-CN';
    try{return new Intl.DateTimeFormat(locale,{year:'numeric',month:'long',day:'numeric'}).format(d)+' '+d.toTimeString().slice(0,8);}
    catch(_){return d.toLocaleString();}
  }
  private incidentName(row:Incident):Resource{
    switch(row.kind){
      case 'anr':return $r('app.string.local_crashes_anr');
      case 'native':return $r('app.string.local_crashes_native');
      case 'low_memory':return $r('app.string.local_crashes_memory');
      case 'resource':return $r('app.string.pang49_resource');
      default:return $r('app.string.local_crashes_java');
    }
  }
  private incidentInfo(row:Incident):Resource{
    if(row.code&&row.uptimeMs!==undefined)return $r('app.string.local_crashes_uptime',this.seconds(row.uptimeMs),row.code);
    return row.observed?$r('app.string.pang49_health_detail'):$r('app.string.pang49_crash_origin');
  }
  @Builder private foot(text:ResourceStr){
    Text(text).width('100%').fontSize(T.Footnote).lineHeight('18fp').fontColor($r('app.color.pang_text_secondary'))
  }
  @Builder private rowTitle(title:ResourceStr){
    Text(title).width('100%').fontSize(T.Body).lineHeight('22fp').fontColor($r('app.color.pang_text_primary'))
  }
  @Builder private chart(){
    Column({space:S.Sm}){
      Text(this.headline()).width('100%').fontSize(T.Title2).lineHeight('28fp').fontWeight(FontWeight.Bold)
        .fontColor($r('app.color.pang_text_primary'))
      if(this.peak()>0){
        Row({space:S.Xxs}){
          ForEach(this.recent().reverse(),(t:StartTiming,index:number)=>{
            Row().layoutWeight(1).height(S.MinTouchTarget*t.total/this.peak()).borderRadius(R.Sm)
              .backgroundColor(index===this.recent().length-1?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary'))
          },(t:StartTiming,index:number)=>index+'-'+t.time+'-'+this.peak())
        }.alignItems(VerticalAlign.Bottom).width('100%').height(48).id('health-chart')
      }
      if(this.data.starts.length>0){
        Text($r('app.string.layout_recent_start',this.seconds(this.data.starts[0].total)))
          .width('100%').fontSize(T.Subhead).lineHeight('20fp').fontColor($r('app.color.pang_text_secondary'))
      }
    }.width('100%').padding({bottom:2}).id('health-summary')
  }
  @Builder private startItem(t:StartTiming){
    Column(){
      this.rowTitle(t.cold?$r('app.string.startup_cold',this.seconds(t.total)):$r('app.string.startup_warm',this.seconds(t.total)))
      Column(){
        this.foot(this.date(t.time))
        this.foot(t.cold?$r('app.string.startup_detail_cold',t.process,t.activity,t.frame):$r('app.string.startup_detail_warm',t.frame))
        if(t.slow.length){this.foot($r('app.string.startup_slow_steps',this.slowText(t)))}
      }.width('100%').margin({top:4})
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:12,bottom:11})
  }
  private slowText(t:StartTiming):string{return t.slow.map(step=>step.step+' '+step.elapsed+' ms').join(', ');}
  @Builder private timings(){
    Column({space:S.Xs}){
      Column(){this.foot($r('app.string.startup_section_title'))}.width('100%').padding({left:S.Lg,right:S.Lg,top:6})
      Column(){
        if(!this.data.starts.length){
          Column(){this.rowTitle($r('app.string.startup_empty'))}.width('100%').padding(S.Lg)
        }else{
          if(coldMedian(this.data.starts)!==undefined){
            Column(){this.rowTitle($r('app.string.startup_median',this.seconds(coldMedian(this.data.starts)??0)))}
              .width('100%').padding({left:S.Lg,right:S.Lg,top:14,bottom:12}).id('health-median')
          }
          ForEach(this.recent(),(t:StartTiming)=>{this.startItem(t)},(t:StartTiming,i:number)=>i+'-'+t.time)
        }
      }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface')).id('health-starts')
    }.width('100%')
  }
  @Builder private shareIcon(){
    Image($r('app.media.pang_chat_ios_share')).width(24).height(24).fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no')
  }
  @Builder private fileRow(engine:boolean){
    Row({space:S.Lg}){
      if(!engine){this.shareIcon()}
      Column({space:4}){
        this.rowTitle(engine?$r('app.string.engine_smoke_report'):$r('app.string.background_diagnostics_title'))
        this.foot(engine?$r('app.string.engine_smoke_select_file'):$r('app.string.pang49_health_export'))
      }.layoutWeight(1)
      Image($r('app.media.ic_miuix_basic_arrow_right')).width(8).height(14)
        .fillColor($r('app.color.pang_text_secondary')).matchTextDirection(true).accessibilityLevel('no')
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:12,bottom:10}).enabled(!this.busy)
      .onClick(()=>{if(engine)void this.loadEngine();else void this.save();})
  }
  build(){
    Column({space:S.Lg}){
      this.chart()
      Column(){
        this.fileRow(false)
        Column(){Divider().color($r('app.color.pang_surface_sunken')).width('100%')}.width('100%').padding({left:S.Lg,right:S.Lg})
        this.fileRow(true)
      }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface')).id('health-files')
      if(this.notice){
        // Consecutive outcomes can both be nonempty. Bind the state directly
        // so the previous value is not retained by a by-value builder.
        Text(this.notice).width('100%').fontSize(T.Footnote).lineHeight('18fp').fontColor($r('app.color.pang_text_secondary'))
          .id('health-file-result')
      }
      Row(){
        Text($r('app.string.local_crashes_clear')).fontSize(T.Body).lineHeight('22fp')
          .fontColor(this.failed||this.data.incidents.length?$r('app.color.pang_danger'):$r('app.color.pang_text_tertiary'))
      }.width('100%').padding({left:S.Lg,right:S.Lg,top:13,bottom:13}).borderRadius(R.Lg)
        .backgroundColor($r('app.color.pang_surface')).id('health-clear').enabled(!this.busy&&(this.failed||!!this.data.incidents.length))
        .onClick(()=>this.clearDialog.open())
      this.timings()
      if(this.failed){
        Column(){this.rowTitle($r('app.string.local_crashes_unavailable'))}.width('100%').padding(S.Lg)
          .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).onClick(()=>this.refresh())
      }
      ForEach(this.data.incidents,(row:Incident,i:number)=>{
        Column(){
          EtaArrowPreference({title:this.incidentName(row),summary:row.observed?$r('app.string.pang49_observed',this.date(row.time)):this.date(row.time),
            onAction:()=>{this.detail=this.detail===i?-1:i;}})
          if(this.detail===i){
            Text(this.incidentInfo(row)).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
              .width('100%').padding({left:S.Xl,right:S.Xl,top:S.Md,bottom:S.Md})
          }
        }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
      },(row:Incident,i:number)=>i+'-'+row.time+'-'+row.kind)
    }.width('100%').padding({left:S.Lg,right:S.Lg,bottom:S.Lg})
  }
}
