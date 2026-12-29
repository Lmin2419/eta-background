// Ported from ui/screens/desktop/DesktopSessionControls.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {AgentPreset} from '../../../core/pang/desktop/desktopFailure';
import {DeskOption} from '../../../core/pang/desktop/desktopControls';
import {PangTypography as T,PangShapes as R,PangSpacing as S} from '../../../core/eta/pangTokens';

export function permissionName(option:DeskOption):ResourceStr{
  switch(option.value){
    case 'read-only':return $r('app.string.desktop_permission_read_only');
    case 'workspace-write':return $r('app.string.desktop_permission_workspace');
    case 'danger-full-access':return $r('app.string.desktop_permission_full');
    case 'auto':return $r('app.string.desktop_permission_auto');
    case 'custom':return $r('app.string.desktop_permission_custom');
    default:return option.name||option.value;
  }
}
export function permissionSummary(option:DeskOption):ResourceStr{
  switch(option.value){
    case 'read-only':return $r('app.string.desktop_permission_read_only_summary');
    case 'workspace-write':return $r('app.string.desktop_permission_workspace_summary');
    case 'danger-full-access':return $r('app.string.desktop_permission_full_summary');
    case 'auto':return $r('app.string.desktop_permission_auto_summary');
    default:return option.description;
  }
}

@Component
export struct DesktopPresetDialog {
  @Prop options:AgentPreset[]=[];
  @Prop pending:boolean=false;
  @State private selected:string='';
  choose:(id:string)=>void=()=>{};
  close:()=>void=()=>{};
  aboutToAppear():void{this.selected=this.options[0]?.id||'';}
  private name(preset:AgentPreset):ResourceStr{
    switch(preset.id){
      case 'standard':return $r('app.string.desktop_preset_standard');
      case 'ptc':return $r('app.string.desktop_preset_ptc');
      case 'minimal':return $r('app.string.desktop_preset_minimal');
      case 'cordis':return $r('app.string.desktop_preset_cordis');
      default:return preset.name;
    }
  }
  private summary(preset:AgentPreset):ResourceStr{
    switch(preset.id){
      case 'standard':return $r('app.string.desktop_preset_standard_summary');
      case 'ptc':return $r('app.string.desktop_preset_ptc_summary');
      case 'minimal':return $r('app.string.desktop_preset_minimal_summary');
      case 'cordis':return $r('app.string.desktop_preset_cordis_summary');
      default:return preset.description;
    }
  }
  build(){
    Scroll(){
      Column(){
        Row().width(40).height(4).borderRadius(2).backgroundColor($r('app.color.pang_outline')).margin({top:9,bottom:7})
        Row({space:S.Sm}){
          Button($r('app.string.action_cancel')).id('desktop-preset-cancel').layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
            .fontSize(T.Body).backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary'))
            .enabled(!this.pending).onClick(this.close)
          Text($r('app.string.desktop_preset_title')).fontSize(T.Body).fontWeight(FontWeight.Medium).textAlign(TextAlign.Center)
            .fontColor($r('app.color.pang_text_primary')).layoutWeight(2)
          Button($r('app.string.desktop_preset_create')).id('desktop-preset-confirm').layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
            .fontSize(T.Body).backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_primary'))
            .enabled(!this.pending&&!!this.selected).onClick(()=>this.choose(this.selected))
        }.width('100%')
        Text($r('app.string.desktop_preset_summary')).width('100%').fontSize(T.Footnote).lineHeight(18).textAlign(TextAlign.Center)
          .padding({left:S.Xl,right:S.Xl,top:S.Lg,bottom:S.Xs}).fontColor($r('app.color.pang_text_secondary'))
        Column(){
          ForEach(this.options,(preset:AgentPreset,index:number)=>{
            if(index>0){Divider().color($r('app.color.pang_outline')).padding({left:S.Lg,right:S.Lg})}
            Row({space:S.Md}){
              Column({space:S.Xs}){
                Text(){
                  Span(this.name(preset))
                  if(preset.isDefault){Span($r('app.string.desktop_preset_default',''))}
                }.width('100%').fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
                if(this.summary(preset)){
                  Text(this.summary(preset)).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
                }
              }.layoutWeight(1)
              Image($r('app.media.pang_symbol_check')).width(S.Xl).height(S.Xl).fillColor($r('app.color.pang_accent'))
                .visibility(this.selected===preset.id?Visibility.Visible:Visibility.Hidden)
            }.width('100%').constraintSize({minHeight:S.RowWithSummaryMinHeight})
              .padding({left:S.Lg,right:S.Lg,top:S.Sm,bottom:S.Sm}).id('desktop-preset-'+preset.id)
              .accessibilityGroup(true).accessibilitySelected(this.selected===preset.id).enabled(!this.pending)
              .onClick(()=>{this.selected=preset.id;})
          },(preset:AgentPreset)=>preset.id)
        }.width('100%').padding({left:S.Sm,right:S.Sm}).backgroundColor($r('app.color.pang_surface_raised')).borderRadius(R.Lg)
      }.width('100%').padding({left:S.Lg,right:S.Lg,bottom:26}).backgroundColor($r('app.color.pang_surface'))
    }.width('100%')
  }
}
