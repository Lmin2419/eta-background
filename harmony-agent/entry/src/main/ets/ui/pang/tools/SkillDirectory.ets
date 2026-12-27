// Read-only portion of Android AgentSkillsScreen / SkillSwitchRow at bc970716.
// Not a complete Skills screen or a route. A host must supply real metadata; no operation port.
import { SkillDirectoryGroups, SkillDirectoryItem } from '../../../core/pang/tools/skillDirectory';
import { EtaComponentSizes as S, EtaPreferenceDefaults as P, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { ItemDescriptionDialog } from '../../eta/components/EtaDialogs';

@Component
struct SkillDescriptionRow {
  @Prop item:SkillDirectoryItem={id:'',name:'',description:''};
  @State private menuVisible:boolean=false;
  private descriptionDialog?:CustomDialogController;
  aboutToDisappear():void{this.descriptionDialog?.close();}
  private description():ResourceStr{return this.item.description.trim()?this.item.description:$r('app.string.skills_no_description');}
  private showDescription():void{
    this.menuVisible=false;
    this.descriptionDialog=new CustomDialogController({builder:ItemDescriptionDialog({title:this.item.name,description:this.description()}),customStyle:true});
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
        .width(S.Dp44).height(S.Dp44).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).id('pang-skill-more-'+this.item.id)
        .accessibilityText($r('app.string.skills_more_named',this.item.name)).onClick(()=>{this.menuVisible=true;})
        .bindMenu(this.menuVisible,this.menu,{onDisappear:()=>{this.menuVisible=false;}})
    }.width('100%').constraintSize({minHeight:P.RowMinHeight}).padding({left:P.SidePadding,right:P.SidePadding,top:S.Dp12,bottom:S.Dp12}).id('pang-skill-row-'+this.item.id)
  }
}

@Component
export struct SkillDirectory {
  @Prop groups:SkillDirectoryGroups|null=null;
  @Builder private installed(title:ResourceStr,items:SkillDirectoryItem[]){
    EtaPreferenceGroupTitle({title:title})
    EtaPreferenceGroup({content:()=>{ForEach(items,(item:SkillDirectoryItem,index:number)=>{
      if(index>0){EtaPreferenceDivider({hasLeading:false})}
      SkillDescriptionRow({item:item})
    },(item:SkillDirectoryItem)=>item.id)}})
  }
  @Builder private removed(items:SkillDirectoryItem[]){
    EtaPreferenceGroupTitle({title:$r('app.string.ui_removed_4e5c49')})
    EtaPreferenceGroup({content:()=>{ForEach(items,(item:SkillDirectoryItem,index:number)=>{
      if(index>0){EtaPreferenceDivider({hasLeading:false})}
      Text(item.name).width('100%').fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_background'))
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).constraintSize({minHeight:P.RowMinHeight}).padding({left:P.SidePadding,right:P.SidePadding,top:S.Dp12,bottom:S.Dp12}).id('pang-skill-removed-'+item.id)
    },(item:SkillDirectoryItem)=>item.id)}})
  }
  build(){Column(){
    if(this.groups){
      if(this.groups.builtin.length){this.installed($r('app.string.ui_built_in_skills_1ceedf'),this.groups.builtin)}
      if(this.groups.user.length){this.installed($r('app.string.ui_user_skills_748e7f'),this.groups.user)}
      if(this.groups.removed.length){this.removed(this.groups.removed)}
    }
  }.width('100%')}
}
