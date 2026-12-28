// Ported from ui/screens/subagent/SubagentSettingsScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { modelCatalog } from '../../../core/profiles';
import { ChildSettings,childDefaults,efforts } from '../../../core/pang/tools/subagents';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaDropdownItem, EtaOverlayDropdownPreference } from '../../eta/components/EtaDropdownPreference';
import { EtaPreferenceGroupTitle, EtaPreferenceGroup, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

interface WorkModel {profile:string;model:string;label:ResourceStr;}
@Component
export struct SubagentSettings {
  controller:FoundationController|undefined=undefined;
  @State private config:ChildSettings=childDefaults();
  @State private stateText:ResourceStr='';
  private choices:WorkModel[]=[];
  private counts:number[]=[2,3,4,6,8];
  private budgets:number[]=[16,24,32,48];
  aboutToAppear():void{
    this.config=this.controller?.ports.subagents?.snapshot()||childDefaults();
    // Android shows the current restored value even if it is not one of the presets.
    if(!this.counts.includes(this.config.maxConcurrent))this.counts=this.counts.concat(this.config.maxConcurrent).sort((a:number,b:number)=>a-b);
    if(!this.budgets.includes(this.config.maxSteps))this.budgets=this.budgets.concat(this.config.maxSteps).sort((a:number,b:number)=>a-b);
    this.choices=[{profile:'',model:'',label:$r('app.string.subagent_settings_follow_primary')}];
    for(const p of this.controller?.ports.profiles.document.profiles||[]){
      if(p.isEnabled===false)continue;
      for(const model of modelCatalog(p.models,p.model)){
        if(!p.metadata?.some(m=>m.id===model&&m.enabled===false))this.choices.push({profile:p.id,model,label:p.name+' · '+model});
      }
    }
  }
  private selected():number{return this.choices.findIndex(p=>p.model===this.config.model&&p.profile===this.config.profile);}
  private async save():Promise<void>{
    const store=this.controller?.ports.subagents;
    if(!store)return;
    try{
      await store.save(this.config);
      this.stateText=this.config.enabled?$r('app.string.status_enabled'):$r('app.string.ui_disabled_0fe5a9');
    }catch(_){this.config=store.snapshot();this.stateText=$r('app.string.speech_save_failed');}
  }
  private effortLabel(value:string):Resource{
    switch(value){
      case 'low':return $r('app.string.eta_effort_low');
      case 'medium':return $r('app.string.eta_effort_medium');
      case 'high':return $r('app.string.eta_effort_high');
      default:return $r('app.string.subagent_settings_reasoning_follow_default');
    }
  }
  @Builder private enableRow(){
    EtaSwitchPreference({title:$r('app.string.subagent_settings_enable'),checked:this.config.enabled,
      controlId:'subagent-enable',onCheckedChange:(v:boolean)=>{this.config.enabled=v;void this.save();}})
  }
  @Builder private modelRows(){
    EtaOverlayDropdownPreference({controlId:'subagent-default',title:$r('app.string.subagent_default_model'),
      isEnabled:this.config.enabled,selectedIndex:this.selected(),summary:this.selected()<0?this.config.model:'',
      items:this.choices.map((m:WorkModel,i:number)=>new EtaDropdownItem('model-'+i,m.label)),
      onSelectedIndexChange:(i:number)=>{this.config.profile=this.choices[i].profile;this.config.model=this.choices[i].model;void this.save();}})
    EtaPreferenceDivider({hasLeading:false})
    EtaOverlayDropdownPreference({controlId:'subagent-effort',title:$r('app.string.subagent_settings_reasoning'),
      isEnabled:this.config.enabled,selectedIndex:efforts.indexOf(this.config.effort),
      items:efforts.map((s:string)=>new EtaDropdownItem(s||'default',this.effortLabel(s))),
      onSelectedIndexChange:(i:number)=>{this.config.effort=efforts[i];void this.save();}})
  }
  @Builder private limitRows(){
    EtaOverlayDropdownPreference({controlId:'subagent-concurrent',title:$r('app.string.subagent_settings_max_concurrent'),
      isEnabled:this.config.enabled,selectedIndex:this.counts.indexOf(this.config.maxConcurrent),
      items:this.counts.map((n:number)=>new EtaDropdownItem(String(n),String(n))),
      onSelectedIndexChange:(i:number)=>{this.config.maxConcurrent=this.counts[i];void this.save();}})
    EtaPreferenceDivider({hasLeading:false})
    EtaOverlayDropdownPreference({controlId:'subagent-steps',title:$r('app.string.subagent_settings_max_steps'),
      isEnabled:this.config.enabled,selectedIndex:this.budgets.indexOf(this.config.maxSteps),
      items:this.budgets.map((n:number)=>new EtaDropdownItem(String(n),String(n))),
      onSelectedIndexChange:(i:number)=>{this.config.maxSteps=this.budgets[i];void this.save();}})
  }
  @Builder private content(){
    Column(){
      EtaPreferenceGroupTitle({title:$r('app.string.subagent_settings_group_general')})
      EtaPreferenceGroup({content:()=>{this.enableRow();}})
      Blank().height(S.Dp12)
      EtaPreferenceGroup({content:()=>{this.modelRows();}})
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
