// User-selected ZIP packages contribute instructions only after an explicit switch.
import { SkillTransferDialog } from './SkillTransferDialog';
import { renderKey } from '../../../core/eta/renderKey';
import { ImportedSkill,SkillReference,UserSkills } from '../../../core/pang/tools/userSkills';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaPreferenceGroupTitle } from '../../eta/components/EtaPreferenceStyle';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
export struct UserSkillSettings {
  store:UserSkills|undefined=undefined;
  @State private rows:ImportedSkill[]=[];
  @State private busy:boolean=false;
  @State private notice:ResourceStr='';
  @State private review:ImportedSkill|null=null;
  @State private deleting:boolean=false;
  private dialog?:CustomDialogController;
  private reviewedAt:number=0;
  aboutToDisappear():void{this.dialog?.close();this.dialog=undefined;}
  private transfer(source?:ImportedSkill):void{
    if(!this.store||this.busy)return;
    this.notice='';this.deleting=false;
    this.reviewedAt=this.store.version;
    const version=this.reviewedAt;
    this.dialog=new CustomDialogController({
      customStyle:true,alignment:source?DialogAlignment.Bottom:DialogAlignment.Center,closeAnimation:{duration:0},
      builder:SkillTransferDialog({source:source,isCurrent:()=>this.store?.version===version,
        record:(stage:string)=>this.store?.record(stage),onReview:(item:ImportedSkill):void=>{this.review=item;}})
    });
    this.dialog.open();
  }
  aboutToAppear():void{this.rows=this.store?.list()||[];}
  private async selectFile():Promise<void>{
    if(this.busy||!this.store)return;
    this.busy=true;this.notice='';this.deleting=false;
    this.reviewedAt=this.store.version;
    try{this.review=await this.store.pick();}
    catch(_){this.notice=$r('app.string.state_unable_to_read_skill_pack_a53563');}
    finally{this.busy=false;}
  }
  private async change(id:string,value:ImportedSkill|boolean|null):Promise<void>{
    if(this.busy||!this.store)return;
    this.busy=true;this.notice='';
    try{
      if(value&&typeof value==='object'){
        const replace=this.rows.some((item:ImportedSkill)=>item.id===id);
        await this.store.installReviewed([value],this.reviewedAt,replace?id:undefined);
      }else{
        await this.store.change(id,value);
      }
      this.rows=this.store.list();this.review=null;
      this.notice=value===null?$r('app.string.state_skill_has_been_deleted_34c29b'):$r('app.string.speech_saved');
    }catch(_){this.notice=$r('app.string.state_unable_to_update_skills_04e56c');}
    finally{this.busy=false;}
  }
  @Builder private referencePreview(item:ImportedSkill){
    if(item.references?.length){
      ForEach(item.references,(ref:SkillReference)=>{
        Text(ref.path).fontSize(F.Body2).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).width('100%')
        Scroll(){Text(ref.content).width('100%').fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))}
          .constraintSize({maxHeight:160}).width('100%')
      },(ref:SkillReference)=>ref.path)
    }else if(item.loadedReferences?.length){
      Text(item.loadedReferences.join('\n')).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.InApp).width('100%')
    }
  }
  @Builder private row(item:ImportedSkill){
    Column(){
      EtaSwitchPreference({title:item.name,summary:item.description,checked:item.active,isEnabled:!this.busy,
        onCheckedChange:(v:boolean)=>{void this.change(item.id,v);}})
      if(item.loadedReferences?.length){
        Text(item.loadedReferences.join('\n')).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))
          .copyOption(CopyOptions.InApp).width('100%').padding(S.Dp8)
      }
      if(item.transferLink||item.archiveParts){
        EtaTextButton({text:$r('app.string.skill_transfer_share'),controlId:'skill-share-'+item.id,
          onAction:()=>{this.transfer(item);}})
      }
      EtaTextButton({text:$r('app.string.ui_delete_user_skills_f319a9'),onAction:()=>{this.deleting=true;this.review=item;}})
    }.width('100%')
  }
  build(){
    Column({space:S.Dp8}){
      EtaPreferenceGroupTitle({title:$r('app.string.ui_user_skills_748e7f')})
      if(this.notice!==''){Text(this.notice).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))}
      if(this.review){
        Text(this.review.name).fontSize(F.Body1).fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_text_primary'))
        Text(this.deleting?$r('app.string.skills_delete_summary',this.review.name):this.review.description).fontColor($r('app.color.pang_text_primary'))
        if(!this.deleting){
          if(this.review.assetPaths?.length){
            Text(this.review.assetPaths.join('\n')).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))
              .width('100%').copyOption(CopyOptions.InApp)
          }
          this.referencePreview(this.review)
          Scroll(){Text(this.review.instructions).width('100%').fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))}
            .constraintSize({maxHeight:200}).width('100%')
        }
        Row(){
          EtaTextButton({text:$r('app.string.action_cancel'),onAction:()=>{this.review=null;}})
          EtaTextButton({controlId:'skill-accept-review',text:!this.deleting&&this.rows.some((i:ImportedSkill)=>i.id===this.review?.id)?$r('app.string.skills_replace'):$r('app.string.action_confirm'),
            primary:true,onAction:()=>{if(this.review)void this.change(this.review.id,this.deleting?null:this.review);}})
        }
      }else{
        EtaTextButton({text:$r('app.string.skills_import_zip'),controlId:'skill-import-zip',onAction:()=>{void this.selectFile();}})
        EtaTextButton({text:$r('app.string.skill_transfer_paste'),controlId:'skill-paste-link',onAction:()=>this.transfer()})
        ForEach(this.rows,(item:ImportedSkill)=>{this.row(item)},(item:ImportedSkill)=>renderKey(item.id,item))
      }
    }.width('100%').padding(S.Dp12).enabled(!this.busy)
  }
}
