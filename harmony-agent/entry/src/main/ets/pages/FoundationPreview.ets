import { common } from '@kit.AbilityKit';
import { EngineDocuments,readEngineReport,saveHealthFile } from '../platform/HealthFiles';
import { engineReport } from '../core/diagnostic/engineSmokeReport';
import { previewHealth } from '../core/diagnostic/previewHealth';
import { RuntimeHealth } from '../platform/RuntimeHealth';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaFonts.kt @ 3b1794d (font registration only).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { previewCatalog } from '../core/pang/model/previewCatalogAsset';
import { util } from '@kit.ArkTS';
import { previewMemoryRepository } from '../core/foundation/localMemoryPreviewFixture';
import { previewUtf8Bytes } from '../platform/Utf8';
import { SkillCodec } from '../platform/ImportSkill';
import { reviewSkillLink } from '../core/pang/tools/userSkills';
import { previewController } from '../core/foundation/previewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { PangShellWorkspace } from '../ui/pang/shell/PangShellWorkspace';
import { WorkspaceMetrics as W } from '../core/pang/shell/workspaceSizing';
import { registerEtaFonts } from '../platform/EtaFonts';
import { LongImagePaletteInput } from '../ui/pang/data/PangLongImageMemoryPreview';

import { installPreviewSystemTools } from '../core/foundation/previewSystemTools';
import { EtaDialogContent, MiuixDialogActions } from '../ui/eta/components/EtaDialogs';

@CustomDialog
struct PreviewCalendarConfirmation {
  controller?:CustomDialogController;
  label:string='';
  details:string='';
  decide:(yes:boolean)=>void=()=>{};
  @Builder private actions(){
    Column({space:12}){
      Text(this.details).fontColor($r('app.color.miuix_on_surface'))
      MiuixDialogActions({confirmText:$r('app.string.action_confirm'),
        onCancel:()=>{this.controller?.close();this.decide(false);},
        onConfirm:()=>{this.controller?.close();this.decide(true);}})
    }
  }
  build(){EtaDialogContent({title:this.label,content:()=>{this.actions();}})}
}

