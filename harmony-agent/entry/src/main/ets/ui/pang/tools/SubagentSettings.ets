// Ported from ui/screens/subagent/SubagentSettingsScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { modelCatalog } from '../../../core/profiles';
import { ChildSettings,childDefaults,efforts } from '../../../core/pang/tools/subagents';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceGroupTitle } from '../../eta/components/EtaPreferenceStyle';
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
  @Builder private label(title:ResourceStr){
    Text(title).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
  }
  @Builder private content(){
    EtaPreferenceGroupTitle({title:$r('app.string.subagent_settings_group_general')})
    EtaSwitchPreference({title:$r('app.string.subagent_settings_enable'),checked:this.config.enabled,
      controlId:'subagent-enable',onCheckedChange:(v:boolean)=>{this.config.enabled=v;void this.save();}})
    Text(this.stateText).id('subagent-state').fontColor($r('app.color.miuix_on_surface_variant_summary')).fontSize(F.Body2)
    Row(){
      this.label($r('app.string.subagent_default_model'))
      Select(this.choices.map((m:WorkModel):SelectOption=>({value:m.label}))).selected(this.selected())
        .value(this.choices[this.selected()]?.label||this.config.model).width('60%')
        .onSelect((i:number)=>{this.config.profile=this.choices[i].profile;this.config.model=this.choices[i].model;void this.save();})
    }.width('100%').padding(S.Dp12)
    Row(){
      this.label($r('app.string.subagent_settings_reasoning'))
      Select(efforts.map((s:string):SelectOption=>({value:s||$r('app.string.subagent_settings_reasoning_follow_default')})))
        .selected(efforts.indexOf(this.config.effort)).value(this.config.effort||$r('app.string.subagent_settings_reasoning_follow_default'))
        .onSelect((i:number)=>{this.config.effort=efforts[i];void this.save();})
    }.width('100%').padding(S.Dp12)
    EtaPreferenceGroupTitle({title:$r('app.string.subagent_settings_group_limits')})
    Row(){
      this.label($r('app.string.subagent_settings_max_concurrent'))
      Select(this.counts.map((n:number):SelectOption=>({value:String(n)}))).selected(this.counts.indexOf(this.config.maxConcurrent))
        .value(String(this.config.maxConcurrent)).onSelect((i:number)=>{this.config.maxConcurrent=this.counts[i];void this.save();})
    }.width('100%').padding(S.Dp12)
    Row(){
      this.label($r('app.string.subagent_settings_max_steps'))
      Select(this.budgets.map((n:number):SelectOption=>({value:String(n)}))).selected(this.budgets.indexOf(this.config.maxSteps))
        .value(String(this.config.maxSteps)).onSelect((i:number)=>{this.config.maxSteps=this.budgets[i];void this.save();})
    }.width('100%').padding(S.Dp12)
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.ui_misc_route_subagents'),onBack:()=>{this.controller?.back();},content:()=>{this.content();}})
  }
}
