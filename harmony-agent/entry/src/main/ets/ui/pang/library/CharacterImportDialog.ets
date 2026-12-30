// CharacterImportDialog.kt, CharacterCardImportMessages.kt and CharacterLibraryScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { window } from '@kit.ArkUI';
import { FoundationController } from '../../../core/foundation/controller';
import { LocalRole } from '../../../core/role/localRoleLibrary';
import { CardEncoding,CardPreview,CompatibilityNote,cardExcerpt,linkLimit,previewCharacterJson,previewCharacterLink } from '../../../core/pang/library/characterCodec';
import { CharacterFile,prepareCharacterFile,importCharacter } from '../../../core/pang/library/characterFiles';
import { readQrImage } from '../../../platform/OfflineQrReader';
import { NativeCardEncoding,CharacterPictures } from '../../../platform/CharacterFiles';
import { PangTypography as T,PangSpacing as G } from '../../../core/eta/pangTokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { MiuixDialogActions } from '../../eta/components/EtaDialogs';

function importMessage(code:string):Resource{
  if(code==='CARD_QR_MISSING')return $r('app.string.role_qr_missing');
  if(code==='CARD_QR_FOREIGN')return $r('app.string.role_qr_foreign');
  if(code==='CARD_LINK_INVALID')return $r('app.string.role_link_invalid');
  if(code==='CARD_LINK_TOO_LARGE')return $r('app.string.role_link_large');
  if(code==='CARD_V3_INVALID')return $r('app.string.character_import_error_v3_invalid');
  if(code==='CARD_METADATA_MISSING')return $r('app.string.character_import_error_metadata_missing');
  if(code==='CARD_INVALID_JSON')return $r('app.string.character_import_error_invalid_json');
  if(code==='CARD_TOO_LARGE')return $r('app.string.character_import_error_too_large');
  if(code==='CARD_INVALID_UTF8')return $r('app.string.character_import_error_invalid_utf8');
  if(code==='CARD_UNSUPPORTED_SPEC')return $r('app.string.character_import_error_unsupported_spec');
  if(code==='CARD_INVALID_PNG')return $r('app.string.character_import_error_invalid_png');
  if(code==='CARD_INVALID_DATA')return $r('app.string.character_import_error_invalid_data');
  return $r('app.string.character_error_import_generic');
}
export function compatibilityText(note:CompatibilityNote):Resource{
  if(note.issue==='macros')return $r('app.string.card_note_macros');
  if(note.issue==='html')return $r('app.string.card_note_html');
  if(note.issue==='regex')return $r('app.string.card_note_regex');
  if(note.issue==='script')return $r('app.string.card_note_script');
  if(note.issue==='depth')return $r('app.string.card_note_depth');
  if(note.issue==='assets')return $r('app.string.card_note_assets');
  if(note.issue==='group')return $r('app.string.card_note_group_greetings');
  return $r('app.string.card_note_worldbook',note.count);
}
@Component
export struct CharacterImportActions {
  controller:FoundationController|undefined=undefined;
  @Prop isEnabled:boolean=true;
  @Prop names:string[]=[];
  @Prop @Watch('chooseTile') selection:number=0;
  private chooseTile():void{if(this.isEnabled&&this.selection>0)void this.choose();}
  onImported:(row:LocalRole,records:LocalRole[])=>void=()=>{};
  onError:(message:Resource)=>void=()=>{};
  private encoding:CardEncoding=new NativeCardEncoding();
  aboutToAppear():void{
    if(this.controller?.ports.characterEncoding)this.encoding=this.controller.ports.characterEncoding;
  }
  private file:CharacterFile|undefined=undefined;
  private version:number=0;
  @State private card:CardPreview|undefined=undefined;
  @State private problem:Resource|undefined=undefined;
  @State private waiting:boolean=false;
  @State private saving:boolean=false;
  @State private visible:boolean=false;
  @State private reading:boolean=false;
  @State private draft:string='';
  @State private maximum:number=320;
  aboutToDisappear():void{this.version++;this.file=undefined;this.card=undefined;this.draft='';}
  private present(file?:CharacterFile):void{
    this.maximum=320;
    try{
      const ui=this.getUIContext(),name=ui.getWindowName();
      if(name){
        const height=ui.px2vp(window.findWindow(name).getWindowProperties().windowRect.height);
        if(Number.isFinite(height)&&height>0)this.maximum=Math.min(320,height*0.42);
      }
    }catch(_){}
    this.reading=false;this.problem=undefined;this.draft='';
    this.file=file;this.card=file?.card;this.visible=true;
  }
  private close():void{
    this.version++;this.waiting=false;this.visible=false;
  }
  private release():void{
    if(this.visible)return;
    this.file=undefined;this.card=undefined;this.problem=undefined;this.draft='';this.reading=false;
  }
  private async choose():Promise<void>{
    const chooseFile=this.controller?.ports.pickCharacterFile;
    if(!chooseFile||this.waiting||this.saving)return;
    const version=++this.version;
    this.waiting=true;
    try{
      const input=await chooseFile();
      if(input===undefined||version!==this.version)return;
      // A document provider may supply already-decoded JSON. Parse it once,
      // keeping binary input on the strict UTF-8, PNG and image path.
      const preview:CharacterFile=typeof input==='string'?{card:previewCharacterJson(input)}:
        await prepareCharacterFile(input,this.encoding,readQrImage);
      if(version===this.version)this.present(preview);
    }catch(error){
      this.controller?.log('storage','character.card.read');
      if(version===this.version)this.onError(importMessage((error as Error)?.message||''));
    }finally{if(version===this.version)this.waiting=false;}
  }
  private previewLink():void{
    if(!this.draft.trim()||this.draft.length>linkLimit)return;
    try{
      const selected:CharacterFile={card:previewCharacterLink(this.draft,this.encoding)};
      this.present(selected);
    }catch(error){
      this.controller?.log('storage','character.card.link');
      this.problem=importMessage((error as Error)?.message||'');
    }
  }
  private async save():Promise<void>{
    const file=this.file,controller=this.controller,repo=controller?.ports.localRoles;
    if(!controller||!repo||!file||this.saving)return;
    const version=this.version;
    this.saving=true;this.problem=undefined;
    try{
      const pictures=new CharacterPictures(this.getUIContext().getHostContext() as common.UIAbilityContext,controller.ports.attachments);
      const saved=await importCharacter(file,repo,pictures);
      if(version!==this.version)return;
      this.saving=false;this.close();this.onImported(saved.record,saved.display);
    }catch(error){
      controller.log('storage','character.card.import');
      if(version===this.version)this.problem=importMessage((error as Error)?.message||'');
    }finally{if(version===this.version)this.saving=false;}
  }
  @Builder private hint(text:ResourceStr,key:string){
    Text(text).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').width('100%')
      .fontColor($r('app.color.pang_text_secondary')).id(key)
  }
  @Builder private info(card:CardPreview){
    Scroll(){
      Column({space:6}){
        Text(card.name).fontSize(T.Headline).fontWeight(FontWeight.Medium).width('100%')
          .fontColor($r('app.color.pang_text_primary')).id('card-import-name')
        this.hint(card.creator.trim()?$r('app.string.card_import_byline',card.format,cardExcerpt(card.creator,128)):card.format,'card-import-format')
        if(card.description.trim()){
          Text(cardExcerpt(card.description,480)).fontSize(T.Subhead).width('100%')
            .fontColor($r('app.color.pang_text_primary')).id('card-import-description')
          if(card.description.length>480){
            EtaTextButton({text:$r('app.string.character_greeting_read_full'),controlId:'card-import-read',onAction:()=>{this.reading=true;}})
          }
        }
        if(this.names.includes(card.name)){this.hint($r('app.string.card_import_same_name'),'card-import-same-name')}
        if(card.warnings.length){
          Text($r('app.string.character_detail_compatibility_title')).fontSize(T.Subhead).width('100%')
            .fontColor($r('app.color.pang_text_primary')).id('card-import-compatibility')
          ForEach(card.warnings,(note:CompatibilityNote)=>{
            this.hint(compatibilityText(note),'card-import-'+note.issue)
          },(note:CompatibilityNote)=>note.issue)
        }
      }.width('100%').alignItems(HorizontalAlign.Start)
    }.width('100%').constraintSize({maxHeight:this.maximum}).id('card-import-info')
  }
  @Builder private sheet(){
    Column({space:G.Lg}){
      Text(this.reading?$r('app.string.character_section_description'):this.card?$r('app.string.card_import_preview'):$r('app.string.role_link_import'))
        .fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).id('card-import-title')
      if(this.reading&&this.card){
        Scroll(){
          Text(this.card.description).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
            .copyOption(CopyOptions.LocalDevice).id('card-import-full')
        }.width('100%').constraintSize({maxHeight:this.maximum})
        EtaTextButton({text:$r('app.string.action_close'),controlId:'card-import-finish-read',onAction:()=>{this.reading=false;}})
      }else{
        if(this.card){this.info(this.card)}
        else{
          this.hint($r('app.string.role_link_paste'),'card-link-hint')
          TextArea({text:this.draft}).width('100%').minLines(2).maxLines(4).fontSize(T.Body).id('card-link-draft')
            .enableAutoFill(false).onChange((text:string)=>{
              this.draft=text.trim().slice(0,linkLimit+1);
              this.problem=this.draft.length>linkLimit?$r('app.string.role_link_large'):undefined;
            })
        }
        if(this.problem){
          Text(this.problem).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_danger')).id('card-import-error')
        }
        MiuixDialogActions({cancelId:'card-import-cancel',confirmId:this.card?'card-import-save':'card-link-preview',
          confirmText:this.card?$r('app.string.action_import'):$r('app.string.role_link_preview'),
          cancelEnabled:!this.saving,confirmEnabled:!this.saving&&(!!this.card||!!this.draft&&this.draft.length<=linkLimit),
          onCancel:()=>this.close(),onConfirm:()=>{if(this.card)void this.save();else this.previewLink();}})
      }
    }.width('100%').padding({left:G.Xl,right:G.Xl,top:G.Xl,bottom:G.Xl}).id('card-import-sheet')
  }
  @State private menuOpen:boolean=false;
  @Builder private choices(){
    Column(){
      Row({space:12}){
        Image($r('app.media.ic_rounded_file_upload')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
        Text($r('app.string.character_action_import_card')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      }.padding({left:16,right:16}).constraintSize({minHeight:48}).id('character-import-file')
        .onClick(()=>{this.menuOpen=false;void this.choose();})
      Row({space:12}){
        Image($r('app.media.pang_link_import')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
        Text($r('app.string.role_link_import')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      }.padding({left:16,right:16}).constraintSize({minHeight:48}).id('character-import-link')
        .onClick(()=>{this.menuOpen=false;this.present();})
    }.alignItems(HorizontalAlign.Start)
  }
  build(){
    Row(){
      if(this.waiting){LoadingProgress().width(24).height(24).id('card-import-progress')}
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_more_horiz')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))
      }.width(48).height(48).padding(0).backgroundColor(Color.Transparent).id('character-import-more')
        .enabled(this.isEnabled&&!this.waiting&&!this.saving).accessibilityText($r('app.string.action_more'))
        .onClick(()=>{this.menuOpen=true;})
        .bindMenu(this.menuOpen,this.choices,{backgroundColor:$r('app.color.pang_surface'),
          onDisappear:()=>{this.menuOpen=false;}})
        .bindSheet($$this.visible,this.sheet,{height:SheetSize.FIT_CONTENT,showClose:false,
          backgroundColor:$r('app.color.pang_surface'),onDisappear:()=>this.release(),
          onWillDismiss:(action:DismissSheetAction)=>{
            if(this.reading){this.reading=false;return;}
            if(!this.saving){this.close();action.dismiss();}
          }})
    }
  }
}