/** DevEco preview and headless UI tests (tests/ui): the production Eta shell with in-memory data and a fake model. Not in main_pages.json. */
@Entry
@Component
struct FoundationPreview {
  @Provide('pangWorkspaceState') private state: ShellState = emptyShellState();
  private rejectedDelete:boolean=false;
  private chatAttempts:number=0;
  @State private thinkingRequests:number=0;
  private controller = previewController(false,undefined,{
    localMemory:previewMemoryRepository(),
    // Test-only events at the actual transport and durable write boundaries.
    observeChatRequest:(prompt:string):void=>{
      this.chatAttempts++;
      if(prompt==='thinking-fixture-41'||this.thinkingRequests>0)this.thinkingRequests=this.chatAttempts;
    },
    beforeChatWrite:(document:string):void=>{
      if(!this.rejectedDelete&&document.includes('"request":"keep80"')&&document.includes('"deletedAssistant":true')){
        this.rejectedDelete=true;
        throw Error('preview storage unavailable');
      }
    },
    // Deterministic ZIP selected by the Linux previewer's file picker.
    skillEncode:previewUtf8Bytes,
    pickSkill:async()=>reviewSkillLink('etax://skill/v1#UEsDBBQAAAAAAAAAIQAtXWpveAAAAHgAAAAOAAAAdGltZXIvU0tJTEwubWQtLS0KbmFtZTogdGltZXIKZGVzY3JpcHRpb246IOaPkOmGkuaIkeWkhOeQhuaXpeW4uOS6i-mhueOAggotLS0KCiMg5pel56iL5o-Q6YaSCgrmlbTnkIbmuIXljZXlubblkJHnlKjmiLfnoa7orqTml6XmnJ_jgIJQSwMEFAAAAAAAAAAhACO_aZYOAAAADgAAABgAAAB0aW1lci9hc3NldHMvZXhhbXBsZS50eHRvZmZsaW5lIHNhbXBsZVBLAQIUAxQAAAAAAAAAIQAtXWpveAAAAHgAAAAOAAAAAAAAAAAAAACAAQAAAAB0aW1lci9TS0lMTC5tZFBLAQIUAxQAAAAAAAAAIQAjv2mWDgAAAA4AAAAYAAAAAAAAAAAAAACAAaQAAAB0aW1lci9hc3NldHMvZXhhbXBsZS50eHRQSwUGAAAAAAIAAgCCAAAA6AAAAAAA',new SkillCodec()),
    readCatalog:async()=>{
    if(previewCatalog)return previewCatalog;
    const context=this.getUIContext().getHostContext();
    if(!context)throw Error('Bundled catalog unavailable');
    return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(
      await context.resourceManager.getRawFileContent('catalog/models-dev-api.json'));
  }});
  private unsubscribe: (() => void) | undefined;
  private prompt:CustomDialogController|undefined=undefined;
  private decision:((yes:boolean)=>void)|undefined=undefined;
  private finishDecision(yes:boolean):void{
    const done=this.decision;
    this.decision=undefined;this.prompt=undefined;done?.(yes);
  }
  private ask(label:string,args:Object):Promise<boolean>{
    if(this.decision)return Promise.resolve(false);
    return new Promise<boolean>((resolve)=>{
      this.decision=resolve;
      this.prompt=new CustomDialogController({builder:PreviewCalendarConfirmation({
        label:label,details:JSON.stringify(args,null,2),decide:(yes:boolean)=>{this.finishDecision(yes);}}),
        customStyle:true,cancel:()=>{this.finishDecision(false);}});
      this.prompt.open();
    });
  }
  aboutToAppear(): void {
    RuntimeHealth.current=previewHealth();
    let selection=0;
    let saves=0;
    EngineDocuments.save=async(_context:common.UIAbilityContext,report:string):Promise<boolean>=>{
      saves++;
      if(saves===1)return false;
      if(saves===2)throw Error('Preview document provider denied access');
      return report.includes('"startups"')&&report.includes('"incidents"');
    };
    EngineDocuments.select=async()=>engineReport(selection++===0?'STEP 04-input':'STEP 01-install\nSTEP 02-display\nFAIL 02-display: synthetic');
    installPreviewSystemTools(this.controller,(label:string,args:Object):Promise<boolean>=>this.ask(label,args));
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme', false);
    this.unsubscribe=this.controller.subscribeShell((state:ShellState)=>{this.state=state;});
    this.state=this.controller.shellProperties();
    void this.controller.initialize();
  }
  aboutToDisappear(): void { RuntimeHealth.current=undefined;EngineDocuments.select=readEngineReport;EngineDocuments.save=saveHealthFile;this.prompt?.close();this.finishDecision(false);this.unsubscribe?.(); }
  onBackPress(): boolean { return this.controller.back(); }
  // Dedicated Previewer synthetic input, exact light tokens from existing bitmap fixture.
  private longImagePalette():LongImagePaletteInput{return {paperArgb:0xFFFFFFFF,inkArgb:0xFF1A1A19,secondaryArgb:0xFF555450,questionArgb:0xFFF0EFEC,userLabel:'我',imagesOmitted:(count:number):string=>'未包含图片：'+count+' 张'};}
  @State private preferredVp:number=W.DefaultListWidth;
  build() {
    Column() {
      if(this.thinkingRequests>0){
        Text('Fixture requests: '+String(this.thinkingRequests)).id('pang-thinking-fixture-request-count')
          .fontSize(12).width('100%').height(20).textAlign(TextAlign.Center)
      }
      PangShellWorkspace({controller:this.controller,preview:true,preferredVp:this.preferredVp,
        onResizeEnd:(width:number)=>{this.preferredVp=width;},readLongImagePreviewFixturePalette:()=>this.longImagePalette()}).layoutWeight(1)
    }.width('100%').height('100%')
  }
}
