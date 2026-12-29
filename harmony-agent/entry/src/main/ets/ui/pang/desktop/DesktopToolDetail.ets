// Ported from DesktopToolDetail.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { DeskCard,DeskSource,DeskTodo,DetailFile,DetailLine,ToolDetail,settledCard } from '../../../core/pang/desktop/desktopToolDetail';
import { openEtaLink } from '../../../platform/EtaTextActions';
import { PangTypography as T,PangSpacing as S,PangShapes as R } from '../../../core/eta/pangTokens';
import { DesktopConfirmDialog } from './DesktopConfirmDialog';

@Component
export struct DesktopActionCard {
  client?:DesktopClient;
  @Prop card:DeskCard={id:'',title:'',brief:'',action:'',phase:''};
  @Prop enabledCard:boolean=false;
  @State private working:boolean=false;
  @State private message:ResourceStr='';
  private dialog?:CustomDialogController;
  aboutToDisappear():void{this.dialog?.close();this.dialog=undefined;}
  private label():ResourceStr{
    switch(this.card.phase){
      case 'dismissed':return $r('app.string.desktop_card_phase_dismissed');
      case 'enabled':return $r('app.string.desktop_card_phase_enabled');
      case 'restart_required':
      case 'restart':return $r('app.string.desktop_card_phase_restart');
      case 'failed':return $r('app.string.desktop_card_phase_failed');
      case 'unconfirmed':return $r('app.string.desktop_card_phase_unconfirmed');
      case 'created':return $r('app.string.desktop_card_phase_created');
      case 'creating':return $r('app.string.desktop_card_phase_creating');
      case 'removed':return $r('app.string.desktop_card_phase_removed');
      case 'cancelled':return $r('app.string.desktop_card_phase_cancelled');
      default:return '';
    }
  }
  private async act(verb:string):Promise<void>{
    if(this.working||!this.enabledCard)return;
    this.working=true;this.message='';
    const result=await this.client?.actOnCard(this.card,verb,verb==='enable');
    this.working=false;
    if(!result)this.message=$r('app.string.desktop_card_failed');
    else if(result.status==='refused'||result.status==='unconfirmed'){
      this.message=$r('app.string.desktop_card_refused',result.reason);
    }
  }
  private confirmEnable():void{
    const id=this.card.id,title=this.card.title;
    this.dialog?.close();
    this.dialog=new CustomDialogController({
      builder:DesktopConfirmDialog({prefix:'desktop-card',title:$r('app.string.desktop_card_enable_confirm_title'),
        summary:$r('app.string.desktop_card_enable_confirm_body',title),action:$r('app.string.desktop_card_enable'),
        confirm:()=>{if(this.card.id===id&&this.card.title===title)void this.act('enable');}}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.dialog.open();
  }
  build(){
    Column({space:4}){
      Row({space:8}){
        Image($r('app.media.ic_rounded_lightbulb')).width(16).height(16).fillColor($r('app.color.pang_text_secondary'))
        Text(this.card.title).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight).fontWeight(FontWeight.Medium)
          .layoutWeight(1).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.pang_text_primary'))
      }.width('100%')
      Text(this.card.brief).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary'))
      if(this.label()){
        Text(this.label()).fontSize(T.Caption).id('desktop-card-phase-'+this.card.id)
          .fontColor(['failed','unconfirmed'].includes(this.card.phase)?$r('app.color.pang_danger'):$r('app.color.pang_text_tertiary'))
      }
      if(this.message){Text(this.message).fontSize(T.Caption).fontColor($r('app.color.pang_danger'))}
      if(this.working){
        Text($r('app.string.desktop_card_working')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      }else if(this.enabledCard&&!settledCard(this.card)){
        if(this.card.action==='create_personalized_page'){
          Text($r('app.string.desktop_card_on_computer')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        }
        Row({space:4}){
          Button($r('app.string.desktop_card_dismiss')).id('desktop-card-dismiss-'+this.card.id)
            .fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
            .height(34).padding({left:14,right:14}).responseRegion({x:0,y:-7,width:'100%',height:48})
            .onClick(()=>{void this.act('dismiss');})
          if(this.card.action==='enable_official_plugin'){
            Button(['failed','unconfirmed'].includes(this.card.phase)?$r('app.string.desktop_card_retry'):$r('app.string.desktop_card_enable'))
              .id('desktop-card-enable-'+this.card.id).fontSize(T.Footnote)
              .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
              .height(34).padding({left:14,right:14}).responseRegion({x:0,y:-7,width:'100%',height:48})
              .onClick(()=>this.confirmEnable())
          }
        }.width('100%').constraintSize({minHeight:38}).justifyContent(FlexAlign.End)
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding({left:12,right:12,top:10,bottom:10})
      .backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md).id('desktop-card-'+this.card.id)
  }
}

@Component
export struct DesktopDiffLines {
  @Prop lines:DetailLine[]=[];
  @State private expanded:boolean=false;
  private visible():number{return this.expanded?600:40;}
  private format(line:DetailLine):string{
    if(line.kind==='gap')return '⋯';
    const numbers=line.old!==undefined||line.next!==undefined?
      String(line.old??'').padStart(4)+' '+String(line.next??'').padStart(4)+' ':'';
    const sign=line.kind==='added'?'+ ':line.kind==='removed'?'− ':'  ';
    return numbers+sign+line.text;
  }
  build(){
    Column(){
      ForEach(this.lines.slice(0,this.visible()),(line:DetailLine)=>{
        Text(this.format(line)).width('100%').fontSize(T.Caption).fontFamily('monospace').lineHeight(T.FootnoteLineHeight).padding({left:10,right:10})
          .fontColor($r('app.color.pang_text_primary')).copyOption(CopyOptions.InApp)
          .backgroundColor(line.kind==='added'?$r('app.color.pang_success_soft'):
            line.kind==='removed'?$r('app.color.pang_danger_soft'):Color.Transparent)
      },(line:DetailLine,index:number)=>String(index)+JSON.stringify(line))
      if(this.lines.length>this.visible()){
        if(!this.expanded){
          Button($r('app.string.desktop_diff_more',this.lines.length-this.visible())).id('desktop-diff-more')
            .constraintSize({minHeight:S.MinTouchTarget}).fontColor($r('app.color.pang_accent')).backgroundColor(Color.Transparent)
            .onClick(()=>{this.expanded=true;})
        }else{
          Text($r('app.string.desktop_diff_more',this.lines.length-this.visible())).fontSize(T.Caption)
            .fontColor($r('app.color.pang_text_tertiary'))
        }
      }
    }.width('100%')
  }
}

@Component
export struct DesktopToolDetail {
  @Prop detail:ToolDetail={id:'',name:'',files:[],todos:[],sources:[],background:false,truncated:false};
  @State private linkFailed:string='';
  private async open(url:string):Promise<void>{
    this.linkFailed='';
    try{await openEtaLink(this.getUIContext().getHostContext() as common.UIAbilityContext,url);}
    catch(_){this.linkFailed=url;}
  }
  @Builder private note(value:ResourceStr){
    Text(value).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
  }
  build(){
    Column({space:S.Sm}){
      if(this.detail.background){this.note($r('app.string.desktop_background_command'))}
      if(this.detail.created!==undefined){this.note($r('app.string.desktop_created_lines',this.detail.created))}
      ForEach(this.detail.files,(file:DetailFile)=>{
        Column(){
          Row({space:6}){
            Text(file.path).fontSize(T.Caption).lineHeight(T.CaptionLineHeight).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1).fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.InApp)
            Text('+'+file.added).fontSize(T.Caption).fontColor($r('app.color.pang_success'))
            Text('−'+file.deleted).fontSize(T.Caption).fontColor($r('app.color.pang_danger'))
          }.width('100%').padding({left:10,right:10,top:7,bottom:7})
          DesktopDiffLines({lines:file.lines})
          if(file.truncated){this.note($r('app.string.desktop_diff_truncated'))}
        }.width('100%').padding({bottom:4}).borderRadius(R.Md).clip(true).backgroundColor($r('app.color.pang_surface_sunken'))
      },(file:DetailFile)=>JSON.stringify(file))
      if(this.detail.truncated){this.note($r('app.string.desktop_diff_truncated'))}
      if(this.detail.todos.length){
        Column({space:4}){
          ForEach(this.detail.todos,(todo:DeskTodo)=>{
            Row({space:S.Sm}){
              if(todo.status==='completed'){
                Image($r('app.media.pang_symbol_check_circle_filled')).width(15).height(15).fillColor($r('app.color.pang_success'))
              }else{
                Circle().width(15).height(15).fill(Color.Transparent).strokeWidth(1.5)
                  .stroke(todo.status==='in_progress'?$r('app.color.pang_accent'):$r('app.color.pang_outline'))
              }
              Text(todo.content).layoutWeight(1).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight)
                .fontColor($r('app.color.pang_text_primary'))
                .decoration({type:todo.status==='completed'?TextDecorationType.LineThrough:TextDecorationType.None})
            }.width('100%')
          },(todo:DeskTodo,index:number)=>String(index)+JSON.stringify(todo))
        }.width('100%')
      }
      if(this.detail.sources.length){this.note($r('app.string.desktop_sources_title'))}
      ForEach(this.detail.sources,(source:DeskSource)=>{
        Column({space:S.Xs}){
          Text(source.title||source.url).fontSize(T.Footnote).fontColor($r('app.color.pang_accent'))
          if(source.title){this.note(source.url)}
          if(this.linkFailed===source.url){this.note($r('app.string.desktop_err_request_failed'))}
        }.width('100%').alignItems(HorizontalAlign.Start).constraintSize({minHeight:S.MinTouchTarget})
          .onClick(()=>{void this.open(source.url);})
      },(source:DeskSource,index:number)=>String(index)+source.url)
    }.alignItems(HorizontalAlign.Start).width('100%')
  }
}
