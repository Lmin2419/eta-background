// Compact explicit local metadata preview only. No attachment/send/draft/model wiring.
import { common } from '@kit.AbilityKit';
import { FoundationController, ShellState, emptyShellState } from '../../core/foundation/controller';
import { AttachmentPreviewCandidate, AttachmentPreviewSelection } from '../../core/attachment/selectedAttachmentPreview';
import { chooseLocalAttachmentPreview, LocalAttachmentPreviewSafety } from '../../platform/LocalAttachmentPreviewPicker';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';
import { EtaChatDefaults as C, EtaModelPickerDefaults as M } from '../../core/eta/tokens';

type PreviewState='idle'|'choosing'|'accepted'|'cancelled'|'rejected'|'cleanup-failed';

/** Root must explicitly wire actual EntryAbility lifecycle callbacks. Unknown is not foreground. */
export class PangLocalAttachmentPreviewRuntime {
  private static foreground:boolean=false;
  private static listeners:Set<()=>void>=new Set();
  static foregroundChanged(value:boolean):void{
    PangLocalAttachmentPreviewRuntime.foreground=value;
    PangLocalAttachmentPreviewRuntime.listeners.forEach(listener=>listener());
  }
  static isForeground():boolean{return PangLocalAttachmentPreviewRuntime.foreground;}
  static subscribe(listener:()=>void):()=>void{
    PangLocalAttachmentPreviewRuntime.listeners.add(listener);
    return ()=>{PangLocalAttachmentPreviewRuntime.listeners.delete(listener);};
  }
}

@Component
export struct PangLocalAttachmentPreview {
  @Prop @Watch('scopeChanged') state:ShellState=emptyShellState();
  // Root enables only on actual native product and after measuring sufficient row width.
  @Prop @Watch('scopeChanged') pickerEnabled:boolean=false;
  @Prop @Watch('scopeChanged') rowHasRoom:boolean=false;
  // Dedicated preview fixture only. Never set this in the normal composer.
  @Prop fixtureUnavailable:boolean=false;
  controller:FoundationController|undefined=undefined;
  @State private candidate:AttachmentPreviewCandidate|null=null;
  @State private result:PreviewState='idle';
  @State private reading:boolean=false;
  @State private scopeReady:boolean=false;
  @State private panelVisible:boolean=false;
  private selection:AttachmentPreviewSelection=new AttachmentPreviewSelection();
  private identity:string='';
  private generation:number=0;
  private pickerEpoch:number=0;
  private disposed:boolean=true;
  private unsubscribe:(()=>void)|undefined=undefined;
  private unsubscribeForeground:(()=>void)|undefined=undefined;

