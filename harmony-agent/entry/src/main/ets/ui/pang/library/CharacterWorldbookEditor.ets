// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/characters/CharacterWorldbookEditor.kt,
// CharacterEditorScreen.kt, ui/components/EtaFormField.kt, EtaSwipeRow.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BookDraft, BookEntry, changeBook, changeEntry, editBook, emptyEntry, entryNumber, firstLine, multiline, unsupported } from '../../../core/pang/library/worldbook';
import { PangShapes as R, PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaComponentSizes as D } from '../../../core/eta/tokens';
import { EtaTextButton, EtaSwitch } from '../../eta/components/EtaControls';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { settingText } from '../shell/SettingText';
import { previewSettingLabels } from '../../../core/pang/shell/previewSettingLabels';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';

function formTitle(field:string):Resource{
    return field==='content'?$r('app.string.character_worldbook_field_content'):
      field==='keys'?$r('app.string.character_worldbook_primary_keys_label'):$r('app.string.character_worldbook_secondary_keys_label');
  }

@Component
export struct CharacterFormField {
  @Prop label:Resource=$r('app.string.character_worldbook_name_label');
  @Prop controlId:string='';
  @Prop value:string='';
  @Prop active:boolean=true;
  @Prop largeText:boolean=false;
  @Prop numeric:boolean=false;
  @Prop required:boolean=false;
  @State private invalid:boolean=false;
  @State private pending:string='';
  onEdit:(value:string)=>void=()=>{};
  private update(value:string):void{
    this.invalid=this.numeric&&(value!==''||this.required)&&entryNumber(value)===null;
    if(this.invalid)this.pending=value;
    else this.onEdit(value);
  }
  @Builder private input(){
    TextInput({text:this.invalid?this.pending:this.value}).layoutWeight(this.largeText?1:58).enterKeyType(EnterKeyType.Next)
      .type(this.numeric?InputType.Number:InputType.Normal).padding({top:S.Xs,bottom:S.Xs}).accessibilityText(this.label)
      .fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.eta_transparent'))
      .id(this.controlId).enabled(this.active).onChange((text:string)=>this.update(text))
      .onBlur(()=>{this.pending='';this.invalid=false;})
    if(this.active&&this.value.length){
      Button({type:ButtonType.Circle}){
        Image($r('app.media.ic_rounded_close')).width(S.Xl).height(S.Xl).fillColor($r('app.color.pang_text_secondary'))
      }.width(S.MinTouchTarget).height(S.MinTouchTarget).padding(D.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .accessibilityText($r('app.string.tool_clear_text')).id(this.controlId+'-clear').onClick(()=>this.update(''))
    }
  }
  build(){
    Column(){
      if(this.largeText){
        Text(this.label).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        Row(){this.input()}.width('100%').constraintSize({minHeight:D.Dp44})
      }else{
        Row({space:S.Sm}){
          Text(this.label).layoutWeight(42).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
          this.input()
        }.width('100%').constraintSize({minHeight:S.MinTouchTarget})
      }
      if(this.invalid){Text($r('app.string.world_reason_number')).fontSize(T.Footnote).fontColor($r('app.color.pang_danger')).width('100%')}
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:this.largeText?D.Dp6:D.Dp0,bottom:this.largeText?D.Dp6:D.Dp0})
  }
}

