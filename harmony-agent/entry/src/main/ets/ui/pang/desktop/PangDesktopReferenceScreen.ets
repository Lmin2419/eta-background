// Fixed Android DesktopSessionsScreen.kt reference only, bc970716.
// No production route; only the isolated Previewer synthetic fixture may instantiate this component.
import { DesktopReferenceGroup,DesktopReferenceRow, DesktopReferenceProjection, referenceRowStatus, referenceRowShowsUnread, referenceGroupStatus,desktopReferenceRows,desktopReferenceWorkspaces,projectDesktopReference,toggleDesktopReferenceGroup } from '../../../core/pang/desktop/desktopReference';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
@Component
export struct PangDesktopReferenceScreen {
  @Prop referenceGrouped:boolean=false;
  @State private tip:boolean=true;
  @State private query:string='';
  @State private toggled:string[]=[];
  @State private projected:DesktopReferenceProjection=projectDesktopReference(desktopReferenceRows(),desktopReferenceWorkspaces(),'',[]);
  onBack:()=>void=()=>{};
  private refresh():void { this.projected=projectDesktopReference(desktopReferenceRows(),desktopReferenceWorkspaces(),this.query,this.toggled); }
  private toggle(key:string):void{this.toggled=toggleDesktopReferenceGroup(this.toggled,key);this.refresh();}
  @Builder private actions(){
    // Draw the unavailable setup action only in the reference, disabled; do not bind an action.
    Button(){Image($r('app.media.pang_symbol_settings')).width(22).height(22).fillColor($r('app.color.pang_text_secondary'))}
      .width(48).height(48).borderRadius(24).backgroundColor($r('app.color.pang_surface')).enabled(false)
      .accessibilityText($r('app.string.desktop_settings_title')).id('desktop-ref-settings-disabled')
  }
  @Builder private tipCard(){
    if(this.tip){Row(){Text($r('app.string.hig_desktop_tip')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1).padding({top:S.Md,bottom:S.Md})
      Button(){Image($r('app.media.pang_symbol_close')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))}.width(48).height(48).backgroundColor(Color.Transparent).accessibilityText($r('app.string.action_close')).id('desktop-ref-tip-close').onClick(()=>{this.tip=false;})
    }.width('100%').padding({left:14,right:4}).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md).margin({top:6,bottom:6})}
  }
  @Builder private status(){
    Row({space:S.Sm}){
      Circle({width:8,height:8}).fill($r('app.color.pang_text_tertiary'))
      Text(this.referenceGrouped?$r('app.string.desktop_state_idle'):$r('app.string.desktop_not_configured')).layoutWeight(1).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
    }.width('100%').padding({left:12,right:12,top:8,bottom:8}).id('desktop-ref-local-status')
  }
  @Builder private unconfigured(){
    Column({space:S.Md}){
      Image($r('app.media.pang_paw')).width(56).height(56).objectFit(ImageFit.Contain).margin({bottom:8})
      Text($r('app.string.desktop_not_configured')).fontSize(T.Headline).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
      Text($r('app.string.desktop_settings_entry_summary')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
      Button($r('app.string.desktop_configure')).height(48).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).enabled(false).id('desktop-ref-setup-disabled').margin({top:8})
    }.width('100%').padding({top:44,bottom:24,left:12,right:12})
  }
  @Builder private resultRow(row:DesktopReferenceRow,scope:string){
    Row({space:8}){
      if(referenceRowStatus(row)!=='none'){Circle({width:12,height:12}).fill(Color.Transparent).stroke(referenceRowStatus(row)==='attention'?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary')).strokeWidth(2)}
      Text(row.title.length?row.title:$r('app.string.desktop_untitled')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      if(referenceRowShowsUnread(row)){Circle({width:7,height:7}).fill($r('app.color.pang_accent'))}
    }.width('100%').constraintSize({minHeight:48}).padding({left:12,right:12,top:8,bottom:8}).id('desktop-ref-row-'+scope+'-'+row.id)
  }
  @Builder private groupTitle(group:DesktopReferenceGroup){
    Row({space:4}){
      if(group.kind==='recent'){Text($r('app.string.desktop_recent')).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(1)}
      else if(group.kind==='other'){Text($r('app.string.desktop_other_sessions')).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(1)}
      else if(group.kind==='archived'){Text($r('app.string.desktop_archived_title')).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(1)}
      else{Text(group.title).layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})}
      if(group.kind!=='recent'){Text(' · '+group.rows.length.toString()).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      Stack(){
        if(referenceGroupStatus(group)!=='none'){
          Circle({width:12,height:12}).fill(Color.Transparent).stroke(referenceGroupStatus(group)==='attention'?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary')).strokeWidth(2)
        }
      }.width(16).height(16)
      Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20).fillColor($r('app.color.pang_text_secondary')).rotate({angle:group.expanded?90:0})
      Blank().width(48)
    }.width('100%').constraintSize({minHeight:S.MinTouchTarget}).padding({left:8,right:4,top:8,bottom:8}).accessibilityText(group.expanded?$r('app.string.desktop_group_expanded'):$r('app.string.desktop_group_collapsed')).id('desktop-ref-group-'+group.key).onClick(()=>{this.toggle(group.key);})
  }
  @Builder private grouped(){
    TextInput({text:this.query,placeholder:$r('app.string.desktop_search_hint')}).fontSize(T.Body).height(48).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Lg).id('desktop-ref-search').onChange((text:string)=>{this.query=text;this.refresh();})
    if(this.projected.searching){
      if(this.projected.results.length===0){Text($r('app.string.desktop_search_empty')).fontSize(T.Headline).fontColor($r('app.color.pang_text_secondary')).padding(24); Button($r('app.string.eta_clear_search')).backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:48}).onClick(()=>{this.query='';this.refresh();})}
      else{ForEach(this.projected.results,(row:DesktopReferenceRow)=>{this.resultRow(row,'search')},(row:DesktopReferenceRow)=>row.id)}
    }else{
      ForEach(this.projected.groups,(group:DesktopReferenceGroup)=>{
        if(this.projected.showRecent&&group.kind==='workspace'&&group.key===this.projected.groups[1].key){Text($r('app.string.desktop_workspaces')).width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).padding({top:16,left:12,bottom:4})}
        this.groupTitle(group)
        if(group.expanded){ForEach(group.rows,(row:DesktopReferenceRow)=>{this.resultRow(row,group.key)},(row:DesktopReferenceRow)=>group.key+'/'+row.id)}
      },(group:DesktopReferenceGroup)=>group.key+'-'+group.expanded.toString())
    }
  }
  @Builder private body(){Column(){this.tipCard();this.status();if(this.referenceGrouped){this.grouped()}else{this.unconfigured()}}.width('100%').padding({left:S.Lg,right:S.Lg}).alignItems(HorizontalAlign.Start)}
  build(){MiuixScaffoldPage({title:$r('app.string.desktop_title'),alignContentTop:true,pageColor:$r('app.color.pang_grouped_canvas'),onBack:this.onBack,actions:()=>{this.actions()},content:()=>{this.body()}})}
}
