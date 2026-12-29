// DeviceModeScreensTest.sharedSkillImport @ bc970716. Preview only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { UserSkills, ImportedSkill } from '../core/pang/tools/userSkills';
import { registerEtaFonts } from '../platform/EtaFonts';
import { MiuixScaffoldPage } from '../ui/eta/components/MiuixScaffoldPage';
import { UserSkillSettings } from '../ui/pang/tools/UserSkillSettings';

@Entry
@Component
struct PangSkillsGallery49 {
  @State private ready:boolean=false;
  private timer:ImportedSkill={id:'timer',name:'日程提醒',description:'提醒我处理日常事项。',active:true,instructions:'提醒我处理日常事项。'};
  private saved:string=JSON.stringify([this.timer]);
  private store:UserSkills=new UserSkills({read:async()=>this.saved,write:async(value:string)=>{this.saved=value;}},async()=>this.timer);
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    void this.store.load().then(()=>{this.ready=true;});
  }
  @Builder private page(){
    if(this.ready){UserSkillSettings({store:this.store})}
  }
  build(){
    Column(){MiuixScaffoldPage({chevronBack:true,capLargeHeading:true,settingsInsets:true,title:$r('app.string.hub_tab_skills'),content:()=>{this.page();}})}.width('100%').height('100%')
  }
}