@Component
export struct CharacterWorldbookEditor {
  @Prop draft:BookDraft=editBook();
  onDraft:(draft:BookDraft)=>void=()=>{};
  @Prop active:boolean=true;
  @Prop largeText:boolean=false;
  @State private expanded:boolean=false;
  @State private editing:number=-1;
  @State private swiped:number=-1;
  @State private dx:number=0;
  onForm:(index:number,field:string)=>void=()=>{};
  private startDx:number=0;
  private readonly swipeWidth:number=2*S.MinTouchTarget;
  private resource(key:string):string{
    return settingText(this.getUIContext(),key);
  }
  private summary():Resource{
    const count=this.draft.entries.length;
    const pattern=previewSettingLabels['character_worldbook_entry_count.'+(count===1?'one':'other')]||
      previewSettingLabels['character_worldbook_entry_count.other'];
    const amount=pattern?pattern.replace('%d',String(count)):this.getUIContext().getHostContext()?.resourceManager.getIntPluralStringValueSync(
      $r('app.plural.character_worldbook_entry_count').id,count,count)||String(count);
    return $r('app.string.character_worldbook_summary_format',amount,
      this.resource(this.expanded?'character_worldbook_collapse':'character_worldbook_expand_edit'));
  }
  private reasons(index:number):string{
    return unsupported(this.draft.entries[index]).map(key=>this.resource('world_reason_'+key))
      .join(this.resource('character_list_separator_semicolon'));
  }
  private titleLabel(index:number):string{
    const name=this.draft.entries[index].name.slice(0,120);
    return name.trim()?name:this.resource('character_worldbook_entry_default_title').replace(/%(1\$)?d/,String(index+1));
  }
  private title(index:number):ResourceStr{
    const name=this.draft.entries[index].name.slice(0,120);
    return name.trim()?name:$r('app.string.character_worldbook_entry_default_title',index+1);
  }
  private detail(index:number):ResourceStr{
    const entry=this.draft.entries[index];
    if(!entry.enabled)return $r('app.string.character_worldbook_entry_disabled');
    const reasons=this.reasons(index);
    if(reasons)return $r('app.string.character_worldbook_entry_skipped',reasons);
    if(entry.constant)return $r('app.string.character_worldbook_entry_always_in_context');
    const keys=entry.keys.slice(0,4).join(this.resource('character_list_separator_comma')).slice(0,160);
    return keys.trim()?keys:$r('app.string.character_worldbook_entry_no_keys');
  }
  private change(apply:(next:BookDraft)=>void):void{
    if(this.active){this.draft=changeBook(this.draft,apply);this.onDraft(this.draft);}
  }
  private update(index:number,apply:(next:BookEntry)=>void):void{
    if(this.active){this.draft=changeEntry(this.draft,index,apply);this.onDraft(this.draft);}
  }
  private remove(index:number):void{
    if(!this.active)return;
    this.swiped=-1;this.editing=-1;
    this.change(book=>{book.entries.splice(index,1);});
  }
  private add():void{
    if(!this.active)return;
    this.swiped=-1;
    const index=this.draft.entries.length;
    this.change(book=>{book.entries.push(emptyEntry(index));});
    this.editing=index;
  }
  @Builder private editRow(index:number,field:string){
    EtaArrowPreference({title:formTitle(field),controlId:'world-'+field,isEnabled:this.active,
      summary:firstLine(multiline(this.draft.entries[index],field)),onAction:()=>{this.onForm(index,field);}})
  }
  @Builder private subtitle(label:Resource){
    Text(label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      .padding({left:S.Lg,right:S.Lg,top:S.Sm,bottom:S.Sm})
  }
  @Builder private entryEditor(index:number){
    if(this.reasons(index)){
      Text($r('app.string.character_worldbook_entry_unsupported_notice',this.reasons(index)))
        .id('world-skipped').fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
        .padding({left:S.Lg,right:S.Lg,top:S.Sm,bottom:S.Sm})
    }
    this.subtitle($r('app.string.character_worldbook_field_content'))
    CharacterFormField({label:$r('app.string.character_worldbook_entry_title_label'),controlId:'world-title',active:this.active,
      largeText:this.largeText,value:this.draft.entries[index].name,onEdit:(value:string)=>this.update(index,entry=>{entry.name=value;})})
    this.editRow(index,'content')
    this.subtitle($r('app.string.character_worldbook_group_trigger'))
    this.editRow(index,'keys')
    this.editRow(index,'secondary')
    EtaSwitchPreference({title:$r('app.string.character_worldbook_selective_title'),controlId:'world-selective',
      checked:this.draft.entries[index].selective,isEnabled:this.active,
      onCheckedChange:(value:boolean)=>this.update(index,entry=>{entry.selective=value;})})
    this.subtitle($r('app.string.character_worldbook_group_insertion'))
    EtaSwitchPreference({title:$r('app.string.character_worldbook_constant_title'),controlId:'world-constant',
      checked:this.draft.entries[index].constant,isEnabled:this.active,
      onCheckedChange:(value:boolean)=>this.update(index,entry=>{entry.constant=value;})})
    EtaSwitchPreference({title:$r('app.string.character_worldbook_before_char_title'),controlId:'world-before',
      summary:$r('app.string.character_worldbook_before_char_summary'),
      checked:this.draft.entries[index].position==='before_char',isEnabled:this.active,
      onCheckedChange:(value:boolean)=>this.update(index,entry=>{entry.position=value?'before_char':'after_char';})})
    CharacterFormField({label:$r('app.string.character_worldbook_insertion_order_label'),controlId:'world-order',active:this.active,
      largeText:this.largeText,value:String(this.draft.entries[index].insertionOrder),numeric:true,required:true,
      onEdit:(value:string)=>this.update(index,entry=>{entry.insertionOrder=Number(value);})})
    Column(){
      EtaTextButton({text:$r('app.string.character_worldbook_remove_entry'),isEnabled:this.active,fill:true,controlId:'world-remove',
        onAction:()=>this.remove(index)})
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:D.Dp10,bottom:D.Dp10})
  }
  @Builder private entrySwitch(index:number){
    EtaSwitch({checked:this.draft.entries[index].enabled,isEnabled:this.active,
      onCheckedChange:(value:boolean)=>this.update(index,entry=>{entry.enabled=value;})})
      .accessibilityText(this.titleLabel(index)).id('world-switch-'+index)
  }
  @Builder private entryRow(index:number){
    Stack({alignContent:Alignment.End}){
      if(this.active&&this.swiped===index&&this.dx<0){
        Column(){
          EtaTextButton({text:$r('app.string.action_delete'),controlId:'world-swipe-delete',onAction:()=>this.remove(index)})
        }.width(this.swipeWidth)
      }
      Column(){
        EtaArrowPreference({title:this.title(index),summary:this.detail(index),controlId:'world-entry-'+index,
          isEnabled:this.active,hasEndActions:true,endActions:()=>{this.entrySwitch(index);},
          onAction:()=>{if(this.swiped!==-1){this.swiped=-1;return;}this.editing=this.editing===index?-1:index;}})
      }.width('100%').backgroundColor($r('app.color.pang_surface')).translate({x:this.swiped===index?this.dx:0})
        .gesture(PanGesture({direction:PanDirection.Horizontal}).onActionStart(()=>{
          this.startDx=this.swiped===index?this.dx:0;this.dx=this.startDx;this.swiped=index;
        }).onActionUpdate((event:GestureEvent)=>{this.dx=Math.max(-this.swipeWidth,Math.min(0,this.startDx+event.offsetX));})
          .onActionEnd(()=>{if(this.dx<=-this.swipeWidth/2)this.dx=-this.swipeWidth;else this.swiped=-1;})
          .onActionCancel(()=>{this.swiped=-1;}))
    }.width('100%').clip(true)
  }
  build(){
    Column(){
      this.subtitle($r('app.string.character_worldbook_section'))
      Column(){
        EtaArrowPreference({title:$r('app.string.character_worldbook_embedded'),summary:this.summary(),controlId:'world-open',
          onAction:()=>{this.expanded=!this.expanded;this.swiped=-1;}})
      }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      if(this.expanded){
        CharacterFormField({label:$r('app.string.character_worldbook_name_label'),controlId:'world-name',active:this.active,largeText:this.largeText,
          value:this.draft.name,onEdit:(value:string)=>this.change(book=>{book.name=value;})})
        CharacterFormField({label:$r('app.string.character_worldbook_scan_depth_label'),controlId:'world-depth',active:this.active,largeText:this.largeText,
          value:this.draft.scanDepth===null?'':String(this.draft.scanDepth),numeric:true,
          onEdit:(value:string)=>this.change(book=>{book.scanDepth=entryNumber(value);})})
        CharacterFormField({label:$r('app.string.character_worldbook_token_budget_label'),controlId:'world-budget',active:this.active,largeText:this.largeText,
          value:this.draft.tokenBudget===null?'':String(this.draft.tokenBudget),numeric:true,
          onEdit:(value:string)=>this.change(book=>{book.tokenBudget=entryNumber(value);})})
        Column(){
          EtaSwitchPreference({title:$r('app.string.character_worldbook_recursive_title'),controlId:'world-recursive',
            summary:$r('app.string.character_worldbook_recursive_summary'),checked:this.draft.recursiveScanning===true,isEnabled:this.active,
            onCheckedChange:(value:boolean)=>this.change(book=>{book.recursiveScanning=value;})})
        }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).margin({top:S.Sm,bottom:S.Sm})
        this.subtitle($r('app.string.character_worldbook_entries_section'))
        ForEach(this.draft.entries,(_entry:BookEntry,index:number)=>{
          Column(){
            this.entryRow(index)
            if(this.editing===index){this.entryEditor(index)}
          }.width('100%').borderRadius(R.Lg).clip(true).backgroundColor($r('app.color.pang_surface')).margin({top:S.Sm,bottom:S.Sm})
        },(_entry:BookEntry,index:number)=>String(index))
        Column(){
          EtaTextButton({text:$r('app.string.character_worldbook_add_entry'),controlId:'world-add',fill:true,isEnabled:this.active,onAction:()=>this.add()})
        }.width('100%').padding({top:S.Sm,bottom:S.Sm})
      }
    }.width('100%')
  }
}

