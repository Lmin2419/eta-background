// Android CharacterLibraryScreen/CharacterPortraitCard/CharacterHero/CharacterEditorScreen @ bc970716.
import { HeroCard,describeRole } from '../../../core/pang/library/characterHero';
import { settingText } from '../shell/SettingText';
import { StoryPersona,defaultPersona,notebook } from '../../../core/pang/library/story';
import { CharacterGreetings,greetingLabel } from './CharacterGreetings';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { CharacterDraft,CharacterField,editCharacter,writeCharacter } from '../../../core/pang/library/characterDraft';
import { defaultCharacter } from '../../../core/pang/library/defaultCharacter';
import { EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { CardFormat } from '../../../core/pang/library/characterExport';
import { saveCharacter } from '../../../platform/CharacterExport';
import { CharacterQrPreference } from './CharacterQrPreference';
import { CharacterSharePreference } from './CharacterSharePreference';
import { CompatibilityNote,compatibility,parseCharacter } from '../../../core/pang/library/characterCodec';
import { roleCard,roleNameProblem } from '../../../core/role/localRoleLibrary';
import { MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { CharacterImportActions,compatibilityText } from './CharacterImportDialog';
import { CharacterEditorFields,CharacterFieldPage } from './CharacterEditorFields';
import { BookDraft, editBook, firstLine, writeBook } from '../../../core/pang/library/worldbook';
import { CharacterWorldbookEditor, CharacterBookFieldPage, CharacterFormField } from './CharacterWorldbookEditor';
import { FoundationController } from '../../../core/foundation/controller';
import { roleThumbnail,discardPortrait,duplicatePortrait } from '../../../core/role/rolePortrait';
import { common } from '@kit.AbilityKit';
import { EtaFrameLoop } from '../../../platform/EtaFrameLoop';
import { i18n } from '@kit.LocalizationKit';
import { LocalRole,PangLocalRoleRepository,validLocalRoleDraft,copyLocalRole } from '../../../core/role/localRoleLibrary';
import { characterCompactTitle,CharacterTile,CharacterTileRow,characterTags,characterColumns,characterMonogram,characterMonogramColor,characterMonogramFont,characterTileRows,filteredLocalCharacters,characterDuplicateCopyName } from '../../../core/pang/library/characterPresentation';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
@Component
export struct PangCharacterScreen {
 repository:PangLocalRoleRepository|null=null;
 controller:FoundationController|undefined=undefined;
 route:string='';
 roleId:string='';
 @Prop @Watch('routeChanged') activeRoute:boolean=true;
 @State @Watch('refreshHero') private usePersona:boolean=true;
 @State private profile:HeroCard=describeRole();
 @State private greetingIndex:number=0;
 @State private warnings:CompatibilityNote[]=[];
 @State private expandedWarnings:boolean=false;
 private warningCount():string{
   const count=this.warnings.length;
   try{
     const manager=this.getUIContext().getHostContext()?.resourceManager;
     return manager?.getIntPluralStringValueSync($r('app.plural.character_detail_compatibility_summary').id,count,count)||String(count);
   }catch(_){return String(count);}
 }

 @State private readingGreeting:number=-1;
 @State private importSelection:number=0;
 private async restoreDefault():Promise<void>{
   const repository=this.repository,version=this.generation;
   if(!repository||this.busy||!this.available)return;
   this.busy=true;this.notice=null;
   try{
     const saved=await repository.save(defaultCharacter(),null);
     if(version===this.generation){this.records=saved.display;this.query='';}
   }catch(_){
     this.controller?.log('storage','character.default.restore');
     if(version===this.generation)this.notice=$r('app.string.character_error_restore_default');
   }finally{if(version===this.generation)this.busy=false;}
 }
 @State private persona:StoryPersona=notebook(undefined).persona;
 private defaultUserName():string{
   return settingText(this.getUIContext(),'character_default_user_name');
 }
 private refreshHero():void{
   const role=this.selected;
   if(!role||role.id!==this.profile.id){this.greetingIndex=0;this.expandedWarnings=false;}
   try{this.warnings=role?compatibility(parseCharacter(roleCard(role))):[];}
   catch(_){this.warnings=[];this.controller?.log('storage','character.compatibility');}
   try{
     this.profile=describeRole(role,this.usePersona?this.persona:defaultPersona(this.defaultUserName()));
     if(this.greetingIndex>=this.profile.greetings.length)this.greetingIndex=0;
   }catch(_){
     this.controller?.log('storage','character.details.expand');
     this.profile=describeRole();
     this.notice=$r('app.string.pang_role_failed');
   }
 }
 private read(index:number):void{this.readingGreeting=index;this.reading=true;}
 private async changeAvatar():Promise<void>{
   const shelf=this.controller?.ports.attachments,repo=this.repository,current=this.selected;
   if(!shelf||!repo||!current||this.busy||this.editing||!this.activeRoute)return;
   const token=this.generation,owner='role_'+current.id;
   this.busy=true;this.notice=null;
   let chosen='';
   try{
     if(shelf.portrait)chosen=await shelf.portrait(owner);
     else{
       const keys=await shelf.select(owner,'image');
       chosen=keys[0]||'';
       for(const extra of keys.slice(1))await discardPortrait(shelf,current.id,extra);
     }
     if(!chosen||token!==this.generation||!this.activeRoute)return;
     const saved=await repo.save({name:current.name,description:current.description,avatarKey:chosen},current);
     const previous=current.avatarKey;
     if(previous!==chosen)this.removeUnused(current.id,previous);
     chosen='';
     if(token===this.generation){this.selected=saved.record;this.records=saved.display;}
   }catch(_){
     this.controller?.log('storage',chosen?'character.portrait.save':'character.portrait.choose');
     if(token===this.generation)this.notice=$r('app.string.character_error_change_avatar');
   }finally{
     if(chosen&&chosen!==current.avatarKey)await discardPortrait(shelf,current.id,chosen);
     if(token===this.generation)this.busy=false;
   }
 }
 private routeChanged():void{
   if(!this.activeRoute)return;
   this.releaseBack();this.releaseBack=this.registerBack(()=>this.consumeBack());
   if(this.route==='Characters'||this.route==='CharacterDetail')void this.load();
 }
 private async startChat():Promise<void>{
   if(this.busy||!this.selected||!this.controller)return;
   const token=this.generation,role=copyLocalRole(this.selected),persona=this.usePersona,index=this.greetingIndex;
   this.busy=true;this.notice=null;
   try{
     // Render the busy button before replacing the stacked library pages with chat.
     await new Promise<void>(resolve=>{
       const frame=new EtaFrameLoop(this.getUIContext(),()=>{resolve();return false;});
       frame.start();
     });
     if(token!==this.generation||!this.activeRoute)return;
     const ok=await this.controller.startCharacterChat(role,persona,index,persona?'':this.defaultUserName());
     if(!ok&&token===this.generation)this.notice=$r('app.string.character_error_start_conversation');
   }finally{if(token===this.generation)this.busy=false;}
 }
 onBack:()=>void=()=>{};
 registerBack:(handler:()=>boolean)=>()=>void=(_handler:()=>boolean)=>()=>{};
 private releaseBack:()=>void=()=>{};
 @StorageLink('darkTheme') dark:boolean=false;
 @Prop language:string='';
 @State private records:LocalRole[]=[];
 @State @Watch('refreshHero') private selected:LocalRole|null=null;
 private pageScroller:Scroller=new Scroller();
 // The editor uses Android preference rows even when a load is retried.
 @State private editing:boolean=false;
 @Provide('pangSettingsRows49') private settingsRows:boolean=true;
 @State private descriptionEditing:boolean=false;
 @State private reading:boolean=false;
 @State private name:string='';
 @State private description:string='';
 @State private portraitKey:string='';
 @State private card:CharacterDraft=editCharacter();
 @State private cardField:CharacterField|undefined=undefined;
 @State private advanced:boolean=false;
 @State private book:BookDraft=editBook();
 @State private bookField:string='';
 @State private bookEntry:number=-1;
 private portraitId:string='';
 private savingPortrait:boolean=false;
 private rawDraft:string|undefined=undefined;
 private startPortrait():void{
   // A cancelled, untouched editor must not consume an identifier.
   this.bookField='';this.bookEntry=-1;
   this.cardField=undefined;this.advanced=false;
   this.rawDraft=this.selected?roleCard(this.selected):undefined;
   if(!this.selected){
     try{
       const name=this.getUIContext().getHostContext()?.resourceManager.getStringSync($r('app.string.character_draft_default_name').id);
       if(name?.trim())this.rawDraft=JSON.stringify(parseCharacter(JSON.stringify({name:name})));
     }catch(_){this.controller?.log('app','character.draft.default');}
   }
   // Like Android, the initial card has a name but the user's name field
   // remains blank and must be filled before save.
   this.card=editCharacter(this.rawDraft);
   this.book=editBook(this.rawDraft);
   this.portraitId=this.selected?.id||'';
   this.portraitKey=this.selected?.avatarKey||'';
 }
 private thumbnail(id:string,key:string|undefined):string{
   return roleThumbnail(this.controller?.ports.attachments,id,key);
 }
 private removeUnused(id:string,key:string|undefined):void{
   if(!key||this.controller?.ports.chats.snapshot().conversations.some(c=>c.story?.characterId===id&&c.story.avatarKey===key))return;
   void discardPortrait(this.controller?.ports.attachments,id,key);
 }
 private replacePortrait(key:string):void{
   if(this.portraitKey&&this.portraitKey!==key&&this.portraitKey!==this.selected?.avatarKey)
     void discardPortrait(this.controller?.ports.attachments,this.portraitId,this.portraitKey);
   this.portraitKey=key;
 }
 private async pickPortrait():Promise<void>{
   const shelf=this.controller?.ports.attachments,token=this.generation;
   if(this.busy||!this.editing||!this.repository||!shelf?.portrait)return;
   this.busy=true;this.notice=null;
   try{
     if(!this.portraitId)this.portraitId=this.repository.reserveId();
     const id=this.portraitId;
     const key=await shelf.portrait('role_'+id);
     if(!key)return;
     if(token!==this.generation||id!==this.portraitId||!this.editing||!this.activeRoute){
       await discardPortrait(shelf,id,key);return;
     }
     this.replacePortrait(key);
   }catch(_){
     this.controller?.log('storage','character.editor.portrait');
     if(token===this.generation)this.notice=$r('app.string.character_error_change_avatar');
   }
   finally{if(token===this.generation)this.busy=false;}
 }
 @State private busy:boolean=false;
 @State private available:boolean=false;
 @State private confirmingDelete:boolean=false;
 @State private notice:Resource|null=null;
 @State private query:string='';
 @State private measuredWidth:number=0;
 @State private fontScale:number=1;
 private generation:number=0;
 aboutToAppear():void{this.settingsRows=this.route!=='CharacterDetail';this.generation++;this.releaseBack=this.registerBack(()=>this.consumeBack());this.refreshScale();void this.load();}
 aboutToDisappear():void{if(this.editing&&!this.savingPortrait)this.replacePortrait('');this.releaseBack();this.releaseBack=()=>{};this.generation++;this.records=[];this.selected=null;this.name='';this.description='';this.editing=false;this.descriptionEditing=false;this.reading=false;this.confirmingDelete=false;this.available=false;this.notice=null;this.busy=false;this.query='';}
 private refreshScale():void{
   try{
     const ui=this.getUIContext(),scale=ui.px2vp(ui.fp2px(16))/16;
     if(Number.isFinite(scale)&&scale>0&&scale!==this.fontScale)this.fontScale=scale;
   }catch(_){}
 }
 @State private focusedSearch:boolean=false;
 private resetSearch():void{
   this.query='';this.focusedSearch=false;
   this.getUIContext().getFocusController().clearFocus();
 }
 private async load():Promise<void>{
  if(this.busy)return;
  const repository=this.repository,token=this.generation;
  // Keep previously committed cards in place while returning from a child page.
  this.busy=true;this.notice=null;
  try{
   if(!repository)throw Error('not available');
   if(this.route==='Characters')await repository.ensureDefaultCharacter();
   const records=await repository.list(true);
   const notes=await repository.notes();
   if(token!==this.generation)return;
   if(this.route==='Characters'&&this.available&&this.records.length>records.length){
     this.notice=$r('app.string.pang_role_removed');
   }
   this.persona=notes.persona;this.records=records;this.available=true;
 if(this.route==='CharacterEditor'||this.route==='CharacterDetail'){
   const current=this.selected?.id||this.roleId;
   this.selected=current?records.find(r=>r.id===current)||null:null;
   if(current&&!this.selected)throw Error('role unavailable');
   if(this.route==='CharacterEditor'&&!this.editing){
     this.startPortrait();this.name=this.selected?.name||'';this.description=this.selected?.description||'';this.editing=true;
   }
 }}catch(_){
   const detail=this.route==='CharacterDetail',editor=this.route==='CharacterEditor';
   this.controller?.log('storage',detail?'character.detail.load':editor?'character.editor.load':'character.library.read');
   if(token===this.generation){
     this.available=false;
     const message=detail?$r('app.string.character_error_load_detail'):editor?$r('app.string.character_error_load_editor'):$r('app.string.character_error_load_library');
     this.notice=message;
     if(detail||editor)this.outcome(message);
   }
 }finally{if(token===this.generation)this.busy=false;}}
 private choose(record:LocalRole):void{if(this.busy||!this.available)return;if(this.route==='Characters'&&this.controller){this.controller.openLinePage('CharacterDetail',record.id);return;}this.selected=copyLocalRole(record);this.notice=null;}
 private startEdit(record:LocalRole|null):void{if(!this.available||this.busy)return;if(this.route==='Characters'&&this.controller&&!record){this.controller.openLinePage('CharacterEditor');return;}this.selected=record?copyLocalRole(record):null;this.startPortrait();this.name=record?.name??'';this.description=record?.description??'';this.confirmingDelete=false;this.editing=true;this.descriptionEditing=false;this.reading=false;this.notice=null;}
 private cancelEdit():void{if(this.busy)return;this.replacePortrait('');this.name='';this.description='';this.editing=false;this.descriptionEditing=false;this.notice=null;}
 private consumeBack():boolean{if(this.busy)return true;if(this.cardField){this.cardField=undefined;return true;}if(this.bookField){this.bookField='';return true;}if(this.confirmingDelete){this.confirmingDelete=false;return true;}if(this.descriptionEditing){this.descriptionEditing=false;return true;}if(this.reading){this.reading=false;return true;}if(this.editing){if(this.route==='CharacterEditor'&&!this.selected)return false;this.cancelEdit();return true;}if(this.route==='CharacterEditor'||this.route==='CharacterDetail')return false;if(this.selected){this.selected=null;this.notice=null;return true;}return false;}
 private back():void{if(!this.consumeBack())this.onBack();}
 private async save():Promise<void>{
  if(this.busy||!this.repository||!this.editing||this.descriptionEditing||!validLocalRoleDraft({name:this.name,description:this.description}))return;
  const token=this.generation,previous=this.selected?.avatarKey,id=this.portraitId,key=this.portraitKey;
  this.busy=true;this.savingPortrait=true;this.notice=null;
  try{
    const original=this.rawDraft;
    const edited=writeCharacter(original,this.card);
    const cardJson=this.book.dirty?writeBook(edited,this.book):edited;
    const saved=await this.repository.save({name:this.name,description:this.description,avatarKey:key,cardJson},this.selected,id);
    if(previous!==key)this.removeUnused(id,previous);
    if(token!==this.generation)return;
    // 编辑和详情共用脚手架。只在保存成功后回到详情顶部，失败保留填写位置。
    this.pageScroller.scrollTo({xOffset:0,yOffset:0,animation:false});
    this.records=saved.display;this.selected=saved.record;this.name='';this.description='';this.editing=false;
    this.descriptionEditing=false;this.notice=$r('app.string.pang_role_saved');
  }catch(error){
    const code=(error as Error)?.message||'',limit=code==='CARD_TOO_LARGE',invalid=code.startsWith('WORLDBOOK_');
    this.controller?.log('storage','character.card.save',limit?'limit':invalid?'worldbook':'write');
    if(token===this.generation)this.notice=limit?$r('app.string.world_reason_limit'):
      invalid?$r('app.string.character_error_invalid_worldbook'):$r('app.string.character_error_save');
    else if(previous!==key)void discardPortrait(this.controller?.ports.attachments,id,key);
  }finally{this.savingPortrait=false;if(token===this.generation)this.busy=false;}
 }
 private async toggleFavorite(record:LocalRole):Promise<void>{
  if(this.busy||!this.available||!this.repository||this.editing||this.reading||this.confirmingDelete||
    (this.selected!==null&&this.selected.id!==record.id))return;
  const token=this.generation;this.busy=true;this.notice=null;
  try{
   const saved=await this.repository.toggleFavorite(record);
   if(token!==this.generation)return;
   this.records=saved.display;
   if(this.selected?.id===saved.record.id)this.selected=saved.record;
  }catch(_){this.controller?.log('storage','character.favorite');if(token===this.generation)this.notice=$r('app.string.character_error_favorite');}
  finally{if(token===this.generation)this.busy=false;}
 }
 private async duplicate():Promise<void>{
  if(this.busy||!this.available||!this.selected||!this.repository)return;
  const token=this.generation;this.busy=true;this.notice=null;
  try{
   let nativeName='';
   try{nativeName=this.getUIContext().getHostContext()!.resourceManager.getStringSync($r('app.string.character_duplicate_name').id,this.selected.name)||'';}catch(_){}
   let locale=this.language;
   // Use the actual configured language; for follow-system, consult the platform.
   // The isolated Previewer fixture supplies the locale it visibly renders.
   if(!locale||locale==='default'){try{locale=i18n.System.getSystemLanguage()||'';}catch(_){locale='';}}
   const name=characterDuplicateCopyName(this.selected.name,locale,nativeName);
   if(name===null)throw Error('role copy name missing');
   const copied=await duplicatePortrait(this.repository,this.controller?.ports.attachments,this.selected,name,this.repository?.reserveId()||'');
   if(token!==this.generation)return;
   this.records=copied.display;this.selected=copied.record;
  }catch(_){this.controller?.log('storage','character.duplicate');if(token===this.generation)this.notice=$r('app.string.character_error_duplicate');}
  finally{if(token===this.generation)this.busy=false;}
 }
 private async remove():Promise<void>{
  if(!this.confirmingDelete||this.busy||!this.selected||!this.repository)return;
  const token=this.generation,removed=this.selected;
  this.busy=true;this.notice=null;
  try{
   const records=await this.repository.remove(removed,true,true);
   this.removeUnused(removed.id,removed.avatarKey);
   if(token!==this.generation)return;
   this.confirmingDelete=false;
   const pages=this.controller?.navigation.linePages.snapshot()||[];
   if(this.activeRoute&&this.route==='CharacterDetail'&&pages[pages.length-2]?.name==='Characters'){
     // Pop the detail route itself. Drawing a second library inside the detail page
     // would leave a stale back target and discard the library's current search.
     this.busy=false;this.onBack();return;
   }
   this.records=records;this.selected=null;this.notice=$r('app.string.pang_role_removed');
  }catch(_){
   this.controller?.log('storage','character.delete');
   if(token===this.generation)this.notice=$r('app.string.character_error_delete');
 }finally{if(token===this.generation)this.busy=false;}}
 private pageTitle():ResourceStr{if(this.descriptionEditing)return $r('app.string.character_field_description_label');if(this.reading)return this.readingGreeting>=0?greetingLabel(this.readingGreeting):$r('app.string.character_section_description');if(this.route==='CharacterEditor'&&!this.available)return this.roleId?$r('app.string.character_action_edit'):$r('app.string.character_action_create');if(this.editing)return this.selected?$r('app.string.character_action_edit'):$r('app.string.character_action_create');if(this.selected)return '';return $r('app.string.character_library_title');}
 private columns():number{return characterColumns(this.measuredWidth,this.fontScale);}
 private cardWidth():number{return this.measuredWidth>0?(this.measuredWidth-(this.columns()-1)*12)/this.columns():160;}
 @Builder private topActions(){if(!this.editing&&!this.selected&&this.route!=='CharacterEditor'){
   Row(){
     Button({type:ButtonType.Circle}){Image($r('app.media.pang_symbol_add')).width(22).height(22).id(this.available&&!this.records.length?'character-create-empty':'character-create-icon').fillColor($r('app.color.pang_text_primary'))}.width(48).height(48).padding(0).backgroundColor(Color.Transparent).accessibilityText($r('app.string.character_action_create')).id('character-create-top').enabled(this.available&&!this.busy).onClick(()=>{this.startEdit(null);})
     if(this.controller?.ports.pickCharacterFile){
       CharacterImportActions({controller:this.controller,selection:this.importSelection,isEnabled:this.available&&!this.busy,
         names:this.records.map((row:LocalRole)=>row.name),
         onError:(message:Resource)=>{this.notice=message;},
         onImported:(record:LocalRole,rows:LocalRole[])=>{
           this.records=rows;this.notice=null;this.query='';
           if(this.activeRoute&&!this.controller?.openLinePage('CharacterDetail',record.id))this.selected=record;
         }})
     }
   }.borderRadius(24).backgroundColor($r('app.color.pang_surface'))
 }
 else if(this.descriptionEditing){Button($r('app.string.action_done')).height(44).fontSize(T.Subhead).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button')).id('character-description-done').enabled(!this.busy).onClick(()=>{this.descriptionEditing=false;})}
 else if(this.editing){Button({type:ButtonType.Normal}){Image($r('app.media.ic_rounded_check')).width(24).height(24).fillColor(validLocalRoleDraft({name:this.name,description:this.description})&&!this.busy?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))}.width(44).height(44).backgroundColor(Color.Transparent).enabled(!this.busy&&validLocalRoleDraft({name:this.name,description:this.description})).accessibilityText($r('app.string.character_action_save')).id('character-save-top').onClick(()=>{void this.save();})}
 else if(this.notice&&this.detailsVisible()&&!this.confirmingDelete){
   Text(this.notice).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).maxLines(2)
     .constraintSize({maxWidth:'75%'}).textOverflow({overflow:TextOverflow.Ellipsis})
 }}
 @Builder private portraitCaption(record:LocalRole,tags:string[]){
   Column({space:6}){
     Blank().layoutWeight(1)
     Text(record.name).fontSize(T.Body).fontWeight(600).lineHeight(T.BodyLineHeight+'fp').fontColor(Color.White)
       .width('100%').maxLines(tags.length?1:2).textOverflow({overflow:TextOverflow.Ellipsis})
     if(tags.length){
       Row({space:4}){
         ForEach(tags.slice(0,2),(tag:string,index:number)=>{
           Text(tag).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor(Color.White)
             .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
             .padding({left:8,right:8,top:2,bottom:2}).borderRadius(100)
             .backgroundColor($r('app.color.pang_portrait_tag')).id('character-portrait-tag-'+record.id+'-'+String(index))
         },(tag:string,index:number)=>String(index)+tag)
       }.width('100%').clip(true)
     }
   }.width('100%').height('100%').alignItems(HorizontalAlign.Start).padding(12)
 }
 @Builder private portrait(record:LocalRole){Stack({alignContent:Alignment.TopEnd}){
   // The portrait action and favorite action are sibling hit targets: star taps
   // must never open the record. The center retains the existing card action ID.
   Stack({alignContent:Alignment.Center}){
     // Android's large display glyphs use nonlinear scaling. Keep the
     // monogram graphic separate from the fully scalable caption below.
     Text(characterMonogram(record.name)).fontSize(characterMonogramFont(this.cardWidth(),this.fontScale))
       .maxFontScale(1.05).translate({y:5}).fontWeight(FontWeight.Medium)
       .fontColor(this.dark?$r('app.color.pang_text_primary'):Color.White).maxLines(1)
     if(record.avatarKey){Image(this.thumbnail(record.id,record.avatarKey)).width('100%').height('100%').objectFit(ImageFit.Cover).id('character-portrait-'+record.id)}
     this.portraitCaption(record,characterTags(record))
   }.width('100%').height('100%').accessibilityText(record.name).id('character-card-'+record.id).enabled(!this.busy).onClick(()=>{this.choose(record);})
   Button({type:ButtonType.Circle}){
     Row(){Image(record.favorite===true?$r('app.media.ic_rounded_star'):$r('app.media.ic_rounded_star_outline')).width(16).height(16).fillColor(record.favorite===true?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))}.width(28).height(28).justifyContent(FlexAlign.Center).borderRadius(14).backgroundColor($r('app.color.pang_surface_raised'))
   }.width(48).height(48).padding(0).margin({top:6,right:6}).backgroundColor(Color.Transparent).enabled(!this.busy).accessibilityText(record.favorite===true?$r('app.string.character_action_unfavorite'):$r('app.string.character_action_favorite')).id('character-grid-favorite-'+record.id).onClick(()=>{void this.toggleFavorite(record);})
  }.layoutWeight(1).aspectRatio(2/3).borderRadius(20).backgroundColor(characterMonogramColor(record.name,this.dark)).clip(true)}
 @Builder private addTile(){
   Column(){
     Column({space:S.Md}){
       Row(){Image($r('app.media.pang_symbol_add')).width(24).height(24).fillColor($r('app.color.pang_text_primary'))}
         .width(48).height(48).justifyContent(FlexAlign.Center).borderRadius(24).backgroundColor($r('app.color.pang_surface_sunken'))
       Text($r('app.string.character_action_new')).fontSize(T.Subhead).fontWeight(FontWeight.Medium)
         .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
     }.layoutWeight(1).width('100%').justifyContent(FlexAlign.Center)
       .enabled(!this.busy).id('character-add-tile').onClick(()=>{this.startEdit(null);})
     if(this.controller?.ports.pickCharacterFile){
       Divider().strokeWidth(0.5).color($r('app.color.pang_control_fill'))
       Row({space:6}){
         Image($r('app.media.ic_rounded_file_upload')).width(16).height(16).fillColor($r('app.color.pang_text_secondary'))
         Text($r('app.string.character_action_import_card')).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
           .fontColor($r('app.color.pang_text_secondary')).flexShrink(1)
       }.width('100%').padding({top:14,bottom:14}).justifyContent(FlexAlign.Center)
         .id('character-import-tile').enabled(!this.busy).onClick(()=>{this.importSelection++;})
     }
   }.layoutWeight(1).aspectRatio(2/3).backgroundColor($r('app.color.pang_surface')).borderRadius(20)
     .border({width:0.5,color:$r('app.color.pang_surface_sunken')})
 }
 @Builder private grid(){Column({space:12}){
    ForEach(characterTileRows(this.records,this.query,this.columns()),(row:CharacterTileRow)=>{Row({space:12}){ForEach(row.tiles,(tile:CharacterTile)=>{if(tile.kind==='create'){this.addTile()}else if(tile.record){this.portrait(tile.record)}else{Blank().layoutWeight(1)}},(tile:CharacterTile)=>tile.key)}.width('100%')},(row:CharacterTileRow)=>row.key+':'+this.columns().toString())
  }.width('100%')}
 @Builder private empty(){
   Column({space:S.Md}){
     Image(this.records.length?$r('app.media.ic_rounded_search_off'):$r('app.media.ic_rounded_theater_comedy'))
       .width(56).height(56).fillColor($r('app.color.pang_text_secondary'))
     Text(this.records.length?$r('app.string.character_library_no_results_title'):$r('app.string.character_library_empty_title'))
       .fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
     if(this.records.length){
       EtaTextButton({controlId:'character-clear-search',text:$r('app.string.eta_clear_search'),onAction:()=>{this.query='';}})
     }else{
       EtaTextButton({controlId:'character-restore',text:$r('app.string.character_action_restore_default'),
         isEnabled:!this.busy,onAction:()=>{void this.restoreDefault();}})
     }
   }.width('100%').padding(32)
 }
 @Builder private identityIcon(){
   EtaPreferenceIcon({icon:$r('app.media.ic_rounded_face'),optical:true,color:$r('app.color.pang_text_secondary')})
 }
 @Builder private loadingLibrary(){
   Row({space:S.Md}){
     ForEach([0,1,2,3].slice(0,this.columns()),(_index:number)=>{
       Row(){}.layoutWeight(1).aspectRatio(2/3).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(20)
     },(index:number)=>String(index))
   }.width('100%').accessibilityText($r('app.string.list_loading')).id('character-loading')
 }
 @Builder private library(){
   Row({space:8}){
     Row({space:8}){
       Image($r('app.media.pang_symbol_search')).width(20).height(20).fillColor($r('app.color.pang_text_tertiary'))
         .accessibilityLevel('no').id('character-search-icon')
       TextInput({placeholder:$r('app.string.character_library_search_hint'),text:this.query})
         .fontSize(T.Subhead).placeholderFont({size:T.Subhead}).placeholderColor($r('app.color.pang_text_tertiary'))
         .backgroundColor(Color.Transparent).padding(0).layoutWeight(1)
         .height(Math.max(44,20+T.SubheadLineHeight*this.fontScale)).id('character-search')
         .enterKeyType(EnterKeyType.Search).onChange((v:string)=>{this.query=v;})
         .onFocus(()=>{this.focusedSearch=true;}).onBlur(()=>{this.focusedSearch=false;})
       if(this.query){
         Button({type:ButtonType.Circle}){
           Image($r('app.media.ic_rounded_close')).width(20).height(20).fillColor($r('app.color.pang_text_tertiary'))
         }.padding(0).backgroundColor(Color.Transparent).width(44).height(44).id('character-search-clear')
          .accessibilityText($r('app.string.eta_clear_search')).onClick(()=>{this.query='';})
       }
     }.layoutWeight(1).padding({left:14,right:4}).backgroundColor($r('app.color.pang_character_search')).borderRadius(R.Xl)
     if(this.focusedSearch){
       EtaTextButton({controlId:'character-search-cancel',ghost:true,text:$r('app.string.action_cancel'),onAction:()=>this.resetSearch()})
     }
   }.width('100%').onAreaChange((_old,area)=>{const width=Number(area.width);if(Number.isFinite(width)&&width>0&&width!==this.measuredWidth)this.measuredWidth=width;this.refreshScale()})
   // Measure the stable search row first. Never flash a guessed two-column grid.
   if(this.measuredWidth>0){
     if(this.available){
       if(filteredLocalCharacters(this.records,this.query).length===0){this.empty()}else{this.grid()}
     }else if(this.busy){
       this.loadingLibrary()
     }else{
       Text($r('app.string.character_error_load_library')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
       EtaTextButton({text:$r('app.string.pang_role_retry'),controlId:'character-load-again',onAction:()=>{void this.load();}})
     }
     if(this.controller){
       Column(){
         Text($r('app.string.character_library_section_mine')).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
           .padding({top:S.Xs,bottom:6,left:S.Lg,right:S.Lg}).fontColor($r('app.color.pang_text_secondary')).width('100%')
         Column(){
           EtaArrowPreference({controlId:'character-persona-entry',title:$r('app.string.character_persona_title'),
             summary:$r('app.string.character_persona_entry_summary'),hasLeading:true,startAction:()=>{this.identityIcon();},
             onAction:()=>{this.controller?.openLinePage('CharacterPersona');}})
         }.width('100%').padding({top:1,bottom:1}).id('character-persona-group').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true)
       }.width('100%')
     }
   }
 }
 @Builder private profileRow(label:Resource,action:()=>void,destructive:boolean=false){Row(){Text(label).fontSize(T.Body).fontColor(destructive?$r('app.color.pang_danger'):$r('app.color.pang_text_primary')).layoutWeight(1);if(!destructive){Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))}}.width('100%').constraintSize({minHeight:48}).padding({left:16,right:16,top:8,bottom:8}).enabled(!this.busy).onClick(action)}
 // Do not pass the selected record as a positional @Builder argument:
 // ArkUI captures it once. A copy changes selected while staying on the detail page.
 // The visible name, monogram and color must update with the actual action target.
 @Builder private avatar(){
   if(this.selected){
     Stack({alignContent:Alignment.BottomEnd}){
       Stack(){
         Text(characterMonogram(this.selected.name)).fontSize(132*0.42/Math.max(1,this.fontScale)).fontWeight(FontWeight.Medium)
           .fontColor(this.dark?$r('app.color.pang_text_primary'):Color.White)
         if(this.selected.avatarKey){
           Image(this.thumbnail(this.selected.id,this.selected.avatarKey)).width(132).height(198)
             .objectFit(ImageFit.Cover).id('character-hero-portrait')
         }
       }.width(132).height(198).borderRadius(R.Lg).backgroundColor(characterMonogramColor(this.selected.name,this.dark))
         .clip(true).id('character-avatar')
       if(this.controller?.ports.attachments){
         Button({type:ButtonType.Normal}){
           Image($r('app.media.ic_rounded_photo_camera')).width(18).height(18).fillColor($r('app.color.pang_text_primary'))
         }.width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).borderRadius(18).backgroundColor($r('app.color.pang_surface'))
           .border({width:0.5,color:$r('app.color.pang_control_fill')}).offset({x:10,y:10}).enabled(!this.busy)
           .accessibilityText($r('app.string.character_action_change_avatar')).id('character-change-avatar')
           .onClick(()=>{void this.changeAvatar();})
       }
     }
   }
 }
 // A 100% child participates in Stack measurement, which used to grow the
 // entire hero to the viewport when a portrait was attached. Draw the backdrop
 // only after measuring the content so avatar changes never move the pager.
 @Builder private heroBackground(){
   if(this.selected?.avatarKey){
     Stack(){
       Image(this.thumbnail(this.selected.id,this.selected.avatarKey)).width('100%').height('100%')
         .objectFit(ImageFit.Cover).blur(56).opacity(0.4).accessibilityLevel('no')
       Column(){}.width('100%').height('100%')
         .linearGradient({direction:GradientDirection.Bottom,colors:[[$r('app.color.pang_grouped_canvas'),0],[Color.Transparent,0.18],
           [Color.Transparent,0.6],[$r('app.color.pang_grouped_canvas'),1]]}).accessibilityLevel('no')
     }.width('100%').height('100%')
   }
 }
 @Builder private hero(){
   if(this.selected){
       Column(){
         this.avatar()
         Row(){
           Text(this.selected.name).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
             .textAlign(TextAlign.Center).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
             .constraintSize({maxWidth:'80%'}).id('character-detail-name')
           Button({type:ButtonType.Circle}){
             Image(this.selected.favorite===true?$r('app.media.ic_rounded_star'):$r('app.media.ic_rounded_star_outline'))
               .width(S.Xl).height(S.Xl).fillColor(this.selected.favorite===true?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))
           }.width(S.MinTouchTarget).height(S.MinTouchTarget).backgroundColor(Color.Transparent).enabled(!this.busy)
             .accessibilityText(this.selected.favorite===true?$r('app.string.character_action_unfavorite'):$r('app.string.character_action_favorite'))
             .id('character-detail-favorite').onClick(()=>{if(this.selected)void this.toggleFavorite(this.selected);})
         }.width('100%').margin({top:S.Xl}).justifyContent(FlexAlign.Center).alignItems(VerticalAlign.Center)
         if(this.profile.creator||this.profile.version){
           Text(){
             if(this.profile.creator){Span($r('app.string.character_detail_creator_byline',this.profile.creator))}
             if(this.profile.version){Span((this.profile.creator?' · ':'')+'v'+this.profile.version)}
           }.fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
             .textOverflow({overflow:TextOverflow.Ellipsis}).id('character-byline')
         }
         if(this.profile.tags.length){
           Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.Center}){
             ForEach(this.profile.tags,(tag:string)=>{
               Text(tag).fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp').fontColor($r('app.color.pang_text_secondary'))
                 .maxLines(1).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Sm)
                 .padding({left:10,right:10,top:S.Xs,bottom:S.Xs}).margin({left:3,right:3,bottom:6})
             },(tag:string,index:number)=>index+'-'+tag)
           }.width('100%').constraintSize({maxHeight:2*(T.CaptionLineHeight*this.fontScale+8)+6})
             .clip(true).margin({top:S.Md}).id('character-tags')
         }
         if(this.profile.description.trim()){
           Text(this.profile.description).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight+'fp')
             .fontColor($r('app.color.pang_text_primary')).opacity(0.86).textAlign(TextAlign.Center)
             .maxLines(3).textOverflow({overflow:TextOverflow.Ellipsis}).margin({top:S.Lg})
             .padding({left:S.Sm,right:S.Sm,top:S.Xs,bottom:S.Xs}).id('character-hero-description')
             .onClick(()=>this.read(-1))
         }
         if(this.controller){
           EtaTextButton({text:$r('app.string.character_action_start_chat'),controlId:'character-start-chat',primary:true,fill:true,
             isEnabled:!this.busy,onAction:()=>{void this.startChat();}}).margin({top:S.Xl})
         }
       }.width('100%').padding({top:S.Md,bottom:S.Xl})
         .background(this.heroBackground()).clip(true).id('character-hero')
   }
 }
 private outcome(value:Resource):void{
   this.notice=value;
   try{this.getUIContext().getPromptAction().showToast({message:value});}catch(_){}
 }
 private async exportCharacter(format:CardFormat):Promise<void>{
   const source=this.selected,repository=this.repository,version=this.generation;
   if(this.busy||!source||!repository)return;
   this.busy=true;this.notice=null;
   let stage='character.export.load';
   try{
     const records=await repository.list(true);
     const role=records.find(row=>row.id===source.id);
     if(!role)throw Error('character missing');
     if(this.generation!==version||!this.activeRoute)return;
     stage='character.export.'+format;
     const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
     const uri=roleThumbnail(this.controller?.ports.attachments,role.id,role.avatarKey);
     const done=await saveCharacter(context,role,format,uri);
     if(done&&this.generation===version)this.outcome($r('app.string.character_notice_exported'));
   }catch(_){
     this.controller?.log('storage',stage);
     if(this.generation===version)this.outcome($r('app.string.character_error_export'));
   }finally{if(this.generation===version)this.busy=false;}
 }
 @Builder private divide(){
   Divider().strokeWidth(0.5).color($r('app.color.pang_surface_sunken')).margin({left:16,right:16})
 }
 @Builder private detail(){if(this.selected){this.hero();
 if(this.controller){
   Column(){
     EtaSwitchPreference({controlId:'character-use-persona',title:$r('app.string.character_detail_use_persona'),
       summary:this.persona.name||$r('app.string.character_persona_name_unset'),checked:this.usePersona,isEnabled:!this.busy,
       onCheckedChange:(value:boolean)=>{this.usePersona=value;}})
     EtaArrowPreference({title:$r('app.string.character_detail_edit_persona'),isEnabled:!this.busy,
       onAction:()=>{this.controller?.openLinePage('CharacterPersona');}})
   }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true).margin({bottom:S.Lg})
 }else{
   Column(){this.profileRow($r('app.string.character_section_description'),()=>this.read(-1))}
     .width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
 }
 if(this.profile.greetings.length){
   CharacterGreetings({profile:this.profile,index:this.greetingIndex,
     onSelect:(index:number)=>{this.greetingIndex=index;},onRead:(index:number)=>this.read(index)})
 }
 Text($r('app.string.character_detail_section_manage')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%').lineHeight(T.FootnoteLineHeight+'fp').padding({left:S.Lg,top:S.Xs,bottom:6})
 Column(){
   this.profileRow($r('app.string.character_action_edit'),()=>{this.startEdit(this.selected);})
   this.divide()
   if(this.controller){
     EtaArrowPreference({controlId:'character-detail-memory',title:$r('app.string.character_memory_title'),
       summary:$r('app.string.character_detail_memory_summary'),isEnabled:!this.busy,
       onAction:()=>{if(this.selected)this.controller?.openLinePage('CharacterMemory',this.selected.id);}})
     this.divide()
   }
   this.profileRow($r('app.string.character_action_duplicate'),()=>{void this.duplicate();})
   if(this.controller){
     this.divide()
     EtaArrowPreference({controlId:'character-export-png',title:$r('app.string.character_action_export_png'),isEnabled:!this.busy,
       onAction:()=>{void this.exportCharacter('png');}})
     this.divide()
     EtaArrowPreference({controlId:'character-export-json',title:$r('app.string.character_action_export_json'),isEnabled:!this.busy,
       onAction:()=>{void this.exportCharacter('json');}})
     this.divide()
     CharacterSharePreference({role:this.selected,controller:this.controller,isEnabled:!this.busy,
       exportFile:()=>{void this.exportCharacter('json');},onFailure:()=>{this.outcome($r('app.string.character_error_export'));}})
     this.divide()
     CharacterQrPreference({role:this.selected,controller:this.controller,isEnabled:!this.busy,
       exportFile:()=>{void this.exportCharacter('json');},onFailure:()=>{this.outcome($r('app.string.character_error_export'));}})
   }
 }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true)
 if(this.warnings.length){
   Column(){
     EtaArrowPreference({controlId:'character-detail-warnings',title:$r('app.string.character_detail_compatibility_title'),
       summary:this.warningCount(),isEnabled:!this.busy,onAction:()=>{this.expandedWarnings=!this.expandedWarnings;}})
     if(this.expandedWarnings){
       ForEach(this.warnings,(warning:CompatibilityNote)=>{
         Text(compatibilityText(warning)).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
           .padding({left:16,right:16,top:8,bottom:8}).width('100%').id('character-warning-'+warning.issue)
       },(warning:CompatibilityNote)=>warning.issue+String(warning.count))
     }
   }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true).margin({top:8})
 }
 // Android places the destructive action at the end, separated from ordinary management.
 Column(){this.profileRow($r('app.string.character_action_delete'),()=>{this.confirmingDelete=true;this.notice=null;},true)}.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).margin({top:8})}}
 private offersPortrait():boolean{return !!this.controller?.ports.attachments?.portrait;}
 @Builder private editor(){
  // The name is the first card. Keep the optional image actions beside it,
  // or on their own line when there is too little room for the name field.
  Flex({wrap:FlexWrap.Wrap,alignItems:ItemAlign.Center,justifyContent:FlexAlign.End}){
    Column(){
      CharacterFormField({label:$r('app.string.character_field_name'),controlId:'character-name',value:this.name,active:!this.busy,
        largeText:this.fontScale>1.3,onEdit:(v:string)=>{
          this.name=v;
          const problem=roleNameProblem(v);
          this.notice=problem==='required'?$r('app.string.character_error_name_required'):
            problem==='length'?$r('app.string.character_repo_name_length'):
            problem?$r('app.string.character_import_error_invalid_data'):null;
        }})
    }.width(this.offersPortrait()?'calc(100% - 92vp)':'100%').constraintSize({minWidth:178,maxWidth:'100%'})
    if(this.offersPortrait()){
      Row(){
        Button({type:ButtonType.Normal}){
          if(this.portraitKey){
            Image(this.thumbnail(this.portraitId,this.portraitKey)).width(28).height(42).objectFit(ImageFit.Cover).borderRadius(R.Sm)
          }else{
            Image($r('app.media.pang_symbol_image')).width(24).height(24).fillColor($r('app.color.pang_text_secondary'))
          }
        }.id('character-pick-portrait').width(44).height(44).padding(0).backgroundColor(Color.Transparent)
          .accessibilityText($r('app.string.character_action_change_avatar')).enabled(!this.busy).onClick(()=>{void this.pickPortrait();})
        if(this.portraitKey){
          Button({type:ButtonType.Circle}){
            Image($r('app.media.ic_rounded_close')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
          }.width(44).height(44).id('character-clear-portrait').padding(0).backgroundColor(Color.Transparent)
            .accessibilityText($r('app.string.character_action_clear_avatar')).enabled(!this.busy).onClick(()=>{this.replacePortrait('');})
        }
      }.width(92).height(48).padding({right:4}).justifyContent(FlexAlign.End)
    }
  }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
  Text($r('app.string.character_section_description')).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight)
    .fontColor($r('app.color.pang_text_secondary')).width('100%').padding({left:16,right:16,top:4,bottom:7})
  Column(){
    EtaArrowPreference({title:$r('app.string.character_field_description_label'),summary:firstLine(this.description),
      controlId:'character-description-edit',isEnabled:!this.busy,onAction:()=>{this.descriptionEditing=true;}})
  }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true)
  CharacterEditorFields({draft:this.card,active:!this.busy,advanced:this.advanced,largeText:this.fontScale>1.3,
    onToggle:()=>{this.advanced=!this.advanced;},onDraft:(value:CharacterDraft)=>{this.card=value;},
    onForm:(field:CharacterField)=>{this.cardField=field;}})
  if(this.advanced){
  CharacterWorldbookEditor({draft:this.book,onDraft:(draft:BookDraft)=>{this.book=draft;},active:!this.busy,largeText:this.fontScale>1.3,
    onForm:(index:number,field:string)=>{this.bookEntry=index;this.bookField=field;}})
  Text($r('app.string.character_editor_compatibility_note')).width('100%').fontSize(T.Footnote)
    .fontColor($r('app.color.pang_text_secondary')).padding({left:S.Lg,right:S.Lg})
  }
  Column(){
    EtaTextButton({text:this.busy?$r('app.string.character_editor_processing'):$r('app.string.character_action_save'),
      controlId:'character-save',fill:true,primary:true,isEnabled:!this.busy&&validLocalRoleDraft({name:this.name,description:this.description}),
      onAction:()=>{void this.save();}})
  }.width('100%').padding({top:12,bottom:12})
 }
 @Builder private descriptionEditor(){TextArea({placeholder:$r('app.string.character_field_description_label'),text:this.description}).width('100%').constraintSize({minHeight:220}).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).id('character-description').enabled(!this.busy).onChange((v:string)=>{this.description=v;})}
 @Builder private descriptionReader(){if(this.selected){Text(this.readingGreeting>=0?this.profile.greetings[this.readingGreeting]:this.profile.description||$r('app.string.pang_role_no_description')).id('character-description-reader').width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).padding(16).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)}}
 @Builder private confirmationOverlay(){if(this.confirmingDelete&&this.selected){Stack({alignContent:Alignment.Center}){Column(){}.width('100%').height('100%').backgroundColor('#66000000').onClick(()=>{});Column({space:12}){
   Text($r('app.string.character_action_delete')).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
   Text($r('app.string.character_delete_confirm_message',this.selected.name)).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
   Text(this.selected.name).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).id('character-delete-target-name')
   MiuixDialogActions({cancelId:'character-delete-cancel',confirmId:'character-delete-confirm',
     cancelText:$r('app.string.pang_role_cancel_delete'),confirmText:$r('app.string.pang_role_confirm_delete'),
     cancelEnabled:!this.busy,confirmEnabled:!this.busy,destructive:true,
     onCancel:()=>{this.confirmingDelete=false;},onConfirm:()=>{void this.remove();}})
   if(this.notice){Text(this.notice).fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))}
 }.width('90%').constraintSize({maxWidth:420}).padding(24).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Xl)}.width('100%').height('100%')}}
 private detailsVisible():boolean{return !!this.selected&&!this.editing&&!this.reading&&!this.descriptionEditing;}
 @Builder private body(){Column({space:this.detailsVisible()||this.editing?0:12}){
   if(this.notice&&this.available&&!this.detailsVisible()&&!this.confirmingDelete){Text(this.notice).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')}
   if(this.route==='CharacterDetail'&&!this.available){
     Text(this.busy?$r('app.string.character_detail_loading'):$r('app.string.character_detail_load_failed'))
       .id('character-detail-unavailable').width('100%').fontSize(T.Body).padding({left:20,right:20,top:12,bottom:12})
       .fontColor($r('app.color.pang_text_secondary'))
     if(!this.busy){
       EtaTextButton({controlId:'character-detail-retry',text:$r('app.string.action_retry'),onAction:()=>{void this.load();}})
     }
   }else if(this.route==='CharacterEditor'&&!this.available){
     Text(this.busy?$r('app.string.character_editor_loading'):$r('app.string.character_editor_load_failed'))
       .width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).padding(S.Lg)
     if(!this.busy){
       Button($r('app.string.action_retry')).id('character-editor-retry').width('100%').constraintSize({minHeight:S.MinTouchTarget})
         .fontSize(T.Body).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
         .onClick(()=>{void this.load();})
     }
   }else if(this.descriptionEditing){this.descriptionEditor()}else if(this.reading){this.descriptionReader()}else if(this.editing){this.editor()}else if(this.selected){this.detail()}else{this.library()}
   if(!this.controller){Text($r('app.string.pang_role_scope')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).width('100%')}
 }.width('100%').alignItems(HorizontalAlign.Start).padding({left:16,right:16,top:this.detailsVisible()?0:this.editing?2:4,bottom:16})}
 build(){MiuixScaffoldPage({scroller:this.pageScroller,title:this.pageTitle(),tightTitle:true,tightTitleTop:3,tightTitleBottom:5,compactTitle:characterCompactTitle(this.route,!!this.selected,this.editing),alignContentTop:true,pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>{this.back()},actions:()=>{this.topActions()},content:()=>{this.body()},overlayContent:()=>{this.overlays()}})}
 @Builder private overlays(){
   if(this.cardField){
     CharacterFieldPage({field:this.cardField,draft:this.card,active:!this.busy,
       onDraft:(value:CharacterDraft)=>{this.card=value;},onBack:()=>{this.back();}})
   }else if(this.bookField){
     CharacterBookFieldPage({draft:this.book,onDraft:(draft:BookDraft)=>{this.book=draft;},editing:this.bookEntry,form:this.bookField,active:!this.busy,onBack:()=>{this.back();}})
   }else{this.confirmationOverlay()}
 }
}
