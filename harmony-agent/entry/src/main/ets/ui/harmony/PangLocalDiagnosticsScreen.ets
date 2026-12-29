// PANG local-only diagnostic report; never reads legacy diagnostics or other apps.
import { bundleManager } from '@kit.AbilityKit';
import { pasteboard } from '@kit.BasicServicesKit';
import { localDiagnosticReport, readLocalDiagnosticVersion, LocalDiagnosticVersion, LocalDiagnosticExitRuntime } from '../../core/diagnostic/localReport';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';

import { PangRuntimeHistory } from './PangRuntimeHistory';

@Component
export struct PangLocalDiagnosticsScreen {
  @State private revision:number=0;
  @Prop active:number=0;
  @Prop appReady:boolean=false;
  @Prop appBusy:boolean=false;
  @Prop safeMode:boolean=false;
  @Prop blurEnabled:boolean=true;
  @Prop progressiveBlur:boolean=false;
  onBack:()=>void=()=>{};
  @State private checking:boolean=false;
  @State private copying:boolean=false;
  @State private report:string='';
  @State private notice:ResourceStr='';
  private generation:number=0;
  private disposed:boolean=false;

  aboutToAppear():void{this.disposed=false;}
  aboutToDisappear():void{
    this.disposed=true;this.generation++;this.report='';this.notice='';
    this.checking=false;this.copying=false;
  }
  private current(token:number):boolean{return !this.disposed&&token===this.generation;}
  private locale():string {
    try{
      // Localized marker comes from this app's resource selection, not OS/device metadata.
      return this.getUIContext().getHostContext()!.resourceManager.getStringSync($r('app.string.pang_local_diag_locale').id);
    }catch(_){return 'zh-Hans';}
  }
  private async check():Promise<void>{
    if(this.checking||this.copying||this.disposed)return;
    const token=++this.generation;
    this.checking=true;this.report='';this.notice='';
    const metadata=await readLocalDiagnosticVersion(async():Promise<LocalDiagnosticVersion>=>{
      let version:string|null=null,code:number|null=null;
      // Official self-only API. Do not inspect the returned object beyond version fields.
      const info=await bundleManager.getBundleInfoForSelf(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT);
      version=info.versionName;code=info.versionCode;
      return {version,code};
    });
    if(!this.current(token))return;
    const version=metadata?.version??null,code=metadata?.code??null;
    const result=localDiagnosticReport(version,code,this.appReady,this.appBusy,this.locale(),LocalDiagnosticExitRuntime.read()??'unknown',this.safeMode);
    this.report=result.report;this.checking=false;
    this.notice=result.versionAvailable?$r('app.string.pang_local_diag_ready'):$r('app.string.pang_local_diag_version_unavailable');
  }
  private async copy():Promise<void>{
    if(this.disposed||this.checking||this.copying||!this.report)return;
    const token=this.generation,text=this.report;
    this.copying=true;this.notice='';
    try{
      const data=pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN,text);
      // Explicit per-item local-device scope; do not read the existing clipboard
      // or change the app/system clipboard sharing policy.
      const property=data.getProperty();
      property.shareOption=pasteboard.ShareOption.LOCALDEVICE;
      data.setProperty(property);
      if(data.getProperty().shareOption!==pasteboard.ShareOption.LOCALDEVICE)throw new Error('local scope unavailable');
      if(!this.current(token))return;
      await pasteboard.getSystemPasteboard().setData(data);
      if(this.current(token))this.notice=$r('app.string.pang_local_diag_copied');
    }catch(_){if(this.current(token))this.notice=$r('app.string.pang_local_diag_copy_failed');}
    finally{if(this.current(token))this.copying=false;}
  }

  @Builder private actions(){
    Row({space:S.Xs}){
      if(!this.report){
        Image($r('app.media.ic_rounded_refresh')).width(44).height(44).padding(S.Md)
          .accessibilityText($r('app.string.page_refresh_38108e')).fillColor($r('app.color.pang_text_secondary'))
          .onClick(()=>{this.revision++;})
      }
      Button({type:ButtonType.Normal}){
        Row({space:S.Sm}){
          if(this.checking){LoadingProgress().width(S.Lg).height(S.Lg).color($r('app.color.pang_text_secondary')).accessibilityLevel('no')}
          Text($r('app.string.pang_local_diag_check')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        }
      }.padding({left:S.Sm,right:S.Sm}).constraintSize({minHeight:S.MinTouchTarget}).borderRadius(R.Md)
        .backgroundColor($r('app.color.pang_surface_raised')).enabled(!this.checking&&!this.copying)
        .onClick(()=>{void this.check();})
    }.padding({right:S.Sm})
  }
  @Builder private content(){
    if(!this.report){
      PangRuntimeHistory({revision:this.revision,active:this.active})
    }else{
      this.reportView()
    }
  }
  @Builder private reportView(){
    Column({space:S.Lg}){
      Text($r('app.string.pang_local_diag_intro')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      if(this.report){
        Column({space:S.Sm}){
          Text($r('app.string.pang_local_diag_preview')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
          Text(this.report).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')
        }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg).borderRadius(R.Lg)
          .backgroundColor($r('app.color.pang_surface'))
        Button({type:ButtonType.Normal}){
          Row({space:S.Sm}){
            if(this.copying){LoadingProgress().width(S.Lg).height(S.Lg).color($r('app.color.pang_text_secondary')).accessibilityLevel('no')}
            Text($r('app.string.pang_local_diag_copy')).fontSize(T.Body)
              .fontColor(this.checking||this.copying?$r('app.color.pang_text_tertiary'):$r('app.color.pang_on_primary_button'))
          }
        }.width('100%').constraintSize({minHeight:S.MinTouchTarget}).borderRadius(R.Xl)
          .backgroundColor(this.checking||this.copying?$r('app.color.pang_surface_sunken'):$r('app.color.pang_primary_button'))
          .enabled(!this.checking&&!this.copying).onClick(()=>{void this.copy();})
      }
      if(this.notice){Text(this.notice).width('100%').fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      Text($r('app.string.pang_local_diag_limits')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
    }.width('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.pang_local_diag_title'),alignContentTop:true,tightTitle:true,
      blurEnabled:this.blurEnabled,progressiveBlur:this.progressiveBlur,actions:()=>{this.actions();},content:():void=>{this.content();},
      onBack:():void=>{this.onBack();}})
  }
}
