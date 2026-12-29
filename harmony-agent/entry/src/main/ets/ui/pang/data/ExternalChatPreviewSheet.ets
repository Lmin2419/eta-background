// Ported from ui/screens/backup/ExternalChatPreviewSheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { i18n } from '@kit.LocalizationKit';
import { common } from '@kit.AbilityKit';
import { backupFailure } from '../../../core/pang/data/backupFailure';
import { FoundationController } from '../../../core/foundation/controller';
import { ETA_TEXT_IMPORT } from '../../../core/conversations';
import { ImportTextPreview, ImportTextConversation } from '../../../core/import/conversationPreview';
import { combineTextPages, selectLocalTextImport } from '../../../core/import/localConversationImport';
import { externalProblem } from '../../../core/import/externalChatArchive';
import { chooseLocalConversationJson } from '../../../platform/LocalConversationJsonPicker';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';

type PickerState='idle'|'reading'|'ready'|'writing'|'failed';

class ChatItems implements IDataSource {
  readonly entries:ImportTextConversation[];
  constructor(rows:readonly ImportTextConversation[]){
    this.entries=rows.filter(row=>row.messages.length>0).sort((a,b)=>
      (b.updatedAt??b.createdAt??0)-(a.updatedAt??a.createdAt??0));
  }
  totalCount():number{return this.entries.length;}
  getData(index:number):ImportTextConversation{return this.entries[index];}
  // The data snapshot is immutable for the lifetime of the visible list.
  registerDataChangeListener(_listener:DataChangeListener):void{}
  unregisterDataChangeListener(_listener:DataChangeListener):void{}
}

