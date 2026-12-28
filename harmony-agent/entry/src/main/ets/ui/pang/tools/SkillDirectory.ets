// Read-only portion of Android AgentSkillsScreen / SkillSwitchRow at bc970716.
// Not a complete Skills screen or a route. A host must supply real metadata; no operation port.
import { SkillDirectoryGroups, SkillDirectoryItem } from '../../../core/pang/tools/skillDirectory';
import { renderKey } from '../../../core/eta/renderKey';
import { EtaComponentSizes as S, EtaPreferenceDefaults as P, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { ItemDescriptionDialog } from '../../eta/components/EtaDialogs';

@Component
struct SkillDescriptionRow {
  @Prop item:SkillDirectoryItem={id:'',name:'',description:''};
  @Prop isBundled:boolean=false;
  @State private menuVisible:boolean=false;
  private descriptionDialog?:CustomDialogController;
  aboutToDisappear():void{this.descriptionDialog?.close();}
  private description():ResourceStr{
    // Only translate the packaged catalog. Preserve installed and user metadata verbatim.
    if(this.isBundled){
      if(this.item.id==='self-improving-agent')return $r('app.string.pang_skill_improvement_description');
      if(this.item.id==='skill-creator')return $r('app.string.pang_skill_creator_description');
      if(this.item.id==='skill-installer')return $r('app.string.pang_skill_installer_description');
    }
    return this.item.description.trim()?this.item.description:$r('app.string.skills_no_description');
  }
  private showDescription():void{
    this.menuVisible=false;
    this.descriptionDialog=new CustomDialogController({builder:ItemDescriptionDialog({title:this.item.name,description:this.description()}),customStyle:true,closeAnimation:{duration:0}});
    this.descriptionDialog.open();
  }
  @Builder private menu(){Menu(){MenuItem({content:$r('app.string.ui_view_description')}).id('pang-skill-description-'+this.item.id).onClick(()=>this.showDescription())}}
  build(){
    Row(){
      Column(){
        Text(this.item.name).width('100%').maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_background'))
        Text(this.description()).width('100%').maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({top:S.Dp2})
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      Button({type:ButtonType.Normal}){Image($r('app.media.ic_rounded_more_horiz')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.miuix_on_surface_variant_actions'))}
        .width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).id('pang-skill-more-'+this.item.id)
        .accessibilityText($r('app.string.skills_more_named',this.item.name)).onClick(()=>{this.menuVisible=true;})
        .bindMenu(this.menuVisible,this.menu,{onDisappear:()=>{this.menuVisible=false;}})
    }.width('100%').constraintSize({minHeight:P.RowMinHeight}).padding({left:P.SidePadding,right:P.SidePadding,top:S.Dp12,bottom:S.Dp12}).id('pang-skill-row-'+this.item.id)
  }
}

// A named ArkUI component, like the description row, ensures the native
// Text constructor is compiled as UI rather than left inside a nested callback.
@Component
struct RemovedSkillRow {
  @Prop item:SkillDirectoryItem={id:'',name:'',description:''};
  build(){
    Text(this.item.name).width('100%').fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_background'))
      .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).constraintSize({minHeight:P.RowMinHeight}).padding({left:P.SidePadding,right:P.SidePadding,top:S.Dp12,bottom:S.Dp12}).id('pang-skill-removed-'+this.item.id)
  }
}

interface SkillGroupView {title:ResourceStr;items:SkillDirectoryItem[];}

@Component
export struct SkillDirectory {
  @Prop groups:SkillDirectoryGroups|null=null;
  /** Bundled metadata only; no installed/user/removal status is inferred. */
  @Prop bundled:SkillDirectoryItem[]|null=null;
  @Builder private installedRows(items:SkillDirectoryItem[]){
    ForEach(items,(item:SkillDirectoryItem,index:number)=>{
      if(index>0){EtaPreferenceDivider({hasLeading:false})}
      SkillDescriptionRow({item:item,isBundled:this.bundled!==null})
    },(item:SkillDirectoryItem,index:number)=>renderKey(item.id,item)+String(index>0))
  }
  @Builder private removedRows(items:SkillDirectoryItem[]){
    ForEach(items,(item:SkillDirectoryItem,index:number)=>{
      if(index>0){EtaPreferenceDivider({hasLeading:false})}
      RemovedSkillRow({item:item})
    },(item:SkillDirectoryItem,index:number)=>renderKey(item.id,item.name)+String(index>0))
  }
  @Builder private installed(group:SkillGroupView){
    EtaPreferenceGroupTitle({title:group.title})
    // Match the working ModelPresetsScreen named row builder: do not place
    // a captured ForEach inside an inline BuilderParam callback.
    ForEach([group.items],(items:SkillDirectoryItem[])=>{
      EtaPreferenceGroup({content:()=>{this.installedRows(items);}})
    },(items:SkillDirectoryItem[])=>renderKey('skill-installed-group',items))
  }
  @Builder private removed(group:SkillGroupView){
    EtaPreferenceGroupTitle({title:group.title})
    ForEach([group.items],(items:SkillDirectoryItem[])=>{
      EtaPreferenceGroup({content:()=>{this.removedRows(items);}})
    },(items:SkillDirectoryItem[])=>renderKey('skill-removed-group',items))
  }
  build(){Column(){
    if(this.bundled!==null){
      if(this.bundled.length){this.installed({title:$r('app.string.ui_built_in_skills_1ceedf'),items:this.bundled})}
    }else if(this.groups){
      if(this.groups.builtin.length){this.installed({title:$r('app.string.ui_built_in_skills_1ceedf'),items:this.groups.builtin})}
      if(this.groups.user.length){this.installed({title:$r('app.string.ui_user_skills_748e7f'),items:this.groups.user})}
      if(this.groups.removed.length){this.removed({title:$r('app.string.ui_removed_4e5c49'),items:this.groups.removed})}
    }
  }.width('100%')}
}