  aboutToAppear():void{
    this.disposed=false;this.reading=false;
    if(!this.fixtureUnavailable){
      this.unsubscribe=this.controller?.subscribe(()=>{this.scopeChanged();});
      this.unsubscribeForeground=PangLocalAttachmentPreviewRuntime.subscribe(()=>{this.foregroundChanged();});
    }
    this.scopeChanged();
  }
  aboutToDisappear():void{
    this.disposed=true;this.pickerEpoch++;
    this.unsubscribe?.();this.unsubscribe=undefined;
    this.unsubscribeForeground?.();this.unsubscribeForeground=undefined;
    this.dismiss();
  }
  private routeIdentity():string{
    const controller=this.controller;
    if(this.disposed||this.fixtureUnavailable||!this.pickerEnabled||!this.rowHasRoom||!controller||!this.state.ready||
      controller.navigation.screen!=='chat'||controller.navigation.drawer||controller.navigation.sheet!=='none'||
      this.state.chat.messageEdit!==null||this.state.chat.active)return '';
    const id=controller.ports.chats.selectedId;
    return id&&this.state.chat.id===id&&!controller.runtime.active(id)?id:'';
  }
  private scopeChanged():void{
    const next=this.routeIdentity();
    const ready=!!next&&PangLocalAttachmentPreviewRuntime.isForeground();
    if(this.scopeReady!==ready)this.scopeReady=ready;
    if(next===this.identity)return;
    this.identity=next;this.dismiss();
  }
  private foregroundChanged():void{
    if(!PangLocalAttachmentPreviewRuntime.isForeground()){
      this.panelVisible=false;
      // The explicit system picker can temporarily background the app.
      // Only a pending user picker request token (never file/result) may survive that transition.
      // A selection arriving before the actual foreground callback is rejected.
      if(!this.reading)this.revoke('idle');
      else this.candidate=null;
    }
    this.scopeChanged();
  }
  private revoke(result:PreviewState):void{
    this.generation++;this.selection.clear();this.candidate=null;this.result=result;
  }
  private dismiss():void{
    this.panelVisible=false;this.revoke('idle');
  }
  private current(generation:number,identity:string):boolean{
    return !this.disposed&&generation===this.generation&&!!identity&&
      this.routeIdentity()===identity&&PangLocalAttachmentPreviewRuntime.isForeground();
  }
  private openPanel():void{
    if(this.scopeReady&&!this.reading&&!LocalAttachmentPreviewSafety.cleanupUncertain){
      this.revoke('idle');this.panelVisible=true;
    }
  }
  private async choose():Promise<void>{
    const identity=this.routeIdentity();
    if(!identity||!this.panelVisible||this.reading||!PangLocalAttachmentPreviewRuntime.isForeground()||
      LocalAttachmentPreviewSafety.cleanupUncertain)return;
    this.revoke('choosing');this.reading=true;this.panelVisible=false;
    const generation=this.generation,epoch=++this.pickerEpoch;
    const selectionGeneration=this.selection.begin();
    try{
      const result=await chooseLocalAttachmentPreview(this.getUIContext().getHostContext() as common.UIAbilityContext,
        this.selection,selectionGeneration,()=>this.current(generation,identity));
      if(!this.current(generation,identity)||result==='stale'){
        if(!this.disposed&&this.generation===generation)this.dismiss();
        return;
      }
      if(result==='accepted'){
        const candidate=this.selection.snapshot()[0];
        if(candidate){this.candidate=candidate;this.result='accepted';}
        else this.revoke('rejected');
      }else this.revoke(result==='cleanup-failed'?'cleanup-failed':result==='cancelled'?'cancelled':'rejected');
      this.panelVisible=true;
    }catch(_){
      if(this.current(generation,identity)){this.revoke('rejected');this.panelVisible=true;}
    }finally{
      if(!this.disposed&&this.pickerEpoch===epoch)this.reading=false;
    }
  }
  private statusText():Resource{
    switch(this.result){
      case 'choosing':return $r('app.string.pang_attachment_preview_choosing');
      case 'accepted':return $r('app.string.pang_attachment_preview_accepted');
      case 'cancelled':return $r('app.string.pang_attachment_preview_cancelled');
      case 'rejected':return $r('app.string.pang_attachment_preview_rejected');
      case 'cleanup-failed':return $r('app.string.pang_attachment_preview_cleanup_failed');
      default:return $r('app.string.pang_attachment_preview_scope');
    }
  }
  @Builder private panel(){
    Column({space:S.Sm}){
      Text(this.statusText()).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      if(this.candidate!==null){
        Column({space:S.Xs}){
          Text(this.candidate.displayName).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
            .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
          Text($r('app.string.pang_attachment_preview_type',this.candidate.mimeType)).fontSize(T.Subhead)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
          Text($r('app.string.pang_attachment_preview_bytes',this.candidate.sizeBytes)).fontSize(T.Subhead)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
          Button($r('app.string.pang_attachment_preview_remove')).fontSize(T.Subhead)
            .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>{this.revoke('cancelled');})
        }.id('pang-local-attachment-candidate').width('100%').padding(S.Sm)
          .borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
      }else if(!LocalAttachmentPreviewSafety.cleanupUncertain){
        Button($r('app.string.pang_attachment_preview_choose')).fontSize(T.Body).width('100%')
          .constraintSize({minHeight:S.MinTouchTarget})
          .enabled(this.scopeReady&&!this.reading).onClick(()=>{void this.choose();})
      }
      Button($r('app.string.pang_attachment_preview_close')).fontSize(T.Subhead).width('100%')
        .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>{this.dismiss();})
    }.width(M.ModelPopupWidth).padding(S.Md).alignItems(HorizontalAlign.Start)
  }
  build(){
    if(this.fixtureUnavailable||(this.scopeReady&&(this.panelVisible||!LocalAttachmentPreviewSafety.cleanupUncertain))){
      Button({type:ButtonType.Normal}){
        Row({space:S.Xs}){
          Image($r('app.media.ic_rounded_add')).width(C.ActionIconSize).height(C.ActionIconSize)
            .fillColor(this.fixtureUnavailable?$r('app.color.miuix_disabled_on_surface'):$r('app.color.pang_text_primary'))
          Text($r('app.string.pang_attachment_preview_short')).fontSize(T.Caption)
            .fontColor(this.fixtureUnavailable?$r('app.color.miuix_disabled_on_surface'):$r('app.color.pang_text_secondary'))
        }
      }.id('pang-local-attachment-choose').accessibilityText($r('app.string.pang_attachment_preview_choose'))
        .constraintSize({minWidth:S.MinTouchTarget,minHeight:S.MinTouchTarget})
        .padding({left:S.Xs,right:S.Xs}).backgroundColor($r('app.color.eta_transparent'))
        .enabled(!this.fixtureUnavailable&&this.scopeReady&&!this.reading&&!LocalAttachmentPreviewSafety.cleanupUncertain)
        .onClick(()=>{this.openPanel();})
        .bindPopup(this.panelVisible,{builder:this.panel,placement:Placement.TopLeft,enableArrow:true,
          popupColor:$r('app.color.pang_surface'),onStateChange:(event)=>{
            if(!event.isVisible&&!this.reading&&this.panelVisible){this.dismiss();}
          }})
    }
  }
}
