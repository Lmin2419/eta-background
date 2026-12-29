// Android CharacterLibraryScreen/CharacterPortraitCard/CharacterHero/CharacterEditorScreen @ bc970716.
import { CharacterDraft,CharacterField,editCharacter,writeCharacter } from '../../../core/pang/library/characterDraft';
import { CharacterEditorFields,CharacterFieldPage } from './CharacterEditorFields';
import { BookDraft, editBook, writeBook } from '../../../core/pang/library/worldbook';
import { CharacterWorldbookEditor, CharacterBookFieldPage, CharacterFormField } from './CharacterWorldbookEditor';
import { FoundationController } from '../../../core/foundation/controller';
import { roleThumbnail,discardPortrait,duplicatePortrait } from '../../../core/role/rolePortrait';
import { common } from '@kit.AbilityKit';
import { EtaFrameLoop } from '../../../platform/EtaFrameLoop';
import { i18n } from '@kit.LocalizationKit';
import { LocalRole,PangLocalRoleRepository,validLocalRoleDraft,copyLocalRole } from '../../../core/role/localRoleLibrary';
import { CharacterTile,CharacterTileRow,characterColumns,characterMonogram,characterMonogramColor,characterMonogramFont,characterTileRows,filteredLocalCharacters,characterDuplicateCopyName } from '../../../core/pang/library/characterPresentation';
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
 @State private usePersona:boolean=true;
 private routeChanged():void{
   if(!this.activeRoute)return;
   this.releaseBack();this.releaseBack=this.registerBack(()=>this.consumeBack());
   if(this.route==='Characters'||this.route==='CharacterDetail')void this.load();
 }
 private async startChat():Promise<void>{
   if(this.busy||!this.selected||!this.controller)return;
   const token=this.generation,role=copyLocalRole(this.selected),persona=this.usePersona;
   this.busy=true;this.notice=null;
   try{
     // Render the busy button before replacing the stacked library pages with chat.
     await new Promise<void>(resolve=>{
       const frame=new EtaFrameLoop(this.getUIContext(),()=>{resolve();return false;});
       frame.start();
     });
     if(token!==this.generation||!this.activeRoute)return;
     const ok=await this.controller.startCharacterChat(role,persona);
     if(!ok&&token===this.generation)this.notice=$r('app.string.character_error_start_conversation');
   }finally{if(token===this.generation)this.busy=false;}
 }
 onBack:()=>void=()=>{};
 registerBack:(handler:()=>boolean)=>()=>void=(_handler:()=>boolean)=>()=>{};
 private releaseBack:()=>void=()=>{};
 @StorageLink('darkTheme') dark:boolean=false;
 @Prop language:string='';
 @State private records:LocalRole[]=[];
 @State private selected:LocalRole|null=null;
 @State private editing:boolean=false;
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
 private startPortrait():void{
   // A cancelled, untouched editor must not consume an identifier.
   this.bookField='';this.bookEntry=-1;
   this.cardField=undefined;this.advanced=false;
   this.card=editCharacter(this.selected?.cardJson);
   this.book=editBook(this.selected?.cardJson);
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
   }catch(_){if(token===this.generation)this.notice=$r('app.string.pang_role_failed');}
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
 aboutToAppear():void{this.generation++;this.releaseBack=this.registerBack(()=>this.consumeBack());this.refreshScale();void this.load();}
 aboutToDisappear():void{if(this.editing&&!this.savingPortrait)this.replacePortrait('');this.releaseBack();this.releaseBack=()=>{};this.generation++;this.records=[];this.selected=null;this.name='';this.description='';this.editing=false;this.descriptionEditing=false;this.reading=false;this.confirmingDelete=false;this.available=false;this.notice=null;this.busy=false;this.query='';}
 private refreshScale():void{try{const context=this.getUIContext().getHostContext() as common.UIAbilityContext;const scale=context.config.fontSizeScale;if(scale!==undefined&&Number.isFinite(scale)&&scale>0&&scale!==this.fontScale)this.fontScale=scale;}catch(_){} }
 private async load():Promise<void>{if(this.busy)return;const repository=this.repository,token=this.generation;this.busy=true;this.notice=null;this.available=false;try{if(!repository)throw Error('not available');const records=await repository.list();if(token!==this.generation)return;this.records=records;this.available=true;
 if(this.route==='CharacterEditor'||this.route==='CharacterDetail'){
   const current=this.selected?.id||this.roleId;
   this.selected=current?records.find(r=>r.id===current)||null:null;
   if(current&&!this.selected)throw Error('role unavailable');
   if(this.route==='CharacterEditor'&&!this.editing){
     this.startPortrait();this.name=this.selected?.name||'';this.description=this.selected?.description||'';this.editing=true;
   }
 }}catch(_){this.controller?.log('storage','character.library.read');if(token===this.generation){this.available=false;this.notice=$r('app.string.pang_role_unavailable');}}finally{if(token===this.generation)this.busy=false;}}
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
    const original=this.selected?.cardJson;
    const edited=writeCharacter(original,this.card);
    const cardJson=this.book.dirty?writeBook(edited,this.book):edited;
    const saved=await this.repository.save({name:this.name,description:this.description,avatarKey:key,cardJson},this.selected,id);
    if(previous!==key)this.removeUnused(id,previous);
    if(token!==this.generation)return;
    this.records=saved.records;this.selected=saved.record;this.name='';this.description='';this.editing=false;
    this.descriptionEditing=false;this.notice=$r('app.string.pang_role_saved');
  }catch(error){
    const limit=(error as Error).message==='CARD_TOO_LARGE';
    this.controller?.log('storage','character.card.save',limit?'limit':'write');
    if(token===this.generation)this.notice=limit?$r('app.string.world_reason_limit'):$r('app.string.pang_role_failed');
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
   this.records=saved.records;
   if(this.selected?.id===saved.record.id)this.selected=saved.record;
  }catch(_){if(token===this.generation)this.notice=$r('app.string.character_error_favorite');}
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
   this.records=copied.records;this.selected=copied.record;
  }catch(_){if(token===this.generation)this.notice=$r('app.string.character_error_duplicate');}
  finally{if(token===this.generation)this.busy=false;}
 }
 private async remove():Promise<void>{if(!this.confirmingDelete||this.busy||!this.selected||!this.repository)return;const token=this.generation;this.busy=true;this.notice=null;try{const removed=this.selected;const records=await this.repository.remove(removed,true);this.removeUnused(removed.id,removed.avatarKey);if(token!==this.generation)return;this.records=records;this.selected=null;this.confirmingDelete=false;this.notice=$r('app.string.pang_role_removed');}catch(_){if(token===this.generation)this.notice=$r('app.string.pang_role_failed');}finally{if(token===this.generation)this.busy=false;}}
 private pageTitle():ResourceStr{if(this.descriptionEditing)return $r('app.string.character_field_description_label');if(this.reading)return $r('app.string.character_section_description');if(this.route==='CharacterEditor'&&!this.available)return this.roleId?$r('app.string.character_action_edit'):$r('app.string.character_action_create');if(this.editing)return this.selected?$r('app.string.character_action_edit'):$r('app.string.character_action_create');if(this.selected)return '';return $r('app.string.character_library_title');}
 private columns():number{return characterColumns(this.measuredWidth,this.fontScale);}
 private cardWidth():number{return this.measuredWidth>0?(this.measuredWidth-(this.columns()-1)*12)/this.columns():160;}
 @Builder private topActions(){if(!this.editing&&!this.selected&&this.route!=='CharacterEditor'){Button({type:ButtonType.Circle}){Image($r('app.media.pang_symbol_add')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))}.width(44).height(44).backgroundColor($r('app.color.pang_surface')).accessibilityText($r('app.string.character_action_create')).id('character-create-top').enabled(this.available&&!this.busy).onClick(()=>{this.startEdit(null);})}
 else if(this.descriptionEditing){Button($r('app.string.action_done')).height(44).fontSize(T.Subhead).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button')).id('character-description-done').enabled(!this.busy).onClick(()=>{this.descriptionEditing=false;})}
 else if(this.editing){Button({type:ButtonType.Normal}){Image($r('app.media.ic_rounded_check')).width(24).height(24).fillColor(validLocalRoleDraft({name:this.name,description:this.description})&&!this.busy?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))}.width(44).height(44).backgroundColor(Color.Transparent).enabled(!this.busy&&validLocalRoleDraft({name:this.name,description:this.description})).accessibilityText($r('app.string.character_action_save')).id('character-save-top').onClick(()=>{void this.save();})}}
 @Builder private portrait(record:LocalRole){Stack({alignContent:Alignment.TopEnd}){
   // The portrait action and favorite action are sibling hit targets: star taps
   // must never open the record. The center retains the existing card action ID.
   Stack({alignContent:Alignment.Center}){
     Text(characterMonogram(record.name)).fontSize(characterMonogramFont(this.cardWidth(),this.fontScale)).fontWeight(FontWeight.Medium).fontColor(this.dark?$r('app.color.pang_text_primary'):Color.White).maxLines(1)
     if(record.avatarKey){Image(this.thumbnail(record.id,record.avatarKey)).width('100%').height('100%').objectFit(ImageFit.Cover).id('character-portrait-'+record.id)}
     Column(){Blank().layoutWeight(1);Text(record.name).fontSize(T.Body).fontWeight(FontWeight.Medium).fontColor(Color.White).width('100%').maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})}.width('100%').height('100%').alignItems(HorizontalAlign.Start).padding(12)
   }.width('100%').height('100%').accessibilityText(record.name).id('character-card-'+record.id).enabled(!this.busy).onClick(()=>{this.choose(record);})
   Button({type:ButtonType.Circle}){
     Row(){Image(record.favorite===true?$r('app.media.ic_rounded_star'):$r('app.media.ic_rounded_star_outline')).width(16).height(16).fillColor(record.favorite===true?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))}.width(28).height(28).justifyContent(FlexAlign.Center).borderRadius(14).backgroundColor($r('app.color.pang_surface_raised'))
   }.width(48).height(48).padding(0).margin({top:6,right:6}).backgroundColor(Color.Transparent).enabled(!this.busy).accessibilityText(record.favorite===true?$r('app.string.character_action_unfavorite'):$r('app.string.character_action_favorite')).id('character-grid-favorite-'+record.id).onClick(()=>{void this.toggleFavorite(record);})
  }.layoutWeight(1).aspectRatio(2/3).borderRadius(20).backgroundColor(characterMonogramColor(record.name,this.dark)).clip(true)}
 @Builder private addTile(){Column({space:12}){
   Row(){Image($r('app.media.pang_symbol_add')).width(24).height(24).fillColor($r('app.color.pang_text_primary'))}.width(48).height(48).justifyContent(FlexAlign.Center).borderRadius(24).backgroundColor($r('app.color.pang_surface_sunken'))
   Text($r('app.string.character_action_new')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
  }.layoutWeight(1).aspectRatio(2/3).justifyContent(FlexAlign.Center).backgroundColor($r('app.color.pang_surface')).borderRadius(20).border({width:0.5,color:$r('app.color.pang_surface_sunken')}).enabled(!this.busy).id('character-add-tile').onClick(()=>{this.startEdit(null);})}
 @Builder private grid(){Column({space:12}){
    ForEach(characterTileRows(this.records,this.query,this.columns()),(row:CharacterTileRow)=>{Row({space:12}){ForEach(row.tiles,(tile:CharacterTile)=>{if(tile.kind==='create'){this.addTile()}else if(tile.record){this.portrait(tile.record)}else{Blank().layoutWeight(1)}},(tile:CharacterTile)=>tile.key)}.width('100%')},(row:CharacterTileRow)=>row.key+':'+this.columns().toString())
  }.width('100%').onAreaChange((_old,area)=>{const width=Number(area.width);if(width!==this.measuredWidth)this.measuredWidth=width;this.refreshScale()})}
 @Builder private empty(){Column({space:12}){Image($r('app.media.pang_paw')).width(56).height(56).objectFit(ImageFit.Contain);Text(this.records.length?$r('app.string.character_library_no_results_title'):$r('app.string.character_library_empty_title')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'));if(this.records.length){Button($r('app.string.eta_clear_search')).backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:48}).id('character-clear-search').onClick(()=>{this.query='';})}else{Button($r('app.string.character_action_create')).backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:48}).enabled(!this.busy).id('character-create-empty').onClick(()=>{this.startEdit(null);})}}.width('100%').padding(32)}
 @Builder private library(){
   Row({space:8}){Image($r('app.media.pang_symbol_search')).width(20).height(20).fillColor($r('app.color.pang_text_secondary')).accessibilityLevel('no').id('character-search-icon')
     TextInput({placeholder:$r('app.string.hub_settings_search'),text:this.query}).fontSize(T.Body).backgroundColor(Color.Transparent).padding({left:0,right:8}).layoutWeight(1).constraintSize({minHeight:44}).id('character-search').onChange((v:string)=>{this.query=v;})
   }.width('100%').padding({left:16,right:8}).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Xl)
   if(this.controller){
     this.profileRow($r('app.string.character_persona_title'),()=>{this.controller?.openLinePage('CharacterPersona');})
   }
   if(this.available){if(filteredLocalCharacters(this.records,this.query).length===0){this.empty()}else{this.grid()}}
   else if(this.busy){LoadingProgress().width(24).height(24).color($r('app.color.pang_text_secondary'))}else{Text($r('app.string.pang_role_unavailable')).fontSize(T.Body);Button($r('app.string.pang_role_retry')).constraintSize({minWidth:48,minHeight:48}).backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).onClick(()=>{void this.load();})}
 }
 @Builder private profileRow(label:Resource,action:()=>void,destructive:boolean=false){Row(){Text(label).fontSize(T.Body).fontColor(destructive?$r('app.color.pang_danger'):$r('app.color.pang_text_primary')).layoutWeight(1);if(!destructive){Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))}}.width('100%').constraintSize({minHeight:48}).padding({left:16,right:16,top:8,bottom:8}).enabled(!this.busy).onClick(action)}
 // Do not pass the selected record as a positional @Builder argument:
 // ArkUI captures it once. A copy changes selected while staying on the detail page.
 // The visible name, monogram and color must update with the actual action target.
 @Builder private hero(){if(this.selected){Column({space:24}){Stack(){Text(characterMonogram(this.selected.name)).fontSize(132*0.42/Math.max(1,this.fontScale)).fontWeight(FontWeight.Medium).fontColor(this.dark?$r('app.color.pang_text_primary'):Color.White)
   if(this.selected.avatarKey){Image(this.thumbnail(this.selected.id,this.selected.avatarKey)).width(132).height(198).borderRadius(20).objectFit(ImageFit.Cover).id('character-hero-portrait')}
   }.width(132).height(198).borderRadius(20).backgroundColor(characterMonogramColor(this.selected.name,this.dark));Row(){
   Text(this.selected.name).fontSize(T.Title2).fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).constraintSize({maxWidth:'80%'}).id('character-detail-name')
   Button({type:ButtonType.Circle}){Image(this.selected.favorite===true?$r('app.media.ic_rounded_star'):$r('app.media.ic_rounded_star_outline')).width(20).height(20).fillColor(this.selected.favorite===true?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))}.width(48).height(48).backgroundColor(Color.Transparent).enabled(!this.busy).accessibilityText(this.selected.favorite===true?$r('app.string.character_action_unfavorite'):$r('app.string.character_action_favorite')).id('character-detail-favorite').onClick(()=>{if(this.selected)void this.toggleFavorite(this.selected);})
  }.width('100%').justifyContent(FlexAlign.Center).alignItems(VerticalAlign.Center)
 }.width('100%').padding({top:12,bottom:20})}}
 @Builder private detail(){if(this.selected){this.hero();
 if(this.controller){
   Button(){
     if(this.busy){LoadingProgress().width(22).height(22).color($r('app.color.pang_on_primary_button'))}
     else{Text($r('app.string.character_action_start_chat')).fontSize(T.Body).fontColor($r('app.color.pang_on_primary_button'))}
   }.width('100%').height(S.MinTouchTarget).accessibilityText($r('app.string.character_action_start_chat'))
     .backgroundColor($r('app.color.pang_primary_button'))
     .id('character-start-chat').enabled(!this.busy).onClick(()=>{void this.startChat();})
   Row(){
     Text($r('app.string.character_detail_use_persona')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
     Toggle({type:ToggleType.Switch,isOn:this.usePersona}).enabled(!this.busy)
       .id('character-use-persona').accessibilityText($r('app.string.character_detail_use_persona'))
       .constraintSize({minWidth:S.MinTouchTarget,minHeight:S.MinTouchTarget}).onChange((value:boolean)=>{this.usePersona=value;})
   }.width('100%').padding({left:S.Lg,right:S.Lg})
 }
 Column(){this.profileRow($r('app.string.character_section_description'),()=>{this.reading=true;});if(this.selected.description){Text(this.selected.description).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(3).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%').padding({left:16,right:16,bottom:12})}}.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
 Text($r('app.string.character_detail_section_manage')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%').padding({left:16,top:8})
 Column(){this.profileRow($r('app.string.character_action_edit'),()=>{this.startEdit(this.selected);});Divider().strokeWidth(0.5).color($r('app.color.pang_surface_sunken')).margin({left:16,right:16});this.profileRow($r('app.string.character_action_duplicate'),()=>{void this.duplicate();})}.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
 if(this.controller){
   Column(){
     this.profileRow($r('app.string.character_detail_edit_persona'),()=>{this.controller?.openLinePage('CharacterPersona');})
     this.profileRow($r('app.string.character_memory_title'),()=>{if(this.selected)this.controller?.openLinePage('CharacterMemory',this.selected.id);})
   }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
 }
 // Android places the destructive action at the end, separated from ordinary management.
 Column(){this.profileRow($r('app.string.character_action_delete'),()=>{this.confirmingDelete=true;this.notice=null;},true)}.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).margin({top:8})}}
 @Builder private editor(){
  if(this.controller?.ports.attachments?.portrait){
    Row({space:12}){
      Button({type:ButtonType.Normal}){
        if(this.portraitKey){
          Image(this.thumbnail(this.portraitId,this.portraitKey)).width(96).height(144).objectFit(ImageFit.Cover)
        }else{
          Image($r('app.media.pang_symbol_image')).width(32).height(32).fillColor($r('app.color.pang_text_secondary'))
        }
      }.id('character-pick-portrait').width(96).height(144).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface')).enabled(!this.busy)
        .accessibilityText($r('app.string.character_action_edit')).onClick(()=>{void this.pickPortrait();})
      if(this.portraitKey){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_close')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
        }.width(44).height(44).id('character-clear-portrait').backgroundColor($r('app.color.pang_surface')).enabled(!this.busy)
          .onClick(()=>{this.replacePortrait('');})
      }
    }.width('100%').justifyContent(FlexAlign.Center)
  }
  Column(){
    CharacterFormField({label:$r('app.string.character_field_name'),controlId:'character-name',value:this.name,active:!this.busy,
      largeText:this.fontScale>1.3,onEdit:(v:string)=>{this.name=v;}})
  }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
  Text($r('app.string.character_section_description')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%').padding({left:16})
  Column(){this.profileRow($r('app.string.character_field_description_label'),()=>{this.descriptionEditing=true;});if(this.description.length){Text(this.description).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%').maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).padding({left:16,right:16,bottom:12})}}.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)
  CharacterEditorFields({draft:this.card,active:!this.busy,advanced:this.advanced,largeText:this.fontScale>1.3,
    onToggle:()=>{this.advanced=!this.advanced;},onDraft:(value:CharacterDraft)=>{this.card=value;},
    onForm:(field:CharacterField)=>{this.cardField=field;}})
  if(this.advanced){
  CharacterWorldbookEditor({draft:this.book,onDraft:(draft:BookDraft)=>{this.book=draft;},active:!this.busy,largeText:this.fontScale>1.3,
    onForm:(index:number,field:string)=>{this.bookEntry=index;this.bookField=field;}})
  Text($r('app.string.character_editor_compatibility_note')).width('100%').fontSize(T.Footnote)
    .fontColor($r('app.color.pang_text_secondary')).padding({left:S.Lg,right:S.Lg})
  }
  EtaTextButton({text:this.busy?$r('app.string.character_editor_processing'):$r('app.string.character_action_save'),
    controlId:'character-save',fill:true,primary:true,isEnabled:!this.busy&&validLocalRoleDraft({name:this.name,description:this.description}),
    onAction:()=>{void this.save();}})
 }
 @Builder private descriptionEditor(){TextArea({placeholder:$r('app.string.character_field_description_label'),text:this.description}).width('100%').constraintSize({minHeight:220}).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).id('character-description').enabled(!this.busy).onChange((v:string)=>{this.description=v;})}
 @Builder private descriptionReader(){if(this.selected){Text(this.selected.description||$r('app.string.pang_role_no_description')).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).padding(16).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg)}}
 @Builder private confirmationOverlay(){if(this.confirmingDelete&&this.selected){Stack({alignContent:Alignment.Center}){Column(){}.width('100%').height('100%').backgroundColor('#66000000').onClick(()=>{});Column({space:12}){
   Text($r('app.string.character_action_delete')).fontSize(T.Title2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
   Text($r('app.string.pang_role_delete_confirm')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
   Text(this.selected.name).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).id('character-delete-target-name')
   Row({space:8}){Button($r('app.string.pang_role_cancel_delete')).layoutWeight(1).height(44).backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary')).enabled(!this.busy).id('character-delete-cancel').onClick(()=>{this.confirmingDelete=false;});Button($r('app.string.pang_role_confirm_delete')).layoutWeight(1).height(44).backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_danger')).enabled(!this.busy).id('character-delete-confirm').onClick(()=>{void this.remove();})}.width('100%')
   if(this.notice){Text(this.notice).fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))}
 }.width('90%').constraintSize({maxWidth:420}).padding(24).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Xl)}.width('100%').height('100%')}}
 @Builder private body(){Column({space:12}){
   if(this.notice&&!this.confirmingDelete&&!(this.route==='CharacterEditor'&&!this.available)){Text(this.notice).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')}
   if(this.route==='CharacterEditor'&&!this.available){
     Text(this.busy?$r('app.string.character_editor_loading'):$r('app.string.character_editor_load_failed'))
       .width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).padding(S.Lg)
     if(!this.busy){
       Button($r('app.string.action_retry')).id('character-editor-retry').width('100%').constraintSize({minHeight:S.MinTouchTarget})
         .fontSize(T.Body).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
         .onClick(()=>{void this.load();})
     }
   }else if(this.descriptionEditing){this.descriptionEditor()}else if(this.reading){this.descriptionReader()}else if(this.editing){this.editor()}else if(this.selected){this.detail()}else{this.library()}
   if(!this.controller){Text($r('app.string.pang_role_scope')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).width('100%')}
 }.width('100%').alignItems(HorizontalAlign.Start).padding({left:16,right:16,top:4,bottom:16})}
 build(){MiuixScaffoldPage({title:this.pageTitle(),compactTitle:!!this.selected||this.editing,alignContentTop:true,pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>{this.back()},actions:()=>{this.topActions()},content:()=>{this.body()},overlayContent:()=>{this.overlays()}})}
 @Builder private overlays(){
   if(this.cardField){
     CharacterFieldPage({field:this.cardField,draft:this.card,active:!this.busy,
       onDraft:(value:CharacterDraft)=>{this.card=value;},onBack:()=>{this.back();}})
   }else if(this.bookField){
     CharacterBookFieldPage({draft:this.book,onDraft:(draft:BookDraft)=>{this.book=draft;},editing:this.bookEntry,form:this.bookField,active:!this.busy,onBack:()=>{this.back();}})
   }else{this.confirmationOverlay()}
 }
}
