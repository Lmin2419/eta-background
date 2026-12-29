// Ported from ui/screens/skills/{AgentSkillsScreen,SkillImportPreview}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// User-selected ZIP packages contribute instructions only after an explicit switch.
import { SkillTransferDialog } from './SkillTransferDialog';
import { renderKey } from '../../../core/eta/renderKey';
import { ImportedSkill,SkillReference,UserSkills } from '../../../core/pang/tools/userSkills';
import { EmptyEtaSlot } from '../../eta/components/EtaCard';
import { SkillSwitchRow49 } from './SkillSwitchRow49';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceGroup, EtaPreferenceIcon, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
export struct UserSkillSettings {
  @BuilderParam builtins:()=>void=EmptyEtaSlot;
  @BuilderParam removed:()=>void=EmptyEtaSlot;
  @Prop builtinCount:number=0;
  @Prop parentBusy:boolean=false;
  @State private installing:boolean=false;
  store:UserSkills|undefined=undefined;
  @State private rows:ImportedSkill[]=[];
  @State private busy:boolean=false;
  @State private notice:ResourceStr='';
  @State private review:ImportedSkill|null=null;
  @State private deleting:boolean=false;
  @State private reviewing:boolean=false;
  @State private rejected:boolean=false;
  private disposed:boolean=false;
  private dialog?:CustomDialogController;
  private reviewedAt:number=0;
  aboutToDisappear():void{this.disposed=true;this.dialog?.close();this.dialog=undefined;}
  private transfer(source?:ImportedSkill):void{
    if(!this.store||this.busy)return;
    this.notice='';this.deleting=false;
    this.reviewedAt=this.store.version;
    const version=this.reviewedAt;
    this.dialog=new CustomDialogController({
      customStyle:true,alignment:source?DialogAlignment.Bottom:DialogAlignment.Center,closeAnimation:{duration:0},
      builder:SkillTransferDialog({source:source,isCurrent:()=>this.store?.version===version,
        record:(stage:string)=>this.store?.record(stage),onReview:(item:ImportedSkill):void=>{this.openReview(item,false);}})
    });
    this.dialog.open();
  }
  private openReview(item:ImportedSkill,deleting:boolean):void{
    if(this.disposed)return;
    this.review=item;this.deleting=deleting;this.rejected=false;this.reviewing=true;
    if(deleting)this.reviewedAt=this.store?.version??-1;
  }
  @State private ratio:number=1;
  private measure():void{
    const ui=this.getUIContext(),scale=ui.px2vp(ui.fp2px(16))/16;
    if(Number.isFinite(scale)&&scale>0&&scale!==this.ratio)this.ratio=scale;
  }
  private scaledValue(normal:number,large:number):number{
    return normal+(large-normal)*Math.min(1,Math.max(0,this.ratio-1));
  }
  aboutToAppear():void{this.measure();this.disposed=false;this.rows=this.store?.list()||[];}
  private async selectFile():Promise<void>{
    if(this.busy||!this.store)return;
    this.busy=true;this.installing=true;this.notice='';this.deleting=false;
    this.reviewedAt=this.store.version;
    try{
      const item=await this.store.pick();
      if(item)this.openReview(item,false);
    }
    catch(error){
      const image=(error as Error).message==='INVALID_SKILL_IMAGE';
      this.store.record(image?'skill QR read':'skill package read');
      if(!this.disposed)this.notice=image?$r('app.string.skill_transfer_invalid'):$r('app.string.state_unable_to_read_skill_pack_a53563');
    }
    finally{this.busy=false;this.installing=false;}
  }
  private async change(id:string,value:ImportedSkill|boolean|null):Promise<void>{
    if(this.busy||!this.store)return;
    this.busy=true;this.notice='';
    try{
      if(typeof value!=='boolean'&&this.reviewedAt!==this.store.version)throw Error('SKILL_CHANGED');
      if(value&&typeof value==='object'){
        this.installing=true;
        const replace=this.rows.some((item:ImportedSkill)=>item.id===id);
        await this.store.installReviewed([value],this.reviewedAt,replace?id:undefined);
      }else{
        await this.store.change(id,value);
      }
      if(this.disposed)return;
      this.rows=this.store.list();
      this.reviewing=false;
      this.notice=value===null?$r('app.string.state_skill_has_been_deleted_34c29b'):$r('app.string.speech_saved');
    }catch(_){
      this.store.record(value===null?'skill delete':typeof value==='boolean'?'skill switch':'skill install');
      if(this.disposed)return;
      this.rows=this.store.list();
      this.rejected=true;
      this.notice=$r('app.string.state_unable_to_update_skills_04e56c');
    }
    finally{this.busy=false;this.installing=false;}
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
  private replacing():boolean{
    return !this.deleting&&!!this.review&&this.rows.some(item=>item.id===this.review?.id);
  }
  @Builder private row(item:ImportedSkill){
    Column(){
      SkillSwitchRow49({item:{id:item.id,name:item.name,description:item.description},checked:item.active,
        controlId:'user-skill-'+item.id,available:!this.busy&&!this.parentBusy,
        onShare:item.transferLink||item.archiveParts?()=>this.transfer(item):undefined,
        onDelete:()=>this.openReview(item,true),onToggle:(v:boolean)=>{void this.change(item.id,v);}})
      if(item.loadedReferences?.length){
        Text(item.loadedReferences.join('\n')).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))
          .copyOption(CopyOptions.InApp).width('100%').padding(S.Dp8)
      }
    }.width('100%')
  }
  @Builder private importIcon(){
    if(this.installing){
      Stack(){LoadingProgress().width(20).height(20)}.width(24).height(24)
    }else{
      EtaPreferenceIcon({optical:true,icon:$r('app.media.pang_symbol_folder_zip')})
    }
  }
  @Builder private linkIcon(){EtaPreferenceIcon({optical:true,icon:$r('app.media.pang_symbol_link')})}
  @Builder private confirmation(){
    Column({space:S.Dp12}){
      if(this.review){
        Text(this.deleting?$r('app.string.ui_delete_user_skills_f319a9'):
          this.replacing()?$r('app.string.ui_replace_user_skills_250e98'):$r('app.string.skill_package_preview'))
          .fontSize(F.Title4).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_background'))
          .textAlign(TextAlign.Center).id('skill-review-title')
        Text(this.review.name).fontSize(F.Body1).fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_text_primary'))
        Text(this.deleting?$r('app.string.skills_delete_summary',this.review.name):this.review.description).fontColor($r('app.color.pang_text_primary'))
        if(this.replacing()){
          Text($r('app.string.skills_replace_summary',this.review.name,this.review.id))
            .fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary')).id('skill-replace-warning')
        }
        if(!this.deleting){
          if(this.review.assetPaths?.length){
            Text(this.review.assetPaths.join('\n')).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))
              .width('100%').copyOption(CopyOptions.InApp)
          }
          this.referencePreview(this.review)
          Scroll(){Text(this.review.instructions).width('100%').fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))}
            .constraintSize({maxHeight:200}).width('100%')
        }
        if(this.rejected){
          Text($r('app.string.state_unable_to_update_skills_04e56c')).id('skill-review-error').fontColor($r('app.color.miuix_error'))
        }
        Row({space:S.Dp8}){
          Column(){
            EtaTextButton({controlId:'skill-review-cancel',text:$r('app.string.action_cancel'),fill:true,
              isEnabled:!this.busy,onAction:()=>{this.reviewing=false;}})
          }.layoutWeight(1)
          Column(){
            EtaTextButton({controlId:'skill-accept-review',text:this.deleting?$r('app.string.action_confirm'):
              this.rows.some((i:ImportedSkill)=>i.id===this.review?.id)?$r('app.string.skills_replace'):$r('app.string.skill_package_install'),
              primary:!this.deleting,destructive:this.deleting,fill:true,isEnabled:!this.busy&&!this.rejected,
              onAction:()=>{if(this.review)void this.change(this.review.id,this.deleting?null:this.review);}})
          }.layoutWeight(1)
        }.width('100%')
      }
    }.width('100%').padding({left:22,right:22,top:16,bottom:20})
  }
  @Builder private heading(title:Resource){
    Text(title).width('100%').fontSize(this.scaledValue(13,12.5)).lineHeight(this.scaledValue(18,18.5)+'fp')
      .fontColor($r('app.color.pang_text_secondary')).padding({left:32,right:32,top:1,bottom:6})
  }
  @Builder private installOption(archive:boolean){
    Row({space:16}){
      if(archive){this.importIcon()}else{this.linkIcon()}
      Column({space:1}){
        Text(archive?(this.installing?$r('app.string.skills_checking_package'):$r('app.string.skills_import_zip')):$r('app.string.skill_transfer_paste'))
          .fontSize(this.scaledValue(17,14.5)).lineHeight(this.scaledValue(24,21.5)+'fp').fontColor($r('app.color.pang_text_primary')).width('100%')
        if(archive){
          Text(this.installing?$r('app.string.skills_installing_package'):$r('app.string.layout_skills_choose_package'))
            .fontSize(this.scaledValue(13,12.5)).lineHeight(this.scaledValue(20,18)+'fp').fontColor($r('app.color.pang_text_secondary')).width('100%')
        }
      }.layoutWeight(1)
    }.width('100%').padding({left:16,right:16,top:archive?10:this.scaledValue(9,10),bottom:archive?10:this.scaledValue(11,12)})
      .constraintSize({minHeight:archive?this.scaledValue(66,136.5):this.scaledValue(50,62)})
      .id(archive?'skill-import-zip':'skill-paste-link').enabled(!this.installing)
      .accessibilityText(archive?$r('app.string.skills_import_zip'):$r('app.string.skill_transfer_paste'))
      .onClick(()=>{if(archive){void this.selectFile();}else this.transfer();})
  }
  build(){
    Column(){
      this.heading($r('app.string.ui_install_087db6'))
      EtaPreferenceGroup(){
        this.installOption(true)
        EtaPreferenceDivider()
        this.installOption(false)
      }
      if(this.notice!==''){Text(this.notice).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary')).id('skill-result')}
      this.builtins()
      if(this.rows.length>0){
        this.heading($r('app.string.ui_user_skills_748e7f'))
        EtaPreferenceGroup(){
          ForEach(this.rows,(item:ImportedSkill,index:number)=>{
            if(index>0){EtaPreferenceDivider({hasLeading:false})}
            this.row(item)
          },(item:ImportedSkill,index:number)=>renderKey(item.id,item)+String(index>0))
        }
      }
      this.removed()
      if(!this.builtinCount&&!this.rows.length){
        EtaPreferenceGroup(){
          EtaPreferenceRow({title:$r('app.string.ui_no_skills_installed_yet_4e960f'),
            summary:$r('app.string.layout_skills_choose_package'),onAction:()=>{void this.selectFile();}})
          EtaTextButton({controlId:'skill-empty-import',text:$r('app.string.skills_import_zip'),onAction:()=>{void this.selectFile();}})
        }
      }
    }.width('100%').onAreaChange(()=>this.measure()).enabled(!this.busy&&!this.parentBusy)
      .bindSheet($$this.reviewing,this.confirmation,{
        height:SheetSize.FIT_CONTENT,showClose:false,backgroundColor:$r('app.color.miuix_surface'),
        keyboardAvoidMode:SheetKeyboardAvoidMode.TRANSLATE_AND_SCROLL,
        onWillDismiss:(action:DismissSheetAction)=>{if(!this.busy)action.dismiss();},
        onDisappear:()=>{if(!this.reviewing){this.review=null;this.deleting=false;}}
      })
  }
}
