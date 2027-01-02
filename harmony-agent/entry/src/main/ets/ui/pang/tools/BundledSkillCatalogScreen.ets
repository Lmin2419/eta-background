import { UserSkillSettings } from './UserSkillSettings';
import { UserSkills } from '../../../core/pang/tools/userSkills';
// Read-only portion of Android AgentSkillsScreen.kt / SkillSwitchRow.kt at bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ActiveSkills } from '../../../core/pang/tools/activeSkills';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { SkillSwitchRow49 } from './SkillSwitchRow49';
import { SkillTransferDialog } from './SkillTransferDialog';
import { SkillDirectoryItem } from '../../../core/pang/tools/skillDirectory';
import { bundledSkillCatalog } from '../../../core/pang/tools/bundledSkillCatalog';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaListSkeleton } from '../../eta/components/EtaSkeleton';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { SkillDirectory } from './SkillDirectory';

@Component
export struct BundledSkillCatalogScreen {
  userStore:UserSkills|undefined=undefined;
  store:ActiveSkills|undefined=undefined;
  registerBack:(handler:()=>boolean)=>()=>void=()=>()=>{};
  private release:()=>void=()=>{};
  @State private managing:boolean=false;
  @State private unreadable:boolean=false;
  @State private restoreFailed:boolean=false;
  private async retryRead():Promise<void>{
    if(this.busy)return;
    this.busy=true;
    try{
      if(this.userStore?.unavailable)await this.userStore.load();
      if(this.store?.readFailed)await this.store.load();
      this.enabledIds=this.store?.snapshot()||[];this.unavailable=this.store?.unavailable()??[];
      this.unreadable=false;
    }catch(_){this.userStore?.record('skill registry retry');}
    finally{this.busy=false;}
  }
  @State private busy:boolean=false;
  private shareDialog?:CustomDialogController;
  @State private unavailable:string[]=[];
  @State private enabledIds:string[]=[];
  @State private result:ResourceStr='';
  private dismissTimer:number=-1;
  private feedback(message:ResourceStr):void{
    if(this.dismissTimer>=0)clearTimeout(this.dismissTimer);
    this.result=message;
    this.dismissTimer=setTimeout(()=>{this.result='';this.dismissTimer=-1;},3000);
  }
  aboutToAppear():void{
    this.unreadable=this.userStore?.unavailable===true||this.store?.readFailed===true;
    this.enabledIds=this.store?.snapshot()||[];this.unavailable=this.store?.unavailable()??[];
    this.release=this.registerBack(()=>{
      if(!this.managing)return false;
      if(!this.busy)this.managing=false;
      return true;
    });
  }
  aboutToDisappear():void{this.shareDialog?.close();this.release();if(this.dismissTimer>=0)clearTimeout(this.dismissTimer);}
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
  private share(id:string):void{
    const store=this.store;
    if(!store||this.busy)return;
    try{
      const info=store.share(id);
      this.shareDialog=new CustomDialogController({customStyle:true,alignment:DialogAlignment.Bottom,
        builder:SkillTransferDialog({source:info.item,packaged:()=>store.share(id).bytes,
          isCurrent:()=>!store.unavailable().includes(id),record:(stage:string)=>this.userStore?.record(stage)})});
      this.shareDialog.open();
    }catch(_){this.userStore?.record('builtin skill share');this.feedback($r('app.string.skill_transfer_failed'));}
  }
  private async reinstall(item:SkillDirectoryItem):Promise<void>{
    if(!this.store||this.busy)return;
    this.busy=true;
    try{
      await this.store.reinstall(item.id);
      this.enabledIds=this.store.snapshot();this.unavailable=this.store.unavailable();
      this.feedback($r('app.string.skill_enabled_message',item.name));
      this.restoreFailed=false;
    }catch(_){this.userStore?.record('builtin skill reinstall');this.restoreFailed=true;}
    finally{this.busy=false;}
  }
  private installed():SkillDirectoryItem[]{return (this.catalog??[]).filter(item=>!this.unavailable.includes(item.id));}
  @Builder private switches(){
    if(this.installed().length){
      EtaPreferenceGroupTitle({title:$r('app.string.ui_built_in_skills_1ceedf')})
      EtaPreferenceGroup(){
        ForEach(this.installed(),(item:SkillDirectoryItem,index:number)=>{
          if(index>0){EtaPreferenceDivider({hasLeading:false})}
          SkillSwitchRow49({item,checked:this.enabledIds.includes(item.id),available:!this.busy,
            controlId:'skill-enable-'+item.id,builtin:true,onShare:()=>this.share(item.id),
            onToggle:(v:boolean)=>{void this.toggle(item,v);}})
        },(item:SkillDirectoryItem,index:number)=>item.id+String(index>0))
      }
    }
  }
  @Builder private removed(){
    if(this.unavailable.length){
      EtaPreferenceGroupTitle({title:$r('app.string.ui_removed_4e5c49')})
      EtaPreferenceGroup(){
        ForEach((this.catalog??[]).filter(item=>this.unavailable.includes(item.id)),(item:SkillDirectoryItem)=>{
          EtaPreferenceRow({title:item.name,summary:$r('app.string.ui_click_to_reinstall_dc60de'),isEnabled:!this.busy,
            controlId:'skill-reinstall-'+item.id,onAction:()=>{void this.reinstall(item);}})
        },(item:SkillDirectoryItem)=>item.id)
      }
    }
  }
  @Builder private pageContent(){
    if(this.managing&&this.unreadable&&this.busy){
      EtaListSkeleton({skills:true}).padding({left:S.Dp16,right:S.Dp16})
    }else if(this.managing&&this.unreadable){
      Column({space:12}){
        Text($r('app.string.state_unable_to_read_skills_599082')).fontSize(F.Body1).fontColor($r('app.color.pang_text_primary'))
        Text($r('app.string.state_the_skill_list_is_temporarily_unavailable_please_try_29b0be')).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))
        Button($r('app.string.action_retry')).id('skill-read-retry').enabled(!this.busy).onClick(()=>{void this.retryRead();})
      }.width('100%').padding(16)
    }else if(this.managing){
      if(this.restoreFailed){
        Column({space:8}){
          Text($r('app.string.state_unable_to_restore_skills_6b3d23')).fontColor($r('app.color.miuix_error'))
          Text($r('app.string.state_the_built_in_skills_have_not_changed_please_try_agai_34e5e3')).fontColor($r('app.color.pang_text_secondary'))
          Button($r('app.string.action_close')).onClick(()=>{this.restoreFailed=false;})
        }.width('100%').padding(16)
      }
      if(this.userStore){
        UserSkillSettings({store:this.userStore,builtinCount:this.installed().length,parentBusy:this.busy,
          builtins:()=>{this.switches();},removed:()=>{this.removed();}})
      }else{this.switches();this.removed()}
    }else{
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
      MiuixScaffoldPage({chevronBack:true,capLargeHeading:true,settingsInsets:this.managing,title:this.managing?$r('app.string.hub_tab_skills'):$r('app.string.route_skills'),
        onBack:()=>{if(this.managing){if(!this.busy)this.managing=false;}else this.onBack();},content:()=>{this.pageContent();}})
      if(this.managing&&this.result!==''){
        Text(this.result).id('skill-change-result').fontSize(F.Body2).textAlign(TextAlign.Center)
          .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
          .borderRadius(S.Dp16).padding(S.Dp12).margin(S.Dp16).hitTestBehavior(HitTestMode.None)
      }
    }.width('100%').height('100%')
  }
}
