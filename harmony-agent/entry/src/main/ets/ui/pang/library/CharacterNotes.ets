// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/characters/
// CharacterContextScreens.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangLocalRoleRepository } from '../../../core/role/localRoleLibrary';
import { PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaPreferenceGroup } from '../../eta/components/EtaPreferenceStyle';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';

@Component
export struct CharacterNotes {
  repository:PangLocalRoleRepository|null=null;
  characterId:string='';
  onBack:()=>void=()=>{};
  @State private name:string='';
  @State private content:string='';
  @State private notice:Resource|null=null;
  @State private busy:boolean=false;
  @State private ready:boolean=false;
  private opened:string='';
  private generation:number=0;
  aboutToAppear():void{void this.load();}
  aboutToDisappear():void{this.generation++;this.name='';this.content='';this.opened='';}
  private async load():Promise<void>{
    if(!this.repository||this.busy)return;
    const token=++this.generation;
    this.busy=true;this.notice=null;this.ready=false;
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
        const saved=await this.repository.saveMemory(this.characterId,this.content,this.opened);
        if(token!==this.generation)return;
        if(!saved){this.notice=$r('app.string.character_notice_memory_conflict');return;}
        this.opened=this.content;this.notice=$r('app.string.character_notice_memory_saved');
      }else{
        const name=this.name.trim()||this.getUIContext().getHostContext()!.resourceManager.getStringSync($r('app.string.character_default_user_name').id);
        await this.repository.savePersona({name,description:this.content});
        if(token===this.generation)this.onBack();
      }
    }catch(_){
      if(token===this.generation)this.notice=this.characterId?$r('app.string.character_error_save_memory'):$r('app.string.character_error_save_persona');
    }finally{if(token===this.generation)this.busy=false;}
  }
  @Builder private form(){
    Column({space:S.Sm}){
      if(this.characterId===''){
        Text(this.labelName()).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        TextInput({text:this.name}).id('character-persona-name').maxLength(256).enabled(this.ready&&!this.busy)
          .accessibilityText(this.labelName()).onChange((value:string)=>{this.name=value;})
      }
      Text(this.labelContent()).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      TextArea({text:this.content}).fontSize(T.Body).minLines(this.characterId?10:6)
        .enabled(this.ready&&!this.busy).accessibilityText(this.labelContent())
        .id('character-notes-content').onChange((value:string)=>{this.content=value;})
    }.width('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
  }
  private labelName():Resource{return $r('app.string.character_persona_name_label');}
  private labelContent():Resource{
    return this.characterId?$r('app.string.character_memory_content_label'):$r('app.string.character_persona_identity_label');
  }
  @Builder private fields(){
    Column({space:S.Lg}){
      Text(this.characterId?$r('app.string.character_memory_description_hint'):$r('app.string.character_persona_description_hint'))
        .fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding({left:S.Lg,right:S.Lg})
      EtaPreferenceGroup({content:()=>{this.form();}})
      Row({space:S.Sm}){
        if(this.characterId!==''){
          Column(){
            EtaTextButton({controlId:'character-notes-reload',text:$r('app.string.character_memory_reload'),
              fill:true,isEnabled:!this.busy,onAction:()=>{void this.load();}})
          }.layoutWeight(1)
        }
        Column(){
          EtaTextButton({controlId:'character-notes-save',text:this.characterId?$r('app.string.character_memory_save'):$r('app.string.character_persona_save'),
            fill:true,primary:true,isEnabled:this.ready&&!this.busy,onAction:()=>{void this.save();}})
        }.layoutWeight(1)
      }.width('100%').padding({left:S.Lg,right:S.Lg})
      if(this.notice){
        Text(this.notice).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding({left:S.Lg,right:S.Lg})
      }
    }.width('100%').padding({top:S.Sm,bottom:S.Lg}).alignItems(HorizontalAlign.Start)
  }
  build(){
    MiuixScaffoldPage({title:this.characterId?$r('app.string.character_memory_title'):$r('app.string.character_persona_title'),
      onBack:()=>{if(!this.busy)this.onBack();},compactTitle:true,alignContentTop:true,content:()=>{this.fields();}})
  }
}
