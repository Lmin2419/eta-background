import { UserSkillSettings } from './UserSkillSettings';
import { UserSkills } from '../../../core/pang/tools/userSkills';
// Read-only portion of Android AgentSkillsScreen.kt / SkillSwitchRow.kt at bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ActiveSkills } from '../../../core/pang/tools/activeSkills';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { SkillDirectoryItem } from '../../../core/pang/tools/skillDirectory';
import { bundledSkillCatalog } from '../../../core/pang/tools/bundledSkillCatalog';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { SkillDirectory } from './SkillDirectory';

@Component
export struct BundledSkillCatalogScreen {
  userStore:UserSkills|undefined=undefined;
  store:ActiveSkills|undefined=undefined;
  registerBack:(handler:()=>boolean)=>()=>void=()=>()=>{};
  private release:()=>void=()=>{};
  @State private managing:boolean=false;
  @State private busy:boolean=false;
  @State private enabledIds:string[]=[];
  @State private result:ResourceStr='';
  private dismissTimer:number=-1;
  private feedback(message:ResourceStr):void{
    if(this.dismissTimer>=0)clearTimeout(this.dismissTimer);
    this.result=message;
    this.dismissTimer=setTimeout(()=>{this.result='';this.dismissTimer=-1;},3000);
  }
  aboutToAppear():void{
    this.enabledIds=this.store?.snapshot()||[];
    this.release=this.registerBack(()=>{
      if(!this.managing)return false;
      if(!this.busy)this.managing=false;
      return true;
    });
  }
  aboutToDisappear():void{this.release();if(this.dismissTimer>=0)clearTimeout(this.dismissTimer);}
  private async toggle(item:SkillDirectoryItem,enabled:boolean):Promise<void>{
    if(!this.store||this.busy)return;
    this.busy=true;
    try{
      await this.store.set(item.id,enabled);
      this.enabledIds=this.store.snapshot();
      this.feedback(enabled?$r('app.string.skill_enabled_message',item.name):$r('app.string.ui_disabled_0fe5a9'));
    }catch(_){this.feedback($r('app.string.state_the_skill_switch_has_not_changed_please_try_again_la_fa262f'));}
    finally{this.busy=false;}
  }
  onBack:()=>void=()=>{};
  private catalog:SkillDirectoryItem[]|null=bundledSkillCatalog();
  @Builder private switches(){
    if(this.catalog!==null){
      ForEach(this.catalog,(item:SkillDirectoryItem)=>{
        EtaSwitchPreference({title:item.name,summary:this.enabledIds.includes(item.id)?$r('app.string.status_enabled'):$r('app.string.ui_disabled_0fe5a9'),
          controlId:'skill-enable-'+item.id,isEnabled:!this.busy,checked:this.enabledIds.includes(item.id),
          onCheckedChange:(value:boolean)=>{void this.toggle(item,value);}})
      },(item:SkillDirectoryItem)=>item.id)
    }
    if(this.userStore){UserSkillSettings({store:this.userStore})}
  }
  @Builder private pageContent(){
    if(this.managing){this.switches()}else{
    if(this.store&&this.catalog!==null){
      Button($r('app.string.character_detail_section_manage')).id('skill-manage').constraintSize({minHeight:48,minWidth:48})
        .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
        .margin({bottom:S.Dp12}).onClick(()=>{this.result='';this.managing=true;})
    }
    Text($r('app.string.pang_bundled_skill_catalog_note')).fontSize(F.Body2)
      .fontColor($r('app.color.miuix_on_surface_variant_summary'))
      .width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp16}).id('pang-bundled-skills-note')
    if(this.catalog!==null){SkillDirectory({bundled:this.catalog})}
    else{Text($r('app.string.state_the_skill_list_is_temporarily_unavailable_please_try_29b0be')).fontSize(F.Body2)
      .fontColor($r('app.color.miuix_on_surface_variant_summary')).padding(S.Dp16).width('100%')}
    }
  }
  build(){
    Stack({alignContent:Alignment.Bottom}){
      MiuixScaffoldPage({title:$r('app.string.route_skills'),onBack:this.onBack,content:()=>{this.pageContent();}})
      if(this.managing&&this.result!==''){
        Text(this.result).id('skill-change-result').fontSize(F.Body2).textAlign(TextAlign.Center)
          .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
          .borderRadius(S.Dp16).padding(S.Dp12).margin(S.Dp16).hitTestBehavior(HitTestMode.None)
      }
    }.width('100%').height('100%')
  }
}
