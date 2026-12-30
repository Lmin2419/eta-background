// Adapted from ui/screens/characters/CharacterEditorScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../core/eta/typedText';
import { CharacterDraft,CharacterField,characterField,changeGreeting,editCharacter,
  setCharacterField } from '../../../core/pang/library/characterDraft';
import { firstLine } from '../../../core/pang/library/worldbook';
import { PangSpacing as S,PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaComponentSizes as D } from '../../../core/eta/tokens';
import { EtaPreferenceDivider,EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { EtaArrowPreference,EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { CharacterFormField } from './CharacterWorldbookEditor';

function label(field:CharacterField):Resource{
  if(field==='first_mes')return $r('app.string.character_greeting_default');
  if(field==='personality')return $r('app.string.character_field_personality');
  if(field==='scenario')return $r('app.string.character_field_scenario');
  if(field==='mes_example')return $r('app.string.character_field_example_messages');
  if(field==='system_prompt')return $r('app.string.character_field_system_prompt');
  if(field==='post_history_instructions')return $r('app.string.character_field_post_history_instructions');
  if(field==='creator_notes')return $r('app.string.character_field_creator_notes');
  if(field==='tags')return $r('app.string.character_field_tags');
  if(field==='creator')return $r('app.string.character_field_creator');
  return $r('app.string.character_field_version');
}

@Component
export struct CharacterFieldPage {
  private typed:TypedText=new TypedText();
  @Prop field:CharacterField='first_mes';
  @Prop draft:CharacterDraft=editCharacter();
  @Prop active:boolean=true;
  onDraft:(value:CharacterDraft)=>void=()=>{};
  onBack:()=>void=()=>{};
  @Builder private form(){
    TextArea({text:this.typed.show(characterField(this.draft,this.field)),placeholder:label(this.field)})
      .fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface'))
      .constraintSize({minHeight:T.BodyLineHeight*(this.field==='mes_example'?4:2)+S.Xxxl})
      .padding(S.Lg).enabled(this.active).width('100%').id('character-edit-'+this.field)
      .onChange((value:string)=>this.onDraft(setCharacterField(this.draft,this.field,this.typed.typed(value))))
  }
  build(){
    MiuixScaffoldPage({title:label(this.field),compactTitle:true,alignContentTop:true,
      onBack:()=>this.onBack(),content:()=>{this.form();}})
  }
}

// Retain the preference row's focus, gesture, sizing and disabled state.
// CharacterPagesRenderTest exercises both the CJK and Latin font metrics.
// Let the actual title and summary wrap before measuring the row.
@Component
export struct CharacterFieldLink {
  @Prop controlId:string='';
  @Prop title:Resource=$r('app.string.character_editor_advanced_title');
  @Prop summary:ResourceStr='';
  @Prop isEnabled:boolean=true;
  @Prop hasLeading:boolean=false;
  onAction:()=>void=()=>{};
  @Builder private labels(){
    Column(){
      Text(this.title).fontSize(T.RowTitle).lineHeight($r('app.float.pang_character_field_line')).width('100%')
        .fontColor(this.isEnabled?$r('app.color.pang_text_primary'):$r('app.color.miuix_disabled_on_secondary_variant'))
      if(this.summary!==''){
        Text(this.summary).fontSize(T.Footnote).lineHeight($r('app.float.pang_character_summary_line')).width('100%')
          .margin({top:$r('app.float.pang_character_summary_gap')})
          .fontColor(this.isEnabled?$r('app.color.pang_text_secondary'):$r('app.color.miuix_disabled_on_secondary_variant'))
      }
    }.width('100%').constraintSize({minHeight:this.summary===''?0:46}).justifyContent(FlexAlign.Center)
  }
  @Builder private trailing(){
    Image($r('app.media.ic_rounded_chevron_right')).width(S.Xl).height(S.Xl)
      .margin({left:S.Sm}).offset({x:7}).matchTextDirection(true).accessibilityLevel('no')
      .fillColor(this.isEnabled?$r('app.color.pang_text_tertiary'):$r('app.color.miuix_disabled_on_surface'))
  }
  @Builder private identity(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_face'),optical:true,color:$r('app.color.pang_text_secondary')})
  }
  build(){
    EtaPreferenceRow({controlId:this.controlId,title:this.title,hasCustomTitle:true,titleAction:()=>{this.labels();},
      isEnabled:this.isEnabled,hasLeading:this.hasLeading,startAction:()=>{this.identity();},
      hasActions:true,endActions:()=>{this.trailing();},onAction:this.onAction})
  }
}

@Component
export struct CharacterEditorFields {
  @Prop draft:CharacterDraft=editCharacter();
  @Prop active:boolean=true;
  @Prop advanced:boolean=false;
  @Prop largeText:boolean=false;
  onDraft:(value:CharacterDraft)=>void=()=>{};
  onForm:(field:CharacterField)=>void=()=>{};
  onToggle:()=>void=()=>{};
  @Builder private section(title:Resource){
    Text(title).fontSize(T.Footnote).lineHeight($r('app.float.pang_character_group_line')).fontColor($r('app.color.pang_text_secondary'))
      .width('100%').padding({left:S.Lg,right:S.Lg,top:4,bottom:6})
  }
  @Builder private choice(field:CharacterField){
    EtaArrowPreference({title:label(field),summary:firstLine(characterField(this.draft,field)),isEnabled:this.active,
      controlId:'character-field-'+field,onAction:()=>this.onForm(field)})
  }
  @Builder private single(field:CharacterField){
    CharacterFormField({label:label(field),value:characterField(this.draft,field),active:this.active,largeText:this.largeText,
      controlId:'character-field-'+field,onEdit:(value:string)=>this.onDraft(setCharacterField(this.draft,field,value))})
  }
  // Each greeting has its own edit history. Removing a row must shift its
  // history with the text, otherwise the next greeting may inherit a stale edit.
  private histories:TypedText[]=[];
  private greetingText(index:number):TypedText{
    while(this.histories.length<=index)this.histories.push(new TypedText());
    return this.histories[index];
  }
  private removeGreeting(index:number):void{
    this.histories.splice(index,1);
    this.onDraft(changeGreeting(this.draft,index));
  }
  @Builder private alternative(index:number){
    Row(){
      TextArea({text:this.greetingText(index).show(this.draft.alternatives[index]),placeholder:$r('app.string.character_greeting_numbered',index+2)})
        .id('character-greeting-'+index).accessibilityText($r('app.string.character_greeting_numbered',index+2))
        .minLines(2).maxLines(14).layoutWeight(1).fontSize(T.Body).padding(S.Sm).margin({top:S.Xs,bottom:S.Xs})
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).enabled(this.active)
        .onChange((value:string)=>this.onDraft(changeGreeting(this.draft,index,this.greetingText(index).typed(value))))
      Button({type:ButtonType.Circle}){
        Image($r('app.media.ic_rounded_close')).width(S.Xl).height(S.Xl).fillColor($r('app.color.pang_text_secondary'))
      }.width(D.Dp44).height(D.Dp44).padding(D.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .accessibilityText($r('app.string.character_greeting_remove')).id('character-greeting-remove-'+index)
        .enabled(this.active).onClick(()=>this.removeGreeting(index))
    }.width('100%').padding({left:S.Lg,right:S.Xs})
  }
  @Builder private plus(){
    EtaPreferenceIcon({icon:$r('app.media.pang_symbol_add'),optical:true,color:$r('app.color.pang_text_secondary')})
  }
  build(){
    Column(){
      this.section($r('app.string.character_section_greetings'))
      Column(){
        this.choice('first_mes')
        EtaPreferenceDivider({hasLeading:false})
        ForEach(this.draft.alternatives.map((_value:string,index:number)=>index),
          (index:number)=>{
            this.alternative(index)
            EtaPreferenceDivider({hasLeading:false})
          },(index:number)=>String(index))
        EtaPreferenceRow({title:$r('app.string.character_greeting_add_alternate'),controlId:'character-greeting-add',
          hasLeading:true,startAction:()=>{this.plus();},isEnabled:this.active,
          onAction:()=>this.onDraft(changeGreeting(this.draft,this.draft.alternatives.length,''))})
      }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true)
      Column(){
        CharacterFieldLink({title:$r('app.string.character_editor_advanced_title'),summary:$r('app.string.character_editor_advanced_summary'),
          controlId:'character-advanced',isEnabled:this.active,onAction:this.onToggle})
      }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true)
        .constraintSize({minHeight:66}).justifyContent(FlexAlign.Center).margin({top:8,bottom:8})
      if(this.advanced){
        Column(){
          this.choice('personality')
          EtaPreferenceDivider({hasLeading:false})
          this.choice('scenario')
          EtaPreferenceDivider({hasLeading:false})
          this.choice('mes_example')
        }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true)
        this.section($r('app.string.character_section_prompts'))
        Column(){
          this.choice('system_prompt')
          EtaPreferenceDivider({hasLeading:false})
          this.choice('post_history_instructions')
        }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true)
        this.section($r('app.string.character_section_credits'))
        Column(){
          this.choice('creator_notes')
          EtaPreferenceDivider({hasLeading:false})
          this.choice('tags')
          EtaPreferenceDivider({hasLeading:false})
          this.single('creator')
          EtaPreferenceDivider({hasLeading:false})
          this.single('character_version')
        }.width('100%').backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).clip(true)
      }
    }.width('100%')
  }
}