@Component
export struct CharacterBookFieldPage {
  @Prop draft:BookDraft=editBook();
  onDraft:(draft:BookDraft)=>void=()=>{};
  @Prop editing:number=-1;
  @Prop form:string='';
  @Prop active:boolean=true;
  onBack:()=>void=()=>{};
  private update(index:number,apply:(next:BookEntry)=>void):void{
    if(this.active){this.draft=changeEntry(this.draft,index,apply);this.onDraft(this.draft);}
  }
  @Builder private editForm(){
    if(this.form&&this.draft.entries[this.editing]){
      TextArea({text:multiline(this.draft.entries[this.editing],this.form),placeholder:formTitle(this.form)})
        .fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface'))
        .constraintSize({minHeight:T.BodyLineHeight*(this.form==='content'?4:2)+S.Xxxl})
        .padding(S.Lg).enabled(this.active).width('100%').id('world-edit-'+this.form)
        .onChange((text:string)=>{this.update(this.editing,entry=>{
          if(this.form==='content')entry.content=text;
          else if(this.form==='keys')entry.keys=text.split(/\r\n?|\n/);
          else entry.secondaryKeys=text.split(/\r\n?|\n/);
        });})
    }
  }
  build(){
    MiuixScaffoldPage({title:formTitle(this.form),compactTitle:true,alignContentTop:true,
      onBack:()=>this.onBack(),content:()=>{this.editForm();}})
  }
}
