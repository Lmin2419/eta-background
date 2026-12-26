// Explicit local metadata preview only. No draft attachment, send, model or workspace wiring.
import { common } from '@kit.AbilityKit';
import { FoundationController, ShellState, emptyShellState } from '../../core/foundation/controller';
import { AttachmentPreviewCandidate, AttachmentPreviewSelection } from '../../core/attachment/selectedAttachmentPreview';
import { chooseLocalAttachmentPreview } from '../../platform/LocalAttachmentPreviewPicker';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';

type PreviewState = 'idle' | 'choosing' | 'accepted' | 'cancelled' | 'rejected';

@Component
export struct PangLocalAttachmentPreview {
  @Prop @Watch('scopeChanged') state:ShellState=emptyShellState();
  // Root passes true only on the actual native product. Preview never opens a mock picker.
  @Prop @Watch('scopeChanged') pickerEnabled:boolean=false;
  controller:FoundationController|undefined=undefined;
  @State private candidate:AttachmentPreviewCandidate|null=null;
  @State private result:PreviewState='idle';
  @State private reading:boolean=false;
  @State private scopeReady:boolean=false;
  private selection:AttachmentPreviewSelection=new AttachmentPreviewSelection();
  private identity:string='';
  private generation:number=0;
  private pickerEpoch:number=0;
  private disposed:boolean=true;
  private unsubscribe:(()=>void)|undefined=undefined;

  aboutToAppear():void{
    this.disposed=false;
    this.reading=false;
    this.unsubscribe=this.controller?.subscribe(()=>{this.scopeChanged();});
    this.scopeChanged();
  }
  aboutToDisappear():void{
    this.disposed=true;
    this.pickerEpoch++;
    this.unsubscribe?.();this.unsubscribe=undefined;
    this.revoke('idle');
  }
  private currentIdentity():string{
    const controller=this.controller;
    if(this.disposed||!this.pickerEnabled||!controller||!this.state.ready||
      controller.navigation.screen!=='chat'||controller.navigation.drawer||controller.navigation.sheet!=='none')return '';
    const id=controller.ports.chats.selectedId;
    return id&&this.state.chat.id===id?id:'';
  }
  private scopeChanged():void{
    const next=this.currentIdentity();
    const ready=!!next;if(this.scopeReady!==ready)this.scopeReady=ready;
    if(next===this.identity)return;
    this.identity=next;
    this.revoke('idle');
  }
  private revoke(result:PreviewState):void{
    this.generation++;
    this.selection.clear();
    this.candidate=null;
    this.result=result;
  }
  private current(generation:number,identity:string):boolean{
    return !this.disposed&&generation===this.generation&&!!identity&&this.currentIdentity()===identity;
  }
  private async choose():Promise<void>{
    const identity=this.currentIdentity();
    if(!identity||this.reading)return;
    this.revoke('choosing');
    this.reading=true;
    const generation=this.generation,epoch=++this.pickerEpoch;
    const selectionGeneration=this.selection.begin();
    try{
      const result=await chooseLocalAttachmentPreview(this.getUIContext().getHostContext() as common.UIAbilityContext,
        this.selection,selectionGeneration,()=>this.current(generation,identity));
      if(!this.current(generation,identity))return;
      if(result==='accepted'){
        const candidate=this.selection.snapshot()[0];
        if(candidate){this.candidate=candidate;this.result='accepted';}
        else this.revoke('rejected');
      }else this.revoke(result==='cancelled'?'cancelled':'rejected');
    }catch(_){
      if(this.current(generation,identity))this.revoke('rejected');
    }finally{
      if(!this.disposed&&this.pickerEpoch===epoch)this.reading=false;
    }
  }
  private statusText():Resource{
    if(!this.pickerEnabled)return $r('app.string.pang_attachment_preview_unavailable');
    switch(this.result){
      case 'choosing':return $r('app.string.pang_attachment_preview_choosing');
      case 'accepted':return $r('app.string.pang_attachment_preview_accepted');
      case 'cancelled':return $r('app.string.pang_attachment_preview_cancelled');
      case 'rejected':return $r('app.string.pang_attachment_preview_rejected');
      default:return $r('app.string.pang_attachment_preview_scope');
    }
  }
  build(){
    Column({space:S.Xs}){
      Row({space:S.Sm}){
        Button($r('app.string.pang_attachment_preview_choose')).id('pang-local-attachment-choose')
          .fontSize(T.Subhead).constraintSize({minHeight:S.MinTouchTarget})
          .enabled(this.pickerEnabled&&!this.reading&&this.scopeReady)
          .backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_primary'))
          .onClick(()=>{void this.choose();})
        if(this.reading||this.candidate!==null){
          Button(this.reading?$r('app.string.pang_attachment_preview_cancel'):$r('app.string.pang_attachment_preview_remove'))
            .fontSize(T.Subhead).constraintSize({minHeight:S.MinTouchTarget})
            .backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_secondary'))
            .onClick(()=>{this.revoke('cancelled');})
        }
      }.width('100%')
      Text(this.statusText()).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      if(this.candidate!==null){
        Column({space:S.Xs}){
          Text(this.candidate.displayName).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
            .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
          Text($r('app.string.pang_attachment_preview_type',this.candidate.mimeType)).fontSize(T.Subhead)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
          Text($r('app.string.pang_attachment_preview_bytes',this.candidate.sizeBytes)).fontSize(T.Subhead)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
        }.id('pang-local-attachment-candidate').width('100%').padding(S.Sm).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      }
    }.width('100%').padding({left:S.Sm,right:S.Sm})
  }
}
