// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{ArtifactCard,ArtifactWebActivity}.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Bytes } from '../../../platform/Utf8';
import { util } from '@kit.ArkTS';
import { common } from '@kit.AbilityKit';
import { webview } from '@kit.ArkWeb';
import { CARD_POLICY, LocalCardDocument, cardPage, externalCardLink, readOnlyCardPage, webArtifact } from '../../../core/pang/media/webArtifact';
import { PangShapes as R, PangTypography as T, PangSpacing as S } from '../../../core/eta/pangTokens';
import { PangCodeCopyButton } from '../chat/PangCodeCopyButton';
import { EmptyEtaSlot } from '../../eta/components/EtaCard';

@Component
struct LocalArtifactWeb {
  language:string='';
  body:string='';
  failed:()=>void=()=>{};
  private controller:webview.WebviewController=new webview.WebviewController();
  private processToken:string=util.generateRandomUUID();
  private document:LocalCardDocument|undefined=undefined;
  private page:string='';
  private interactive:boolean=false;
  // The Linux preview component implements the base Web API but omits e.g.
  // Web.blockNetwork. Never load the active document on such an engine.
  private supportsIsolation():boolean{
    const component:Object=Web;
    const methods=component as WebAttribute;
    return typeof methods.blockNetwork==='function'&&typeof methods.onLoadIntercept==='function'&&
      typeof methods.onInterceptRequest==='function'&&typeof methods.onScreenCaptureRequest==='function'&&
      typeof methods.enableNativeEmbedMode==='function'&&typeof methods.onRenderProcessNotResponding==='function';
  }
  private alive:boolean=false;
  private pending:string='';

