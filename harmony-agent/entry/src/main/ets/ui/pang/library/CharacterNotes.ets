// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/characters/
// CharacterContextScreens.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangLocalRoleRepository } from '../../../core/role/localRoleLibrary';
import { PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaButtonPair } from '../../eta/components/EtaButtonPair';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { CharacterFormField } from './CharacterWorldbookEditor';
import { notebook } from '../../../core/pang/library/story';
import { settingText } from '../shell/SettingText';
import { firstLine } from '../../../core/pang/library/worldbook';
import { utf8Size } from '../../../core/eta/searchSuggestionsBudget';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';

@Component
export struct CharacterNotes {
  repository:PangLocalRoleRepository|null=null;
  characterId:string='';
  onBack:()=>void=()=>{};
  registerBack:(handler:()=>boolean)=>()=>void=(_handler:()=>boolean)=>()=>{};
  private releaseBack:()=>void=()=>{};
  @State private editing:boolean=false;
  @State private largeText:boolean=false;
  @State private name:string='';
  @State private content:string='';
  @State private notice:Resource|null=null;
  @State private busy:boolean=false;
  @State private ready:boolean=false;
  private opened:string='';
  private generation:number=0;
  aboutToAppear():void{
    this.releaseBack=this.registerBack(()=>this.closeEditor());
    const ui=this.getUIContext();
    this.largeText=ui.px2vp(ui.fp2px(16))/16>1.3;
    void this.load();
  }
  private closeEditor():boolean{
    if(!this.editing)return false;
    this.editing=false;return true;
  }
  aboutToDisappear():void{this.releaseBack();this.generation++;this.ready=false;this.name='';this.content='';this.opened='';}
  private async load():Promise<void>{
    if(this.busy)return;
    if(!this.repository){
      this.notice=this.characterId?$r('app.string.character_error_load_memory'):$r('app.string.character_error_load_persona');
      return;
    }
    const token=++this.generation;
    this.busy=true;this.notice=null;
    try{
      const notes=await this.repository.notes();
      if(token!==this.generation)return;
      this.name=notes.persona.name;
      this.content=this.characterId?notes.memories.find(item=>item.characterId===this.characterId)?.memoryMd||'':notes.persona.description;
      this.opened=this.content;this.ready=true;
    }catch(_){
      if(token===this.generation)this.notice=this.characterId?$r('app.string.character_error_load_memory'):$r('app.string.character_error_load_persona');
    }finally{if(token===this.generation)this.busy=false;}
  }
  private async save():Promise<void>{
    if(!this.repository||this.busy||!this.ready)return;
    const token=this.generation;
    this.busy=true;this.notice=null;
    try{
      if(this.characterId){
        const saved=await this.repository.saveMemory(this.characterId,this.content,this.opened,()=>token===this.generation);
        if(token!==this.generation)return;
        if(!saved){this.notice=$r('app.string.character_notice_memory_conflict');return;}
        this.opened=this.content;this.notice=$r('app.string.character_notice_memory_saved');
      }else{
        // CharacterLibraryStore.savePersona uses the localized name, then UserPersona's fallback.
        const name=this.name.trim()||settingText(this.getUIContext(),'character_default_user_name').trim()||notebook(undefined).persona.name;
        if(name.length>256){this.notice=$r('app.string.character_repo_persona_name_length');return;}
        if(utf8Size(this.content)>1048576){this.notice=$r('app.string.character_repo_persona_too_large');return;}
        await this.repository.savePersona({name,description:this.content});
        if(token===this.generation)this.onBack();
      }
    }catch(_){
      if(token===this.generation)this.notice=this.characterId?$r('app.string.character_error_save_memory'):$r('app.string.character_error_save_persona');
    }finally{if(token===this.generation)this.busy=false;}
  }
  private labelContent():Resource{
    return this.characterId?$r('app.string.character_memory_content_label'):$r('app.string.character_persona_identity_label');
  }
  private title():Resource{
    if(this.editing)return this.labelContent();
    return this.characterId?$r('app.string.character_memory_title'):$r('app.string.character_persona_title');
  }
  @Builder private form(){
    Column(){
      if(!this.characterId){
        CharacterFormField({label:$r('app.string.character_persona_name_label'),controlId:'character-persona-name',
          value:this.name,active:this.ready&&!this.busy,largeText:this.largeText,
          onEdit:(value:string)=>{this.name=value;this.notice=null;}})
        EtaPreferenceDivider({hasLeading:false})
      }
      Row({space:S.Md}){
        Column({space:S.Xxs}){
          Text(this.labelContent()).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp')
            .id(firstLine(this.content)?'character-notes-label':'character-notes-content')
            .fontColor($r('app.color.pang_text_primary')).width('100%')
          if(firstLine(this.content)){
            Text(firstLine(this.content)).id('character-notes-content').fontSize(T.Footnote)
              .lineHeight(T.FootnoteLineHeight+'fp').fontColor($r('app.color.pang_text_secondary')).width('100%')
          }
        }.layoutWeight(1)
        Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20).offset({x:7})
          .fillColor($r('app.color.pang_text_tertiary')).matchTextDirection(true).accessibilityLevel('no')
      }.width('100%').constraintSize({minHeight:S.MinTouchTarget}).padding({left:S.Lg,right:S.Lg,top:10,bottom:10})
        .id('character-notes-open').enabled(this.ready&&!this.busy).accessibilityRole(AccessibilityRoleType.BUTTON)
        .accessibilityGroup(true).onClick(()=>{this.editing=true;})
    }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(20)
  }
  @Builder private editor(){
    TextArea({text:this.content,placeholder:this.labelContent()}).fontSize(T.Body).minLines(this.characterId?10:6)
      .width('100%').enabled(this.ready&&!this.busy).accessibilityText(this.labelContent())
      .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface'))
      .id('character-notes-editor').onChange((value:string)=>{this.content=value;this.notice=null;})
  }
  @Builder private reload(){
    EtaTextButton({controlId:'character-notes-reload',
      text:this.characterId?$r('app.string.character_memory_reload'):$r('app.string.action_retry'),
      fill:true,isEnabled:!this.busy,onAction:()=>{void this.load();}})
  }
  @Builder private saveAction(){
    EtaTextButton({controlId:'character-notes-save',
      text:this.characterId?$r('app.string.character_memory_save'):$r('app.string.character_persona_save'),
      fill:true,primary:true,isEnabled:this.ready&&!this.busy,onAction:()=>{void this.save();}})
  }
  @Builder private actions(){
    Column(){
      if(this.characterId!==''||!this.ready){
        EtaButtonPair({firstLabel:this.characterId?$r('app.string.character_memory_reload'):$r('app.string.action_retry'),
          secondLabel:this.characterId?$r('app.string.character_memory_save'):$r('app.string.character_persona_save'),
          first:()=>{this.reload();},second:()=>{this.saveAction();}})
      }else{this.saveAction()}
    }.width('100%').padding({top:S.Lg,bottom:S.Lg})
  }
  @Builder private fields(){
    if(this.editing){
      Column(){this.editor()}.width('100%').padding(S.Lg)
    }else{
      Column(){
        Text(this.characterId?$r('app.string.character_memory_description_hint'):$r('app.string.character_persona_description_hint'))
          .fontSize(T.Subhead).lineHeight($r('app.float.pang_character_message_line')).fontColor($r('app.color.pang_text_secondary'))
          .width('100%').padding({left:S.Xs,right:S.Xs,top:14,bottom:14})
        if(this.ready){this.form()}
        if(this.ready||!this.busy){this.actions()}
        if(this.notice){
          Text(this.notice).id('character-notes-notice').fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
        }
      }.width('100%').padding({left:S.Lg,right:S.Lg,bottom:S.Lg}).alignItems(HorizontalAlign.Start)
    }
  }
  build(){
    MiuixScaffoldPage({title:this.title(),pageColor:$r('app.color.pang_grouped_canvas'),
      onBack:()=>{if(!this.busy&&!this.closeEditor())this.onBack();},compactTitle:true,alignContentTop:true,content:()=>{this.fields();}})
  }
}
