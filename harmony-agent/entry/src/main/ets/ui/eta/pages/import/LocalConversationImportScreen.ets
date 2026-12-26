// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/backup/ExternalChatPreviewSheet.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Local ArkUI adaptation of picker, preview and confirmation; text-only batch append, not Android ZIP import.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { FoundationController, ShellState, emptyShellState } from '../../../../core/foundation/controller';
import { CHAT_LIMITS } from '../../../../core/conversations';
import { ConversationImportSource, ImportTextPreview, ImportTextConversation, previewSelectedConversationJson } from '../../../../core/import/conversationPreview';
import { planLocalTextImport } from '../../../../core/import/localConversationImport';
import { chooseLocalConversationJson } from '../../../../platform/LocalConversationJsonPicker';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../../core/eta/tokens';
import { MiuixScaffoldPage } from '../../components/MiuixScaffoldPage';

@Component
export struct LocalConversationImportScreen {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  onBack:()=>void=()=>{};
  @State private source:ConversationImportSource='chatgpt';
  @State private preview:ImportTextPreview|undefined=undefined;
  @State private selecting:boolean=false;
  @State private saving:boolean=false;
  @State private eligible:boolean=false;
  @State private status:ResourceStr='';
  @State private problem:ResourceStr='';
  private generation:number=0;
  private disposed:boolean=false;
  aboutToAppear():void{this.disposed=false;}
  aboutToDisappear():void{
    this.disposed=true;this.generation++;this.preview=undefined;this.eligible=false;
  }
  private current(token:number):boolean{return !this.disposed&&this.generation===token;}
  private invalidate():void{
    this.generation++;this.preview=undefined;this.eligible=false;this.selecting=false;this.status='';this.problem='';
  }
  private selectSource(source:ConversationImportSource):void{
    if(this.selecting||this.saving||this.source===source)return;
    this.invalidate();this.source=source;
  }
  private async pick():Promise<void>{
    if(this.selecting||this.saving||this.disposed)return;
    this.invalidate();const token=this.generation,format=this.source;
    this.selecting=true;
    try{
      const raw=await chooseLocalConversationJson(this.getUIContext().getHostContext() as common.UIAbilityContext,()=>this.current(token));
      if(!this.current(token))return;
      if(raw===null){this.status=$r('app.string.pang_import_cancelled');return;}
      const preview=previewSelectedConversationJson(raw,format);
      this.preview=preview;
      try{planLocalTextImport(preview,CHAT_LIMITS);this.eligible=true;}
      catch(_){this.problem=$r('app.string.pang_import_incompatible');}
    }catch(_){
      if(this.current(token))this.problem=$r('app.string.pang_import_read_failed');
    }finally{if(this.current(token))this.selecting=false;}
  }
  private async save(token:number,preview:ImportTextPreview):Promise<void>{
    if(!this.current(token)||this.saving||!this.eligible||!this.controller||!this.state.ready||this.state.busy)return;
    this.saving=true;this.problem='';this.status='';
    try{
      const count=await this.controller.ports.chats.appendImportedText(preview,true);
      if(this.current(token)){
        this.preview=undefined;this.eligible=false;
        this.status=$r('app.string.pang_import_saved',count);
      }
    }catch(_){
      // No raw body, URI, path, or platform error is placed in logs.
      if(this.current(token))this.problem=$r('app.string.pang_import_save_failed');
    }finally{if(this.current(token))this.saving=false;}
  }
  private confirm():void{
    const preview=this.preview,token=this.generation;
    if(!preview||!this.eligible||this.selecting||this.saving||!this.controller||!this.state.ready||this.state.busy)return;
    this.getUIContext().showAlertDialog({title:$r('app.string.pang_import_confirm_title'),
      message:$r('app.string.pang_import_confirm_message',preview.counts.conversations),
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>{}},
      secondaryButton:{value:$r('app.string.pang_import_append'),action:()=>{void this.save(token,preview);}}});
  }
  @Builder private sourceButton(value:ConversationImportSource,label:ResourceStr){
    Button({type:ButtonType.Normal}){Text(label).fontSize(F.Body1)
      .fontColor($r('app.color.miuix_on_surface')).width('100%').textAlign(TextAlign.Center)}
      .width('100%').constraintSize({minHeight:S.Dp44})
      .backgroundColor(this.source===value?$r('app.color.miuix_secondary_container'):$r('app.color.miuix_secondary'))
      .enabled(!this.selecting&&!this.saving).onClick(()=>this.selectSource(value))
  }
  @Builder private card(c:ImportTextConversation){
    Column({space:S.Dp8}){
      Text(c.title).fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface')).width('100%')
      Text($r('app.string.pang_import_message_count',c.messages.length)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      if(c.messages.length){Text(c.messages[0].text.slice(0,180)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface')).width('100%').maxLines(4).textOverflow({overflow:TextOverflow.Ellipsis})}
    }.width('100%').padding(S.Dp12).borderRadius(S.Dp12).backgroundColor($r('app.color.miuix_secondary'))
  }
  @Builder private content(){
    Column({space:S.Dp12}){
      Text($r('app.string.pang_import_intro')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).width('100%')
      this.sourceButton('chatgpt','ChatGPT JSON')
      this.sourceButton('claude','Claude JSON')
      this.sourceButton('pang','PANG JSON (v6)')
      Button($r('app.string.pang_import_choose')).width('100%').constraintSize({minHeight:S.Dp44})
        .enabled(!this.selecting&&!this.saving).onClick(()=>{void this.pick();})
      if(this.preview){
        Text($r('app.string.pang_import_summary',this.preview.counts.conversations,this.preview.counts.messages,this.preview.counts.omitted))
          .fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface')).width('100%')
        Text($r('app.string.pang_import_preview_hint')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
        ForEach(this.preview.conversations.slice(0,50),(c:ImportTextConversation)=>{this.card(c)},(c:ImportTextConversation)=>c.candidateId+'-'+this.generation)
        Button($r('app.string.pang_import_append')).width('100%').constraintSize({minHeight:S.Dp44})
          .enabled(this.eligible&&!this.selecting&&!this.saving&&this.state.ready&&!this.state.busy).onClick(()=>this.confirm())
        Button($r('app.string.action_cancel')).width('100%').constraintSize({minHeight:S.Dp44})
          .enabled(!this.saving).onClick(()=>this.invalidate())
      }
      if(this.status){Text(this.status).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface')).width('100%')}
      if(this.problem){Text(this.problem).fontSize(F.Body2).fontColor($r('app.color.miuix_error')).width('100%')}
    }.width('100%').padding(S.Dp16).alignItems(HorizontalAlign.Start)
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.pang_import_title'),alignContentTop:true,
      blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',
      content:():void=>{this.content();},onBack:():void=>{if(!this.saving){this.invalidate();this.onBack();}}})
  }
}