@Component
export struct ExternalChatPreviewSheet {
  controller:FoundationController|undefined=undefined;
  @Prop available:boolean=false;
  @Prop viewport:number=0;
  onActive:(active:boolean)=>void=()=>{};
  onReceipt:(imported:number,known:number)=>void=()=>{};
  @State private phase:PickerState='idle';
  @State private problem:ResourceStr='';
  @State private selected:Set<string>=new Set<string>();
  @State private done:number=0;
  @State private visible:boolean=false;
  private epoch:number=0;
  private preview:ImportTextPreview|undefined=undefined;
  private items:ChatItems=new ChatItems([]);
  private mounted:boolean=false;
  aboutToAppear():void{this.mounted=true;}
  aboutToDisappear():void{this.mounted=false;this.release();}
  private release():void{
    this.epoch++;
    this.visible=false;
    this.preview=undefined;
    this.selected=new Set<string>();
    this.items=new ChatItems([]);
    this.phase='idle';
    this.problem='';
    if(this.mounted)this.onActive(false);
  }
  private current(ticket:number):boolean{return this.mounted&&ticket===this.epoch;}
  private failed(error:Error):void{
    const kind=externalProblem(error);
    this.problem=kind==='unknown'?$r('app.string.external_chat_preview_unknown'):
      kind==='limit'?$r('app.string.external_chat_preview_limit'):
      kind==='invalid'?$r('app.string.external_chat_preview_invalid'):$r('app.string.external_chat_preview_unreadable');
    this.controller?.log('app','external.preview',kind);
    this.phase='failed';
  }
  private async open():Promise<void>{
    if(!this.mounted||!this.available||this.phase!=='idle')return;
    this.onActive(true);
    const ticket=++this.epoch;
    this.phase='reading';
    try{
      const fixture=this.controller?.ports.backup?.previewExternalDocument;
      const pending=fixture?fixture():chooseLocalConversationJson(
        this.getUIContext().getHostContext() as common.UIAbilityContext,()=>this.current(ticket),false,'auto');
      this.visible=true;
      const pages=await pending;
      if(!this.current(ticket))return;
      if(!pages){this.release();return;}
      this.preview=combineTextPages(pages);
      this.items=new ChatItems(this.preview.conversations);
      this.selected=new Set<string>(this.items.entries.map(row=>row.candidateId));
      this.phase='ready';
    }catch(error){
      if(this.current(ticket))this.failed(error as Error);
    }
  }
  private toggle(id:string):void{
    if(this.phase!=='ready')return;
    const next=new Set<string>(this.selected);
    if(next.has(id))next.delete(id);else next.add(id);
    this.selected=next;
  }
  private all():boolean{return this.items.totalCount()>0&&this.selected.size===this.items.totalCount();}
  private async append():Promise<void>{
    if(!this.preview||!this.controller||this.phase!=='ready'||this.selected.size===0)return;
    const ticket=this.epoch;
    this.phase='writing';this.done=0;
    try{
      const chosen=selectLocalTextImport(this.preview,Array.from(this.selected),ETA_TEXT_IMPORT);
      const count=await this.controller.appendExternalChats(chosen,(done:number)=>{
        if(this.current(ticket))this.done=done;
      });
      if(!this.current(ticket))return;
      this.release();
      this.onReceipt(count,chosen.conversations.length-count);
    }catch(error){
      if(!this.current(ticket))return;
      this.controller?.log('app','external.append','Write failed');
      const reason=backupFailure(error);
      this.problem=reason==='active'?$r('app.string.ui_misc_backup_stop_active_runs'):
        reason==='persistence'?$r('app.string.ui_misc_backup_wait_persistence'):
          reason==='runtime'?$r('app.string.ui_misc_backup_runtime_unavailable'):$r('app.string.external_chat_import_failed');
      this.phase='failed';
    }
  }
  private date(row:ImportTextConversation):string{
    const stamp=row.updatedAt??row.createdAt;
    if(stamp===undefined)return '';
    const value=new Date(stamp);
    let locale=this.controller?.ports.language?.()||'default';
    if(!locale||locale==='default'){
      try{locale=i18n.System.getSystemLanguage()||'zh';}catch(_){locale='zh';}
    }
    if(locale.startsWith('en')){
      return ' · '+new Intl.DateTimeFormat('en-US',{year:'numeric',month:'short',day:'numeric'}).format(value);
    }
    return ' · '+new Intl.DateTimeFormat(locale.startsWith('zh-Hant')?'zh-TW':'zh-CN',{year:'numeric',month:'long',day:'numeric'}).format(value);
  }
  @Builder private item(row:ImportTextConversation){
    Row({space:12}){
      Column({space:2}){
        Text(row.title||$r('app.string.external_chat_preview_untitled')).fontSize(17).lineHeight('24fp')
          .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        Text(){
          Span($r('app.plural.external_chat_preview_item',row.messages.length,row.externalSource==='claude'?'Claude':'ChatGPT',row.messages.length))
          Span(this.date(row))
        }.fontSize(T.Footnote).lineHeight('20fp').fontColor($r('app.color.pang_text_secondary'))
      }.alignItems(HorizontalAlign.Start).layoutWeight(1)
      Stack(){
        if(this.selected.has(row.candidateId)){
          Image($r('app.media.ic_rounded_check')).width(17).height(17).fillColor($r('app.color.pang_surface'))
        }
      }.width(26).height(26).borderRadius(13).backgroundColor(this.selected.has(row.candidateId)?
        $r('app.color.pang_text_primary'):$r('app.color.pang_outline_strong')).accessibilityLevel('no')
    }.padding({left:20,right:20,top:10,bottom:10}).width('100%')
      .id('external-'+row.candidateId).accessibilityRole(AccessibilityRoleType.CHECKBOX).accessibilityGroup(true).accessibilitySelected(this.selected.has(row.candidateId))
      .onClick(()=>this.toggle(row.candidateId))
  }
  @Builder private choices(){
    Column(){
      Row(){
        Text(){
          Span($r('app.plural.external_chat_preview_count',this.items.totalCount(),this.items.totalCount()))
          if((this.preview?.unreadable??0)>0){Span($r('app.string.external_chat_import_unreadable',this.preview?.unreadable??0))}
        }.fontSize(T.Footnote).layoutWeight(1).fontColor($r('app.color.pang_text_secondary')).id('external-preview-count')
        Button(this.all()?$r('app.string.page_select_none_ba20eb'):$r('app.string.page_select_all_3e44b2'))
          .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary')).id('external-toggle-all')
          .enabled(this.items.totalCount()>0).onClick(()=>{
            this.selected=this.all()?new Set<string>():new Set<string>(this.items.entries.map(row=>row.candidateId));
          })
      }.width('100%').constraintSize({minHeight:43}).padding({left:20,right:8})
      List(){
        LazyForEach(this.items,(row:ImportTextConversation)=>{
          ListItem(){this.item(row)}
        },(row:ImportTextConversation)=>row.candidateId)
      }.width('100%').layoutWeight(1).id('external-preview-list')
      Row(){
        Button(this.selected.size?$r('app.plural.external_chat_import_confirm',this.selected.size,this.selected.size):
          $r('app.string.external_chat_import_pick')).width('100%').constraintSize({minHeight:44})
          .id('external-confirm').enabled(this.selected.size>0).onClick(()=>{void this.append();})
          .backgroundColor($r('app.color.pang_text_primary')).fontColor($r('app.color.pang_surface'))
      }.width('100%').padding({left:20,right:20,top:8,bottom:12})
    }.width('100%').height(this.viewport*.66)
  }
  @Builder private body(){
    Column(){
      Row().width(40).height(4).borderRadius(2).backgroundColor($r('app.color.pang_outline_strong')).margin({top:10})
      Stack({alignContent:Alignment.End}){
        Text($r('app.string.external_chat_preview_title')).fontSize(17).fontWeight(600).letterSpacing('-0.36fp').lineHeight('24fp')
          .fontColor($r('app.color.pang_text_primary')).width('100%').textAlign(TextAlign.Center).padding({left:44,right:44})
        if(this.phase!=='writing'){
          Button({type:ButtonType.Circle}){
            Image($r('app.media.ic_rounded_close')).width(16).height(16).fillColor($r('app.color.pang_text_primary'))
          }.width(32).height(32).margin({right:6}).backgroundColor($r('app.color.pang_surface_sunken'))
            .id('external-close').accessibilityText($r('app.string.action_cancel')).onClick(()=>this.release())
        }
      }.constraintSize({minHeight:64}).width('100%')

      Text($r('app.string.external_chat_preview_notice')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        .lineHeight('20fp').width('100%').padding({left:20,right:20,top:6,bottom:12})
      if(this.phase==='ready'){this.choices()}
      else if(this.phase==='failed'){
        Text(this.problem).fontSize(T.RowTitle).fontColor($r('app.color.pang_danger')).padding(20).id('external-problem')
      }else if(this.phase==='writing'||this.phase==='reading'){
        Row({space:12}){
          LoadingProgress().width(24).height(24)
          Text(this.phase==='writing'?$r('app.string.external_chat_import_progress',this.done,this.selected.size):
            $r('app.string.external_chat_preview_loading')).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_secondary'))
        }.padding(20)
      }
    }.width('100%').constraintSize({minHeight:this.phase==='ready'?Math.max(0,this.viewport-56):0})
      .justifyContent(FlexAlign.Start)
  }
  @Builder private importIcon(){EtaPreferenceIcon({icon:$r('app.media.pang_symbol_chat')})}
  build(){
    Column(){
      EtaArrowPreference({controlId:'external-pick',title:$r('app.string.external_chat_preview_title'),
        summary:$r('app.string.external_chat_preview_entry_summary'),hasLeading:true,
        startAction:()=>{this.importIcon();},
        isEnabled:this.available&&this.phase==='idle',onAction:()=>{void this.open();}})
    }.width('100%').bindSheet(this.visible,this.body,{
      height:SheetSize.FIT_CONTENT,showClose:false,backgroundColor:$r('app.color.miuix_surface'),
      onWillDismiss:(action:DismissSheetAction)=>{
        if(this.phase!=='writing'){this.release();action.dismiss();}
      }
    })
  }
}
