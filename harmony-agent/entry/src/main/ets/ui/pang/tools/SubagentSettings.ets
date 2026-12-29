// Ported from ui/screens/subagent/SubagentSettingsScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { ChildModelGroup, childModels, visibleChildModels } from '../../../core/pang/tools/childModels';
import { ChildSettings,childDefaults,childEfforts } from '../../../core/pang/tools/subagents';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaSwitchPreference, EtaRadioButtonPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaDropdownItem, EtaOverlayDropdownPreference } from '../../eta/components/EtaDropdownPreference';
import { EtaPreferenceGroupTitle, EtaPreferenceGroup, EtaPreferenceIcon, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
export struct SubagentSettings {
  controller:FoundationController|undefined=undefined;
  @State private config:ChildSettings=childDefaults();
  @State private stateText:ResourceStr='';
  @State private sheet:boolean=false;
  @State private saving:boolean=false;
  @State private provider:string='';
  @State private search:string='';
  private groups:ChildModelGroup[]=[];
  private primary:string='';
  private counts:number[]=[2,3,4,6,8];
  private budgets:number[]=[16,24,32,48];
  aboutToAppear():void{
    this.config=this.controller?.ports.subagents?.snapshot()||childDefaults();
    // Android shows the current restored value even if it is not one of the presets.
    if(!this.counts.includes(this.config.maxConcurrent))this.counts=this.counts.concat(this.config.maxConcurrent).sort((a:number,b:number)=>a-b);
    if(!this.budgets.includes(this.config.maxSteps))this.budgets=this.budgets.concat(this.config.maxSteps).sort((a:number,b:number)=>a-b);
    this.primary=this.controller?.snapshot().chat.model||'';
    this.groups=childModels(this.controller?.ports.profiles.document.profiles||[]);
  }
  private modelSummary():ResourceStr{
    if(!this.config.profile)return this.primary?$r('app.string.subagent_settings_follow_primary_named',this.primary):
      $r('app.string.subagent_settings_follow_primary');
    const group=this.groups.find(g=>g.id===this.config.profile);
    if(!group||!group.models.includes(this.config.model))return $r('app.string.subagent_model_unavailable');
    return group.provider+' / '+this.config.model;
  }
  private canConfigure():boolean{return this.config.enabled&&!this.saving&&!!this.controller?.ports.subagents;}
  private async save():Promise<void>{
    const store=this.controller?.ports.subagents;
    if(!store||this.saving)return;
    this.saving=true;
    try{
      await store.save(this.config);
      this.stateText=this.config.enabled?$r('app.string.status_enabled'):$r('app.string.ui_disabled_0fe5a9');
    }catch(_){this.config=store.snapshot();this.stateText=$r('app.string.page_save_failed_40525a');}
    finally{this.saving=false;}
  }
  private effortChoices():string[]{
    const chat=this.controller?.snapshot().chat;
    const available=this.groups.some(g=>g.id===this.config.profile&&g.models.includes(this.config.model));
    const id=available?this.config.profile:chat?.profileId||'';
    const model=available?this.config.model:chat?.model||'';
    return childEfforts(this.controller?.ports.profiles.document.profiles.find(p=>p.id===id),model);
  }
  private limits(options:number[],steps:boolean):EtaDropdownItem[]{
    return options.map((n:number)=>{
      const item=new EtaDropdownItem(String(n),String(n));
      item.menuLabel=steps?$r('app.string.subagent_settings_max_steps_item',n):$r('app.string.subagent_settings_max_concurrent_item',n);
      return item;
    });
  }
  private choose(provider:string,model:string):void{
    if(!this.canConfigure())return;
    this.sheet=false;
    this.config.profile=provider;
    this.config.model=model;
    if(!this.effortChoices().includes(this.config.effort))this.config.effort='';
    void this.save();
  }
  private filtered():ChildModelGroup[]{return visibleChildModels(this.groups,this.provider,this.search);}
  private filters():EtaDropdownItem[]{
    const list:EtaDropdownItem[]=[new EtaDropdownItem('all',$r('app.string.model_picker_filter_all'))];
    for(let i=0;i<this.groups.length;i++)list.push(new EtaDropdownItem('provider-'+i,this.groups[i].provider));
    return list;
  }
  @Builder private modelSheet(){
    Column(){
      Row({space:S.Dp8}){
        TextInput({text:this.search,placeholder:$r('app.string.subagent_search_models')})
          .layoutWeight(1).constraintSize({minHeight:S.Dp48}).enterKeyType(EnterKeyType.Search)
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
          .accessibilityText($r('app.string.subagent_search_models')).id('subagent-model-search')
          .onChange((value:string)=>{this.search=value;})
        if(this.search){
          EtaTextButton({controlId:'subagent-model-clear',text:$r('app.string.eta_clear_search'),onAction:()=>{this.search='';}})
        }
      }.width('100%').padding({top:S.Dp8,bottom:S.Dp8,left:S.Dp16,right:S.Dp16})
      if(this.groups.length>1){
        EtaOverlayDropdownPreference({controlId:'subagent-provider',title:$r('app.string.model_picker_filter_all'),
          selectedIndex:this.groups.findIndex(g=>g.id===this.provider)+1,items:this.filters(),
          onSelectedIndexChange:(index:number)=>{this.provider=index===0?'':this.groups[index-1].id;}})
      }
      List(){
        if(!this.search.trim()&&!this.provider){
          ListItem(){
            EtaRadioButtonPreference({title:$r('app.string.subagent_settings_follow_primary'),selected:!this.config.profile,
              summary:this.primary?$r('app.string.subagent_settings_follow_primary_current',this.primary):
                $r('app.string.subagent_settings_follow_primary_hint'),onAction:()=>this.choose('','')})
          }.id('subagent-model-follow')
        }
        ForEach(this.filtered(),(group:ChildModelGroup)=>{
          if(!this.provider){
            ListItem(){EtaPreferenceGroupTitle({title:group.provider})}
          }
          ForEach(group.models,(model:string)=>{
            ListItem(){
              EtaRadioButtonPreference({title:model,selected:this.config.profile===group.id&&this.config.model===model,
                onAction:()=>this.choose(group.id,model)})
            }
          },(model:string)=>model)
        },(group:ChildModelGroup)=>JSON.stringify([group.id,group.models,this.provider,this.config.profile,this.config.model]))
        if(this.filtered().length===0&&(this.search.trim()||this.provider)){
          ListItem(){
            Text($r('app.string.child_models_empty')).id('subagent-model-empty').width('100%').padding(S.Dp16)
              .textAlign(TextAlign.Center).fontColor($r('app.color.pang_text_secondary'))
          }
        }
      }.layoutWeight(1).width('100%').padding({bottom:S.Dp16}).id('subagent-model-list')
    }.width('100%').height('100%')
  }
  private effortLabel(value:string):Resource{
    switch(value){
      case 'off':return $r('app.string.eta_effort_off');
      case 'minimal':return $r('app.string.eta_effort_minimal');
      case 'default':return $r('app.string.eta_effort_auto');
      case 'xhigh':return $r('app.string.eta_effort_xhigh');
      case 'max':return $r('app.string.eta_effort_max');
      case 'low':return $r('app.string.eta_effort_low');
      case 'medium':return $r('app.string.eta_effort_medium');
      case 'high':return $r('app.string.eta_effort_high');
      default:return $r('app.string.subagent_settings_reasoning_follow_default');
    }
  }
  @Builder private enableIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_hub'),color:$r('app.color.eta_markdown_important')})
  }
  @Builder private modelIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_cloud'),color:$r('app.color.eta_preference_blue'),isEnabled:this.config.enabled})
  }
  @Builder private effortIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_psychology'),color:$r('app.color.eta_preference_orange'),isEnabled:this.config.enabled})
  }
  @Builder private concurrentIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_hub'),color:$r('app.color.eta_preference_green'),isEnabled:this.config.enabled})
  }
  @Builder private stepsIcon(){
    EtaPreferenceIcon({icon:$r('app.media.ic_rounded_route'),color:$r('app.color.eta_preference_orange'),isEnabled:this.config.enabled})
  }
  @Builder private enableRow(){
    EtaSwitchPreference({title:$r('app.string.subagent_settings_enable'),checked:this.config.enabled,
      hasLeading:true,isEnabled:!!this.controller?.ports.subagents&&!this.saving,
      startAction:()=>{this.enableIcon();},
      controlId:'subagent-enable',onCheckedChange:(v:boolean)=>{this.config.enabled=v;void this.save();}})
  }
  @Builder private modelRows(){
    EtaArrowPreference({controlId:'subagent-default',title:$r('app.string.subagent_default_model'),
      isEnabled:this.canConfigure(),summary:this.modelSummary(),hasLeading:true,
      startAction:()=>{this.modelIcon();},
      onAction:()=>{this.search='';this.provider='';this.sheet=true;}})
      .bindSheet($$this.sheet,this.modelSheet,{height:'68%',showClose:false,backgroundColor:$r('app.color.miuix_surface')})
    if(this.effortChoices().length>1){
    EtaPreferenceDivider()
    EtaOverlayDropdownPreference({controlId:'subagent-effort',reserveChoiceSpace:true,title:$r('app.string.subagent_default_reasoning'),
      isEnabled:this.canConfigure(),selectedIndex:Math.max(0,this.effortChoices().indexOf(this.config.effort)),hasLeading:true,
      startAction:()=>{this.effortIcon();},
      items:this.effortChoices().map((s:string)=>new EtaDropdownItem(s||'default',this.effortLabel(s))),
      onSelectedIndexChange:(i:number)=>{this.config.effort=this.effortChoices()[i];void this.save();}})
    }
  }
  @Builder private limitRows(){
    EtaOverlayDropdownPreference({controlId:'subagent-concurrent',title:$r('app.string.subagent_settings_max_concurrent'),
      hasLeading:true,startAction:()=>{this.concurrentIcon();},
      isEnabled:this.canConfigure(),selectedIndex:this.counts.indexOf(this.config.maxConcurrent),
      items:this.limits(this.counts,false),
      onSelectedIndexChange:(i:number)=>{this.config.maxConcurrent=this.counts[i];void this.save();}})
    EtaPreferenceDivider()
    EtaOverlayDropdownPreference({controlId:'subagent-steps',title:$r('app.string.subagent_settings_max_steps'),
      hasLeading:true,startAction:()=>{this.stepsIcon();},
      isEnabled:this.canConfigure(),selectedIndex:this.budgets.indexOf(this.config.maxSteps),
      items:this.limits(this.budgets,true),
      onSelectedIndexChange:(i:number)=>{this.config.maxSteps=this.budgets[i];void this.save();}})
  }
  @Builder private content(){
    Column(){
      EtaPreferenceGroupTitle({title:$r('app.string.subagent_settings_group_general')})
      EtaPreferenceGroup({content:()=>{this.enableRow();}})
      Blank().height(S.Dp12)
      EtaPreferenceGroup({content:()=>{this.modelRows();}})
      Text($r('app.string.subagent_settings_footer_hint')).fontSize(F.Footnote1).width('100%')
        .fontColor($r('app.color.pang_text_secondary')).padding({left:S.Dp32,right:S.Dp32,top:S.Dp6})
      EtaPreferenceGroupTitle({title:$r('app.string.subagent_settings_group_limits')})
      EtaPreferenceGroup({content:()=>{this.limitRows();}})
      Text(this.stateText).id('subagent-state').fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .fontSize(F.Body2).padding(S.Dp8)
    }.width('100%')
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.ui_misc_route_subagents'),onBack:()=>{this.controller?.back();},content:()=>{this.content();}})
  }
}
