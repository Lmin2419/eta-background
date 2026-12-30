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
import { toolFootnoteLine, toolGroupLine, toolGroupSize, toolFirstHeadingSpacing } from '../../../core/pang/tools/toolSettingsType';
import { homeTextLength } from '../../../core/pang/shell/homeType50';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
export struct SubagentSettings {
  @Provide('pangToolRows') private toolRows:boolean=true;
  @Provide('pangSettingsRows49') private useSettingsStyle:boolean=true;
  controller:FoundationController|undefined=undefined;
  @State private config:ChildSettings=childDefaults();
  @State private stateText:ResourceStr='';
  @State private unavailable:boolean=false;
  @State private retries:number=0;
  @State private sheet:boolean=false;
  @State private saving:boolean=false;
  @State private provider:string='';
  @State private search:string='';
  private groups:ChildModelGroup[]=[];
  private primary:string='';
  private counts:number[]=[2,3,4,6,8];
  private budgets:number[]=[16,24,32,48];
  aboutToAppear():void{this.refresh();}
  private async retry():Promise<void>{
    const store=this.controller?.ports.subagents;
    if(!store||this.saving)return;
    this.saving=true;
    try{await store.load();}
    catch(_){this.unavailable=true;this.retries++;}
    finally{this.saving=false;this.refresh();}
  }
  private refresh():void{
    const store=this.controller?.ports.subagents;
    if(!store||store.unavailable){this.unavailable=true;return;}
    this.config=store.snapshot();
    this.unavailable=false;
    this.retries=0;
    this.stateText='';
    this.counts=[2,3,4,6,8];
    this.budgets=[16,24,32,48];
    // Android shows the current restored value even if it is not one of the presets.
    if(!this.counts.includes(this.config.maxConcurrent))this.counts=this.counts.concat(this.config.maxConcurrent).sort((a:number,b:number)=>a-b);
    if(!this.budgets.includes(this.config.maxSteps))this.budgets=this.budgets.concat(this.config.maxSteps).sort((a:number,b:number)=>a-b);
    this.primary=this.controller?.snapshot().chat.model||'';
    this.groups=childModels(this.controller?.ports.profiles.document.profiles||[]);
  }
  private textScale():number{
    const ui=this.getUIContext();
    return ui.px2vp(ui.fp2px(16))/16;
  }
  private modelSummary():ResourceStr{
    if(!this.config.profile)return this.primary?$r('app.string.subagent_settings_follow_primary_named',this.primary):
      $r('app.string.subagent_settings_follow_primary');
    const group=this.groups.find(g=>g.id===this.config.profile);
    if(!group||!group.models.includes(this.config.model))return $r('app.string.subagent_model_unavailable');
    return group.provider+' / '+this.config.model;
  }
  private canConfigure():boolean{return !this.unavailable&&this.config.enabled&&!this.saving&&!!this.controller?.ports.subagents;}
  private async save():Promise<void>{
    const store=this.controller?.ports.subagents;
    if(!store||this.saving)return;
    this.saving=true;
    try{
      await store.save(this.config);
      this.refresh();
      this.stateText=this.config.enabled?$r('app.string.status_enabled'):$r('app.string.ui_disabled_0fe5a9');
    }catch(_){
      if(store.unavailable){this.unavailable=true;return;}
      this.config=store.snapshot();this.stateText=$r('app.string.page_save_failed_40525a');
    }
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
      item.valuePrefix=steps?$r('app.string.subagent_steps_prefix'):$r('app.string.subagent_concurrent_prefix');
      item.valueSuffix=steps?$r('app.string.subagent_steps_unit'):$r('app.string.subagent_concurrent_unit');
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
          onSelectedIndexChange:(index:number)=>{this.provider=this.groups[index-1]?.id||'';}})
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
    EtaOverlayDropdownPreference({controlId:'subagent-effort',settingsScale:this.textScale(),reserveChoiceSpace:true,title:$r('app.string.subagent_default_reasoning'),
      isEnabled:this.canConfigure(),selectedIndex:Math.max(0,this.effortChoices().indexOf(this.config.effort)),hasLeading:true,
      startAction:()=>{this.effortIcon();},
      items:this.effortChoices().map((s:string)=>new EtaDropdownItem(s||'default',this.effortLabel(s))),
      onSelectedIndexChange:(i:number)=>{const value=this.effortChoices()[i];if(this.canConfigure()&&value!==undefined){this.config.effort=value;void this.save();}}})
    }
  }
  @Builder private limitRows(){
    EtaOverlayDropdownPreference({controlId:'subagent-concurrent',settingsScale:this.textScale(),reserveChoiceSpace:true,title:$r('app.string.subagent_settings_max_concurrent'),
      hasLeading:true,startAction:()=>{this.concurrentIcon();},
      isEnabled:this.canConfigure(),selectedIndex:this.counts.indexOf(this.config.maxConcurrent),
      items:this.limits(this.counts,false),
      onSelectedIndexChange:(i:number)=>{if(this.canConfigure()&&this.counts[i]!==undefined){this.config.maxConcurrent=this.counts[i];void this.save();}}})
    EtaPreferenceDivider()
    EtaOverlayDropdownPreference({controlId:'subagent-steps',settingsScale:this.textScale(),reserveChoiceSpace:true,title:$r('app.string.subagent_settings_max_steps'),
      hasLeading:true,startAction:()=>{this.stepsIcon();},
      isEnabled:this.canConfigure(),selectedIndex:this.budgets.indexOf(this.config.maxSteps),
      items:this.limits(this.budgets,true),
      onSelectedIndexChange:(i:number)=>{if(this.canConfigure()&&this.budgets[i]!==undefined){this.config.maxSteps=this.budgets[i];void this.save();}}})
  }
  @Builder private settings(){
    Column(){
      Text($r('app.string.subagent_settings_group_general')).width('100%').fontSize(toolGroupSize(this.textScale()))
        .lineHeight(toolGroupLine(this.textScale()))
        .fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .padding({left:S.Dp32,right:S.Dp32,top:toolFirstHeadingSpacing(this.textScale(),false).top,
          bottom:toolFirstHeadingSpacing(this.textScale(),false).bottom})
      EtaPreferenceGroup({content:()=>{this.enableRow();}})
      EtaPreferenceGroup({content:()=>{this.modelRows();}})
      Text($r('app.string.subagent_settings_footer_hint')).fontSize(homeTextLength(T.Footnote,T.Footnote,this.textScale()))
        .lineHeight(toolFootnoteLine(this.textScale())).width('100%')
        .fontColor($r('app.color.pang_text_secondary')).padding({left:S.Dp32,right:S.Dp32,top:S.Dp6,bottom:S.Dp2})
      Text($r('app.string.subagent_settings_group_limits')).width('100%').fontSize(toolGroupSize(this.textScale()))
        .lineHeight(toolGroupLine(this.textScale())).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .padding({left:S.Dp32,right:S.Dp32,top:S.Dp4,bottom:S.Dp8})
      EtaPreferenceGroup({content:()=>{this.limitRows();}})
      Text(this.stateText).id('subagent-state').fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .fontSize(F.Body2).padding(S.Dp8)
    }.width('100%')
  }
  @Builder private content(){
    if(this.unavailable){
      Column({space:S.Dp12}){
        Text($r('app.string.subagent_read_failed')).id('subagent-read-failed')
          .fontColor($r('app.color.miuix_error')).fontSize(F.Body2)
        if(this.retries>0){
          Text($r('app.string.tool_settings_retry_failed',this.retries)).id('subagent-retry-failed')
            .fontColor($r('app.color.pang_text_secondary')).fontSize(F.Footnote1)
        }
        if(this.controller?.ports.subagents){
          EtaTextButton({controlId:'subagent-read-retry',text:$r('app.string.action_retry'),onAction:()=>{void this.retry();}})
            .enabled(!this.saving)
        }
      }.width('100%').padding(S.Dp24)
    }else{this.settings()}
  }
  build(){
    MiuixScaffoldPage({chevronBack:true,settingsInsets:true,capLargeHeading:true,title:$r('app.string.ui_misc_route_subagents'),onBack:()=>{this.controller?.back();},content:()=>{this.content();}})
  }
}
