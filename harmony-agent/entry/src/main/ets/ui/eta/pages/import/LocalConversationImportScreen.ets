// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/backup/ExternalChatPreviewSheet.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Local ArkUI adaptation of picker, preview and confirmation; text-only append from selected JSON or Android-compatible conversation ZIP.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { FoundationController, ShellState, emptyShellState } from '../../../../core/foundation/controller';
import { ETA_TEXT_IMPORT } from '../../../../core/conversations';
import { ConversationImportSource, ImportTextPreview, ImportTextConversation, previewSelectedConversationJson } from '../../../../core/import/conversationPreview';
import { combineTextPages, planLocalTextImport, selectLocalTextImport } from '../../../../core/import/localConversationImport';
import { externalChatPages } from '../../../../core/import/externalChatArchive';
import { chooseLocalConversationJson } from '../../../../platform/LocalConversationJsonPicker';
import { EtaComponentSizes as S } from '../../../../core/eta/tokens';
import { PangSpacing as P, PangShapes as R, PangTypography as T } from '../../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../components/MiuixScaffoldPage';
import { EtaCheckboxPreference } from '../../components/EtaSelectionPreferences';
import { EtaTextButton } from '../../components/EtaControls';

@Component
export struct LocalConversationImportScreen {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  onBack:()=>void=()=>{};
  attachCanLeave:(check:()=>boolean)=>()=>void=(_check:()=>boolean)=>()=>{};
  private releaseCanLeave:()=>void=()=>{};
  @State private source:ConversationImportSource='chatgpt';
  private batches:ImportTextPreview[]=[];
  @State private batch:number=0;
  @State private preview:ImportTextPreview|undefined=undefined;
  @State private selecting:boolean=false;
  @State private saving:boolean=false;
  @State private eligible:boolean=false;
  @State private selectedIds:string[]=[];
  @State private status:ResourceStr='';
  @State private problem:ResourceStr='';
  private generation:number=0;
  private selectionRevision:number=0;
  private confirmedRevision:number=-1;
  private confirmedPreview:ImportTextPreview|undefined=undefined;
  private disposed:boolean=false;
  aboutToAppear():void{this.disposed=false;this.releaseCanLeave=this.attachCanLeave(()=>!this.saving);}
  aboutToDisappear():void{
    this.disposed=true;this.releaseCanLeave();this.releaseCanLeave=()=>{};this.generation++;this.selectionRevision++;this.confirmedPreview=undefined;this.batches=[];this.batch=0;this.preview=undefined;this.selectedIds=[];this.eligible=false;
  }
  private current(token:number):boolean{return !this.disposed&&this.generation===token;}
  private invalidate():void{
    this.generation++;this.selectionRevision++;this.confirmedPreview=undefined;this.batches=[];this.batch=0;this.preview=undefined;this.selectedIds=[];this.eligible=false;this.selecting=false;this.status='';this.problem='';
  }
  private selectSource(source:ConversationImportSource):void{
    if(this.selecting||this.saving||this.source===source)return;
    this.invalidate();this.source=source;
  }
  private async pick(archive:boolean=false):Promise<void>{
    if(archive&&this.source==='pang')return;
    if(this.selecting||this.saving||this.disposed)return;
    this.invalidate();const token=this.generation,format=this.source;
    this.selecting=true;
    try{
      const testInput=this.controller?.ports.testOnlyLocalImportInput;
      const textDocument=this.controller?.ports.backup?.previewTextDocument;
      const raw=!archive&&testInput?await testInput(format,()=>this.current(token)):
        !archive&&format==='pang'&&textDocument?await textDocument():
        await chooseLocalConversationJson(this.getUIContext().getHostContext() as common.UIAbilityContext,()=>this.current(token),archive,format);
      if(!this.current(token))return;
      if(raw===null){this.status=$r('app.string.pang_import_cancelled');return;}
      this.batches=typeof raw!=='string'?raw:format==='pang'?[previewSelectedConversationJson(raw,format)]:externalChatPages(raw,format,ETA_TEXT_IMPORT);
      const preview=combineTextPages(this.batches);
      this.preview=preview;
      try{planLocalTextImport(preview,ETA_TEXT_IMPORT);this.selectedIds=preview.conversations.map(c=>c.candidateId);this.eligible=true;}
      catch(_){this.problem=$r('app.string.pang_import_incompatible');}
    }catch(_){
      if(this.current(token))this.problem=$r('app.string.pang_import_read_failed');
    }finally{if(this.current(token))this.selecting=false;}
  }
  private changeBatch(index:number):void{
    const preview=this.batches[index];
    if(!preview||this.selecting||this.saving||this.disposed)return;
    this.generation++;this.selectionRevision++;this.confirmedPreview=undefined;
    this.batch=index;
  }
  private setSelected(id:string,checked:boolean):void{
    if(!this.preview||!this.eligible||this.selecting||this.saving||!this.preview.conversations.some(c=>c.candidateId===id))return;
    if(checked===this.selectedIds.includes(id))return;
    this.selectedIds=checked?[...this.selectedIds,id]:this.selectedIds.filter(x=>x!==id);this.selectionRevision++;
  }
  private toggleAll():void{
    if(!this.preview||!this.eligible||this.selecting||this.saving)return;
    this.selectedIds=this.selectedIds.length===this.preview.conversations.length?[]:this.preview.conversations.map(c=>c.candidateId);
    this.selectionRevision++;
  }
  private async save(token:number,preview:ImportTextPreview):Promise<void>{
    if(!this.current(token)||this.selectionRevision!==this.confirmedRevision||this.confirmedPreview!==preview||this.saving||!this.eligible||!this.controller||!this.state.ready||this.state.busy)return;
    this.confirmedPreview=undefined;this.saving=true;this.problem='';this.status='';
    try{
      const count=await this.controller.ports.chats.appendImportedText(preview,true);
      if(this.current(token)){
        this.batches=[];this.batch=0;this.preview=undefined;this.selectedIds=[];this.selectionRevision++;this.eligible=false;
        this.status=$r('app.string.pang_import_saved',count);
      }
    }catch(_){
      // No raw body, URI, path, or platform error is placed in logs.
      if(this.current(token))this.problem=$r('app.string.pang_import_save_failed');
    }finally{if(this.current(token))this.saving=false;}
  }
  private confirm():void{
    const sourcePreview=this.preview,token=this.generation;
    if(!sourcePreview||!this.selectedIds.length||!this.eligible||this.selecting||this.saving||!this.controller||!this.state.ready||this.state.busy)return;
    let preview:ImportTextPreview;
    try{preview=selectLocalTextImport(sourcePreview,this.selectedIds,ETA_TEXT_IMPORT);}
    catch(_){this.problem=$r('app.string.pang_import_incompatible');return;}
    this.confirmedPreview=preview;this.confirmedRevision=this.selectionRevision;
    this.getUIContext().showAlertDialog({title:$r('app.string.pang_import_confirm_title'),
      message:$r('app.string.pang_import_confirm_message',preview.counts.conversations),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.pang_import_append'),fontColor:$r('app.color.miuix_primary'),action:()=>{void this.save(token,preview);}}});
  }
  @Builder private sourceButton(value:ConversationImportSource,label:ResourceStr){
    Button({type:ButtonType.Normal}){
      Row({space:P.Sm}){
        Text(label).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        Image(this.source===value?$r('app.media.ic_rounded_check'):$r('app.media.ic_rounded_radio_button_unchecked'))
          .width(S.Dp20).height(S.Dp20).fillColor(this.source===value?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
          .accessibilityLevel('no')
      }.width('100%')
    }.width('100%').constraintSize({minHeight:P.MinTouchTarget})
      .padding({left:P.Lg,right:P.Lg,top:P.Sm,bottom:P.Sm}).borderRadius(R.Md)
      .backgroundColor(this.source===value?$r('app.color.pang_surface_raised'):$r('app.color.pang_surface'))
      .border({width:S.Dp1,color:this.source===value?$r('app.color.pang_outline_strong'):$r('app.color.pang_outline')})
      .accessibilityRole(AccessibilityRoleType.RADIO).accessibilitySelected(this.source===value)
      .enabled(!this.selecting&&!this.saving).onClick(()=>this.selectSource(value))
  }
  @Builder private card(c:ImportTextConversation){
    Column({space:P.Sm}){
      if(this.eligible){
        EtaCheckboxPreference({title:c.title,checkboxAtStart:true,checked:this.selectedIds.includes(c.candidateId),
          isEnabled:!this.selecting&&!this.saving,onCheckedChange:(checked:boolean)=>this.setSelected(c.candidateId,checked)})
      }else{
        Text(c.title).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary')).width('100%')
      }
      Text($r('app.string.pang_import_message_count',c.messages.length)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      if(c.messages.length){Text(c.messages[0].text.slice(0,180)).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).width('100%').maxLines(4).textOverflow({overflow:TextOverflow.Ellipsis})}
    }.width('100%').padding(P.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
  }
  @Builder private content(){
    Column({space:P.Lg}){
      Text($r('app.string.pang_import_intro')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      Column({space:P.Sm}){
        this.sourceButton('chatgpt','ChatGPT JSON')
        this.sourceButton('claude','Claude JSON')
        this.sourceButton('pang','PANG JSON (v6)')
      }.width('100%')
      Row({space:P.Sm}){
        Button({type:ButtonType.Normal}){
          Text($r('app.string.pang_import_choose')).fontSize(T.Body)
            .fontColor(this.selecting||this.saving?$r('app.color.pang_text_tertiary'):$r('app.color.pang_on_primary_button')).textAlign(TextAlign.Center)
        }.layoutWeight(1).constraintSize({minHeight:P.MinTouchTarget})
          .padding({left:P.Lg,right:P.Lg,top:P.Sm,bottom:P.Sm}).borderRadius(R.Xl)
          .backgroundColor(this.selecting||this.saving?$r('app.color.pang_surface_sunken'):$r('app.color.pang_primary_button'))
          .enabled(!this.selecting&&!this.saving).onClick(()=>{void this.pick();})
        if(this.source!=='pang'){
          EtaTextButton({controlId:'pang-import-external-zip',text:'ZIP',isEnabled:!this.selecting&&!this.saving,
            onAction:()=>{void this.pick(true);}})
        }
      }.width('100%')
      if(this.preview){
        if(this.batches.length>1){
          Row({space:P.Sm}){
            EtaTextButton({controlId:'pang-import-previous',text:$r('app.string.doc_previous'),isEnabled:this.batch>0&&!this.saving,
              onAction:()=>this.changeBatch(this.batch-1)})
            Text($r('app.string.longimage39_page',this.batch+1,this.batches.length)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
            EtaTextButton({controlId:'pang-import-next',text:$r('app.string.doc_next'),isEnabled:this.batch+1<this.batches.length&&!this.saving,
              onAction:()=>this.changeBatch(this.batch+1)})
          }.width('100%').justifyContent(FlexAlign.Center)
          if(this.eligible){
            Text($r('app.string.pang_import_selected_all_pages',this.selectedIds.length,this.preview.counts.conversations))
              .fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).width('100%')
          }
        }
        Text($r('app.string.pang_import_summary',this.preview.counts.conversations,this.preview.counts.messages,this.preview.counts.omitted))
          .fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).width('100%')
        Text($r('app.string.pang_import_preview_hint')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
        if(this.eligible){
          EtaTextButton({controlId:'pang-import-select-all-none',text:this.selectedIds.length===this.preview.conversations.length?$r('app.string.page_select_none_ba20eb'):$r('app.string.page_select_all_3e44b2'),
            isEnabled:!this.selecting&&!this.saving,onAction:()=>this.toggleAll()})
        }
        ForEach(this.batches[this.batch].conversations.slice(),(c:ImportTextConversation)=>{this.card(c)},(c:ImportTextConversation)=>c.candidateId+'-'+this.generation)
        Button({type:ButtonType.Normal}){
          Text($r('app.string.pang_import_append')).fontSize(T.Body).textAlign(TextAlign.Center)
            .fontColor(this.eligible&&this.selectedIds.length>0&&!this.selecting&&!this.saving&&this.state.ready&&!this.state.busy?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_tertiary'))
        }.width('100%').constraintSize({minHeight:P.MinTouchTarget}).borderRadius(R.Xl)
          .padding({left:P.Lg,right:P.Lg,top:P.Sm,bottom:P.Sm})
          .backgroundColor(this.eligible&&this.selectedIds.length>0&&!this.selecting&&!this.saving&&this.state.ready&&!this.state.busy?$r('app.color.pang_primary_button'):$r('app.color.pang_surface_sunken'))
          .enabled(this.eligible&&this.selectedIds.length>0&&!this.selecting&&!this.saving&&this.state.ready&&!this.state.busy).onClick(()=>this.confirm())
        Button({type:ButtonType.Normal}){
          Text($r('app.string.action_cancel')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
        }.width('100%').constraintSize({minHeight:P.MinTouchTarget}).borderRadius(R.Xl)
          .padding({left:P.Lg,right:P.Lg,top:P.Sm,bottom:P.Sm}).backgroundColor($r('app.color.pang_surface_raised'))
          .enabled(!this.saving).onClick(()=>this.invalidate())
      }
      if(this.status){Text(this.status).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).width('100%')}
      if(this.problem){Text(this.problem).fontSize(T.Subhead).fontColor($r('app.color.pang_danger')).width('100%')}
    }.width('100%').padding(P.Lg).alignItems(HorizontalAlign.Start)
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.pang_import_title'),alignContentTop:true,
      blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',
      content:():void=>{this.content();},onBack:():void=>{if(!this.saving){this.invalidate();this.onBack();}}})
  }
}
