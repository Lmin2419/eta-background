// Ported from ui/screens/skills/SkillSwitchRow.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { SkillDirectoryItem } from '../../../core/pang/tools/skillDirectory';
import { ItemDescriptionDialog } from '../../eta/components/EtaDialogs';

@Component
export struct SkillSwitchRow49 {
  @Prop item:SkillDirectoryItem={id:'',name:'',description:''};
  @Prop available:boolean=false;
  @Prop readable:boolean=true;
  @Prop checked:boolean=false;
  @Prop builtin:boolean=false;
  @Prop controlId:string='';
  onToggle:(checked:boolean)=>void=()=>{};
  onShare? :()=>void;
  onDelete? :()=>void;
  @State private menuVisible:boolean=false;
  @State private fontRatio:number=1;
  private dialog?:CustomDialogController;
  private measure():void{
    const ui=this.getUIContext(),ratio=ui.px2vp(ui.fp2px(16))/16;
    if(Number.isFinite(ratio)&&ratio>0&&ratio!==this.fontRatio)this.fontRatio=ratio;
  }
  aboutToAppear():void{this.measure();}
  aboutToDisappear():void{this.dialog?.close();}
  private text():ResourceStr{
    if(!this.readable)return $r('app.string.skill_i18n_unreadable_or_corrupted');
    return this.item.description||$r('app.string.skills_no_description');}
  private describe():void{
    this.menuVisible=false;
    this.dialog=new CustomDialogController({builder:ItemDescriptionDialog({title:this.item.name,description:this.text()}),
      customStyle:true,closeAnimation:{duration:0}});
    this.dialog.open();
  }
  @Builder private actions(){
    Menu(){
      MenuItem({content:$r('app.string.ui_view_description')}).id('skill-inspect-'+this.item.id).onClick(()=>this.describe())
      if(this.onShare||!this.readable){
        MenuItem({content:$r('app.string.skill_transfer_share')}).enabled(this.available&&this.readable&&!!this.onShare)
          .id('skill-share-'+this.item.id).onClick(()=>{
            if(!this.available||!this.readable||!this.onShare)return;
            this.menuVisible=false;this.onShare();
          })
      }
      if(this.onDelete){
        MenuItem({content:$r('app.string.ui_delete_3755f5')}).enabled(this.available)
          .contentFontColor($r('app.color.miuix_error')).id('skill-delete-'+this.item.id)
          .onClick(()=>{this.menuVisible=false;this.onDelete?.();})
      }
    }
  }
  build(){
    Row(){
      Column({space:this.fontRatio>1.37?10:7}){
        Row({space:8}){
          Text(this.item.name).fontSize(this.fontRatio>1.37?14.5:17).fontWeight(FontWeight.Medium).layoutWeight(1)
            .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.pang_text_primary'))
          if(this.builtin){
            Text(this.checked?$r('app.string.status_enabled'):$r('app.string.ui_disabled_0fe5a9')).fontSize(13)
              .fontColor($r('app.color.pang_text_secondary'))
          }
        }.width('100%')
        Text(this.text()).fontSize(this.fontRatio>1.37?13:15).width('100%').maxLines(this.readable?1:2).textOverflow({overflow:TextOverflow.Ellipsis})
          .fontColor(this.readable?$r('app.color.pang_text_secondary'):$r('app.color.pang_danger')).id('skill-summary-'+this.item.id)
      }.layoutWeight(1).onClick(()=>{if(this.available&&this.readable)this.onToggle(!this.checked);})
      Button({type:ButtonType.Normal}){
        Image($r('app.media.ic_rounded_more_horiz')).width(20).height(20).fillColor($r('app.color.miuix_on_surface_variant_actions'))
      }.width(48).height(48).padding(0).backgroundColor($r('app.color.eta_transparent'))
        .accessibilityText($r('app.string.skills_more_named',this.item.name)).id('skill-menu-'+this.item.id)
        .onClick(()=>{this.menuVisible=true;}).bindMenu(this.menuVisible,this.actions,{onDisappear:()=>{this.menuVisible=false;}})
      Toggle({type:ToggleType.Switch,isOn:this.readable&&this.checked}).width(48).height(28).margin({left:5,right:0,top:0,bottom:0})
        .selectedColor($r('app.color.pang_success')).switchPointColor(Color.White)
        .id('skill-switch-'+this.item.id).accessibilityText(this.item.name).enabled(this.available&&this.readable)
        .onChange((v:boolean)=>{if(this.readable&&v!==this.checked)this.onToggle(v);})
    }.width('100%').padding({left:16,right:16,top:11,bottom:9}).margin({top:1.5}).constraintSize({minHeight:this.fontRatio>1.37?104:70})
      .id(this.controlId).onAreaChange(()=>this.measure())
  }
}