  aboutToAppear():void{
    this.alive=true;
    try{
      this.interactive=this.supportsIsolation();
      this.page=this.interactive?cardPage(this.language,this.body):readOnlyCardPage(this.language,this.body);
      const bytes=utf8Bytes(this.page);
      this.document=new LocalCardDocument(new util.Base64Helper().encodeToStringSync(bytes));
    }catch(_){this.stop();}
  }
  aboutToDisappear():void{this.release();}
  private release():void{
    this.alive=false;this.pending='';this.document?.close();this.page='';
    try{this.controller.stop();}catch(_){}
  }
  private stop():void{
    if(!this.alive)return;
    this.release();this.failed();
  }
  private initial(request:WebResourceRequest,resource:boolean):boolean{
    return this.alive&&this.document?.consume(request.getRequestUrl(),request.isMainFrame(),request.getRequestMethod(),
      request.isRequestGesture(),request.isRedirect(),resource)===true;
  }
  private navigate(request:WebResourceRequest):boolean{
    if(this.initial(request,false))return false;
    const url=request.getRequestUrl();
    if(this.alive&&!this.pending&&request.getRequestMethod()==='GET'&&
      externalCardLink(url,request.isMainFrame(),request.isRequestGesture(),request.isRedirect())){
      this.pending=url;
      this.getUIContext().showAlertDialog({
        title:$r('app.string.artifact_leave'),message:url,cancel:()=>{this.pending='';},
        primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{this.pending='';}},
        secondaryButton:{value:$r('app.string.artifact_open'),fontColor:$r('app.color.miuix_primary'),action:()=>{
          if(!this.alive||this.pending!==url)return;
          this.pending='';
          const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
          void context.openLink(url).catch(()=>{this.stop();});
        }}
      });
    }
    return true;
  }
  private resource(request:WebResourceRequest|undefined):WebResourceResponse{
    const allow=!!request&&this.initial(request,true);
    const response=new WebResourceResponse();
    response.setResponseEncoding('utf-8');
    response.setResponseMimeType(allow?'text/html':'text/plain');
    response.setResponseCode(allow?200:403);
    response.setReasonMessage(allow?'OK':'Blocked');
    response.setResponseHeader([{headerKey:'Content-Security-Policy',headerValue:CARD_POLICY},
      {headerKey:'Cache-Control',headerValue:'no-store'},{headerKey:'Referrer-Policy',headerValue:'no-referrer'}]);
    response.setResponseData(allow?this.page:'');
    return response;
  }
  build(){
    Column(){
      if(this.document&&!this.interactive){
        Row({space:S.Md}){
          Text($r('app.string.tool_browser_preview')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
          Text($r('app.string.status_unsupported')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
          PangCodeCopyButton({text:this.body,started:true})
        }.width('100%').padding({left:S.Md,right:S.Md}).id('artifact-view-only')
        // Some hosts expose a Web node without a rendering engine. The
        // original source remains readable and selectable independently.
        Scroll(){
          Text(this.body).fontSize(T.Mono).fontFamily('monospace').lineHeight(T.MonoLineHeight)
            .fontColor($r('app.color.pang_text_primary')).copyOption(CopyOptions.LocalDevice)
            .width('100%').padding(S.Md).id('artifact-read-only-source')
        }.width('100%').layoutWeight(2).align(Alignment.TopStart).backgroundColor($r('app.color.pang_surface_sunken'))
        Web({src:this.document.url,controller:this.controller,incognitoMode:true,sharedRenderProcessToken:this.processToken})
          .id('artifact-preview-web').width('100%').layoutWeight(1)
          .javaScriptAccess(false).fileAccess(false).domStorageAccess(false).mixedMode(MixedMode.None)
          .onUrlLoadIntercept((event)=>{
            const data=event?.data;
            const url=typeof data==='string'?data:data?.getRequestUrl()||'';
            return !this.alive||url!==this.document?.url;
          })
      }else if(this.document){
        Web({src:this.document.url,controller:this.controller,incognitoMode:true,sharedRenderProcessToken:this.processToken})
          .id('artifact-preview-web').width('100%').height('100%').javaScriptAccess(true).blockNetwork(true).fileAccess(false)
          .databaseAccess(false).domStorageAccess(false).onlineImageAccess(false).geolocationAccess(false)
          .mixedMode(MixedMode.None).cacheMode(CacheMode.Online).enableAutoFill(false).enableNativeEmbedMode(false)
          .allowWindowOpenMethod(false).multiWindowAccess(true).mediaPlayGestureAccess(true)
          .onLoadIntercept((event)=>event?.data?this.navigate(event.data):true)
          .onInterceptRequest((event)=>this.resource(event?.request))
          .onShowFileSelector((event)=>{event?.result.handleFileList([]);return true;})
          .onPermissionRequest((event)=>{event?.request.deny();})
          .onScreenCaptureRequest((event)=>{event?.handler.deny();})
          .onGeolocationShow((event)=>{event?.geolocation.invoke(event.origin,false,false);})
          .onContextMenuShow((event)=>{event?.result.closeContextMenu();return true;})
          .onAlert((event)=>{event?.result.handleCancel();return true;})
          .onConfirm((event)=>{event?.result.handleCancel();return true;})
          .onPrompt((event)=>{event?.result.handleCancel();return true;})
          .onBeforeUnload((event)=>{event?.result.handleConfirm();return true;})
          .onConsole(()=>true).onWindowNew(()=>{}).onDownloadStart(()=>{})
          .onRenderExited(()=>{this.stop();return true;})
          .onRenderProcessNotResponding(()=>{this.stop();})
          .onErrorReceive((event)=>{if(event?.request.isMainFrame())this.stop();})
      }
    }.width('100%').height('100%')
  }
}

@Component
export struct WebArtifactCard {
  @Prop @Watch('reset') language:string='';
  @Prop @Watch('reset') body:string='';
  @BuilderParam source:()=>void=EmptyEtaSlot;
  @State private expanded:boolean=false;
  @State private visible:boolean=false;
  @State private stopped:boolean=false;
  private reset():void{this.visible=false;this.expanded=false;this.stopped=false;}
  aboutToDisappear():void{this.visible=false;}
  private label():ResourceStr{
    return this.language.trim().toLowerCase()==='svg'?$r('app.string.artifact_svg'):$r('app.string.artifact_html');
  }
  private title():ResourceStr{return webArtifact(this.language,this.body)?.title||this.label();}
  @Builder private viewer(){
    Column(){
      Row({space:S.Md}){
        Text(this.title()).layoutWeight(1).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
          .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
        Button($r('app.string.artifact_close')).height(S.MinTouchTarget)
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
          .onClick(()=>{this.visible=false;}).id('artifact-close')
      }.width('100%').padding(S.Md)
      if(this.stopped){
        Button($r('app.string.artifact_retry')).constraintSize({minHeight:S.MinTouchTarget})
          .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
          .onClick(()=>{this.stopped=false;})
      }else{
        LocalArtifactWeb({body:this.body,language:this.language,failed:()=>{this.stopped=true;}}).layoutWeight(1)
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
  }
  build(){
    Column({space:S.Md}){
      Text(this.title()).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
        .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
      Text(this.label()).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      Row({space:S.Md}){
        Button($r('app.string.artifact_open')).height(S.MinTouchTarget).id('artifact-open')
          .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
          .onClick(()=>{this.stopped=false;this.visible=true;})
          .bindContentCover(this.visible,this.viewer,{enableSafeArea:true,onDisappear:()=>{this.visible=false;}})
        Button(this.expanded?$r('app.string.artifact_hide'):$r('app.string.artifact_source'))
          .height(S.MinTouchTarget).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
          .accessibilityText(this.expanded?$r('app.string.artifact_hide'):$r('app.string.artifact_source'))
          .onClick(()=>{this.expanded=!this.expanded;}).id('artifact-source')
      }
      if(this.expanded){this.source()}
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg).backgroundColor($r('app.color.pang_surface')).borderRadius(R.Md)
  }
}
