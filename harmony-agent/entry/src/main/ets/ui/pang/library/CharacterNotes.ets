// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/character/
// CharacterPersonaScreen.kt, CharacterMemoryScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangLocalRoleRepository } from '../../../core/role/localRoleLibrary';
import { PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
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
        await this.repository.savePersona({name:this.name,description:this.content});
        if(token===this.generation)this.onBack();
      }
    }catch(_){
      if(token===this.generation)this.notice=this.characterId?$r('app.string.character_error_save_memory'):$r('app.string.character_error_save_persona');
    }finally{if(token===this.generation)this.busy=false;}
  }
  @Builder private fields(){
    Column({space:S.Md}){
      Text(this.characterId?$r('app.string.character_memory_description_hint'):$r('app.string.character_persona_description_hint'))
        .fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      if(this.characterId===''){
        Text($r('app.string.character_persona_name_label')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
        TextInput({text:this.name}).id('character-persona-name').maxLength(256).enabled(this.ready&&!this.busy)
          .onChange((value:string)=>{this.name=value;})
      }
      Text(this.characterId?$r('app.string.character_memory_content_label'):$r('app.string.character_persona_identity_label'))
        .fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      TextArea({text:this.content}).fontSize(T.Body).constraintSize({minHeight:220,maxHeight:360}).enabled(this.ready&&!this.busy)
        .id('character-notes-content').onChange((value:string)=>{this.content=value;})
      if(this.notice){Text(this.notice).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      Button(this.characterId?$r('app.string.character_memory_save'):$r('app.string.character_persona_save'))
        .id('character-notes-save').width('100%').height(S.MinTouchTarget).backgroundColor($r('app.color.pang_primary_button'))
        .fontColor($r('app.color.pang_on_primary_button')).enabled(this.ready&&!this.busy&&(this.characterId!==''||this.name.trim().length>0))
        .onClick(()=>{void this.save();})
      if(this.characterId!==''){
        Button($r('app.string.character_memory_reload')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48}).width('100%').enabled(!this.busy).onClick(()=>{void this.load();})
      }
    }.width('100%').padding(S.Lg).alignItems(HorizontalAlign.Start)
  }
  build(){
    MiuixScaffoldPage({title:this.characterId?$r('app.string.character_memory_title'):$r('app.string.character_persona_title'),
      onBack:()=>{if(!this.busy)this.onBack();},alignContentTop:true,content:()=>{this.fields();}})
  }
}
