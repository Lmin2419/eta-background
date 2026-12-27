// Read-only portion of Android AgentSkillsScreen.kt / SkillSwitchRow.kt at bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Packaged descriptions only; does not enumerate storage or expose skill operations.
import { SkillDirectoryItem } from '../../../core/pang/tools/skillDirectory';
import { bundledSkillCatalog } from '../../../core/pang/tools/bundledSkillCatalog';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { SkillDirectory } from './SkillDirectory';

@Component
export struct BundledSkillCatalogScreen {
  onBack:()=>void=()=>{};
  private catalog:SkillDirectoryItem[]|null=bundledSkillCatalog();
  @Builder private pageContent(){
    Text($r('app.string.pang_bundled_skill_catalog_note')).fontSize(F.Body2)
      .fontColor($r('app.color.miuix_on_surface_variant_summary'))
      .width('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp16}).id('pang-bundled-skills-note')
    if(this.catalog!==null){SkillDirectory({bundled:this.catalog})}
    else{Text($r('app.string.state_the_skill_list_is_temporarily_unavailable_please_try_29b0be')).fontSize(F.Body2)
      .fontColor($r('app.color.miuix_on_surface_variant_summary')).padding(S.Dp16).width('100%')}
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.route_skills'),onBack:this.onBack,content:()=>{this.pageContent();}})
  }
}
