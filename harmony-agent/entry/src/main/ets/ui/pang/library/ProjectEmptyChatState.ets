// Port of ui/screens/projects/ProjectEmptyChatState.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { projectDirectoryLabel } from '../../../core/pang/library/projectDirectory';
import { PangTypography as T, PangSpacing as G } from '../../../core/eta/pangTokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';

@Component
export struct ProjectEmptyChatState {
  controller:FoundationController|undefined=undefined;
  @Prop projectName:string='';
  @Prop @Watch('readGuide') projectId:string='';
  @State private directory:string='';
  @State private guide:string='';
  @State private lost:boolean=false;
  private generation:number=0;
  aboutToAppear():void{this.readGuide();}
  aboutToDisappear():void{this.generation++;}
  private readGuide():void{
    this.generation++;this.guide='';this.lost=false;
    this.directory=this.controller?.ports.chats.projectFor(this.projectId)?.directory||'';
    if(this.directory)void this.load(this.directory,this.generation);
  }
  private async load(uri:string,generation:number):Promise<void>{
    try{
      const guide=await this.controller?.ports.projectDirectory?.load(uri);
      if(generation===this.generation)this.guide=guide?.name||'';
    }catch(_){if(generation===this.generation)this.lost=true;}
  }
  build(){
    Column(){
      Image($r('app.media.pang_symbol_folder')).width(G.MinTouchTarget).height(G.MinTouchTarget)
        .fillColor($r('app.color.pang_text_tertiary')).accessibilityLevel('no')
      Text(this.projectName).fontSize(T.Headline).lineHeight(T.HeadlineLineHeight+'fp').fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).maxLines(1).width('100%')
        .textOverflow({overflow:TextOverflow.Ellipsis}).margin({top:G.Md,bottom:S.Dp6}).id('project-empty-name')
      if(this.directory){
        Text(projectDirectoryLabel(this.directory)).fontSize(T.Footnote).fontFamily('monospace').maxLines(1)
          .fontColor($r('app.color.pang_text_secondary')).textOverflow({overflow:TextOverflow.Ellipsis})
          .textAlign(TextAlign.Center).width('100%').id('project-empty-path')
        Text(this.lost?$r('app.string.project_folder_grant_lost'):this.guide?$r('app.string.project_hub_guide_detected',this.guide):' ')
          .fontSize(T.Footnote).fontColor(this.lost?$r('app.color.pang_danger'):$r('app.color.pang_text_secondary'))
          .margin({top:G.Xs}).textAlign(TextAlign.Center).id('project-empty-guide')
      }else{
        Text($r('app.string.project_empty_topic_hint')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
          .textAlign(TextAlign.Center).width('100%')
      }
      Row({space:G.Sm}){
        if(this.directory){
          EtaTextButton({controlId:'project-empty-files',text:$r('app.string.project_hub_open_files'),
            isEnabled:!this.lost,onAction:()=>{void this.controller?.pickAttachment('file');}})
        }
        Button($r('app.string.project_edit')).id('project-empty-edit').fontSize(T.Footnote).fontWeight(FontWeight.Medium)
          .constraintSize({minHeight:S.Dp44}).padding({left:G.Md,right:G.Md})
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.eta_transparent'))
          .onClick(()=>{this.controller?.editChatProject(this.projectId);})
      }.margin({top:G.Lg})
    }.width('100%').padding({left:S.Dp28,right:S.Dp28,bottom:G.Lg}).id('project-empty')
  }
}
