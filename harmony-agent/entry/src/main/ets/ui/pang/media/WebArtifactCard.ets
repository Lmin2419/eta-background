// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{ArtifactCard,ArtifactWebActivity}.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Bytes } from '../../../platform/Utf8';
import { util } from '@kit.ArkTS';
import { common } from '@kit.AbilityKit';
import { webview } from '@kit.ArkWeb';
import { CARD_POLICY, LocalCardDocument, cardPage, externalCardLink, readOnlyCardPage } from '../../../core/pang/media/webArtifact';
import { PangShapes as R, PangTypography as T, PangSpacing as S } from '../../../core/eta/pangTokens';
import { PangCodeCopyButton } from '../chat/PangCodeCopyButton';
import { cardVersions,replyArtifact,ReplyArtifact,Revisions } from '../../../core/pang/data/artifactHistory49';
import { ExportActions49 } from '../data/ExportActions49';
import { ChartPreview49 } from '../data/ChartPreview49';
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

  @State private ready:boolean=false;
  private generation:number=0;
  aboutToAppear():void{
    this.alive=true;this.ready=false;
    void this.prepare(++this.generation);
  }
  private async prepare(generation:number):Promise<void>{
    try{
      this.interactive=this.supportsIsolation();
      this.page=this.interactive?cardPage(this.language,this.body):readOnlyCardPage(this.language,this.body);
      const bytes=utf8Bytes(this.page);
      const encoded=await new util.Base64Helper().encodeToString(bytes);
      if(!this.alive||generation!==this.generation)return;
      if(!encoded)throw Error('EMPTY_DOCUMENT');
      this.document=new LocalCardDocument(encoded);this.ready=true;
    }catch(_){if(this.alive&&generation===this.generation)this.stop();}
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
      if(this.ready&&this.document&&!this.interactive){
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
      }else if(this.ready&&this.document){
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
  @Prop @Watch('reset') writing:boolean=false;
  @Prop @Watch('reset') revisions:Revisions|undefined=undefined;
  @BuilderParam source:()=>void=EmptyEtaSlot;
  @State private expanded:boolean=false;
  @State private visible:boolean=false;
  @State private stopped:boolean=false;
  @State private selected:number=0;
  @State private group:Revisions={items:[],superseded:false};
  @State private item:ReplyArtifact={kind:'',body:'',title:'',complete:false};
  aboutToAppear():void{this.reset();}
  private reset():void{
    const parsed=replyArtifact(this.language,this.body,this.writing);
    if(!parsed){this.visible=false;this.group={items:[],superseded:false};return;}
    const group=cardVersions(parsed,this.revisions);
    if(group.superseded===this.group.superseded&&group.items.length===this.group.items.length&&
      group.items.every((card:ReplyArtifact,i:number)=>card.kind===this.group.items[i].kind&&card.body===this.group.items[i].body&&
        card.complete===this.group.items[i].complete))return;
    if(this.item.kind!==parsed.kind||this.group.superseded!==group.superseded)this.expanded=false;
    this.visible=false;this.stopped=false;
    this.group=group;
    this.select(group.items.length-1);
  }
  private select(index:number):void{
    if(index<0||index>=this.group.items.length)return;
    this.selected=index;
    this.item=this.group.items[index];
  }
  aboutToDisappear():void{this.visible=false;}
  private label():Resource{
    if(this.item.kind==='chart')return $r('app.string.artifact_chart');
    if(this.item.kind==='csv')return $r('app.string.artifact_csv');
    return this.item.kind==='svg'?$r('app.string.artifact_svg'):$r('app.string.artifact_html');
  }
  private title():ResourceStr{return this.item.title||this.label();}
  private sample():string{return this.item.body.split(/\r\n?|\n/,4).slice(1).map((row:string)=>row.slice(0,64)).join('\n');}
  @Builder private fullSource(){
    Scroll(){
      Text(this.item.body).fontFamily('monospace').fontSize(13).fontColor($r('app.color.pang_text_primary')).id('artifact-body')
    }.width('100%').align(Alignment.TopStart).scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto)
  }
  @Builder private viewer(){
    Column({space:this.item.chart||this.item.kind==='csv'?S.Lg:0}){
      if(this.item.kind==='svg'||this.item.kind==='html'){
        ExportActions49({card:this.item,webBar:true,version:this.selected+1,close:()=>{this.visible=false;}})
      }else{
      Row({space:S.Md}){
        Column(){
          if(this.item.kind!=='chart'||!this.item.title){
            Text(this.title()).width('100%').fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))
              .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
          }
          Text($r('app.string.artifact_version',this.selected+1)).fontSize(T.Footnote)
            .fontColor($r('app.color.pang_text_secondary')).id('artifact-view-version')
        }.alignItems(HorizontalAlign.Start).layoutWeight(1)
        Button($r('app.string.artifact_close')).constraintSize({minWidth:48,minHeight:44})
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
          .onClick(()=>{this.visible=false;}).id('artifact-close')
      }.width('100%')
      }
      if(this.item.kind==='chart'||this.item.kind==='csv'){
        Scroll(){
          Column({space:S.Md}){
            ExportActions49({card:this.item,version:this.selected+1})
            if(this.item.chart){
              ChartPreview49({chart:this.item.chart,tag:'artifact-view-chart',exportLayer:true})
            }else{
              this.fullSource()
            }
          }.width('100%')
        }.width('100%').layoutWeight(1).align(Alignment.TopStart)
      }else if(this.stopped){
        Button($r('app.string.artifact_retry')).constraintSize({minHeight:S.MinTouchTarget})
          .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
          .onClick(()=>{this.stopped=false;})
      }else{
        LocalArtifactWeb({body:this.item.body,language:this.item.kind,failed:()=>{this.stopped=true;}}).layoutWeight(1)
      }
    }.width('100%').height('100%').padding(this.item.chart||this.item.kind==='csv'?S.Lg:0).backgroundColor($r('app.color.pang_canvas'))
  }
  @Builder private versions(){
    Row(){
      Button('‹').constraintSize({minWidth:48,minHeight:48}).enabled(this.selected>0).id('artifact-older')
        .accessibilityText($r('app.string.artifact_version',Math.max(1,this.selected)))
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
        .onClick(()=>{this.select(this.selected-1);})
      Text($r('app.string.artifact_version',this.selected+1)).fontColor($r('app.color.pang_text_secondary'))
        .layoutWeight(1).textAlign(TextAlign.Center).id('artifact-version')
      Button('›').constraintSize({minWidth:48,minHeight:48}).enabled(this.selected+1<this.group.items.length).id('artifact-newer')
        .accessibilityText($r('app.string.artifact_version',Math.min(this.group.items.length,this.selected+2)))
        .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
        .onClick(()=>{this.select(this.selected+1);})
    }.width('100%').gesture(PanGesture({direction:PanDirection.Horizontal,distance:8})
      .onActionEnd((event:GestureEvent)=>{if(Math.abs(event.offsetX)>=32)this.select(this.selected+(event.offsetX<0?1:-1));}))
  }
  @Builder private code(){
    Button(this.expanded?$r('app.string.artifact_hide'):this.group.superseded?$r('app.string.artifact_previous'):$r('app.string.artifact_source'))
      .constraintSize({minHeight:S.MinTouchTarget}).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
      .accessibilityText(this.expanded?$r('app.string.artifact_hide'):this.group.superseded?$r('app.string.artifact_previous'):$r('app.string.artifact_source'))
      .onClick(()=>{this.expanded=!this.expanded;}).id(this.group.superseded?'artifact-previous':'artifact-source')
    if(this.expanded){
      if(this.selected===this.group.items.length-1){
        this.source()
      }else{
        PangCodeCopyButton({text:this.item.body,started:true})
        this.fullSource()
      }
    }
  }
  build(){
    Column({space:S.Md}){
      if(this.group.superseded){
        this.code()
      }else if(this.group.items.length){
        if(this.group.items.length>1){this.versions()}
        Text(this.title()).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
          .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
        Text(){
          if(this.item.complete){
            Span(this.label())
            Span($r('app.plural.artifact_title',this.item.body.length,this.item.body.length))
          }else{
            Span($r('app.plural.artifact_writing',this.body.length,this.body.length))
          }
        }.fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).id('artifact-summary')
        if(this.item.complete){
          if(this.item.chart){
            ChartPreview49({chart:this.item.chart,tag:'artifact-inline-chart'})
          }else if(this.item.kind==='csv'){
            Text(this.sample()).fontFamily('monospace').maxLines(3).textOverflow({overflow:TextOverflow.Ellipsis})
              .fontColor($r('app.color.pang_text_primary')).id('artifact-sample')
          }
        }
        // Keep source at the same position while the closing fence is arriving.
        Button($r('app.string.artifact_open')).constraintSize({minHeight:S.MinTouchTarget}).id('artifact-open').enabled(this.item.complete)
            .visibility(this.item.complete?Visibility.Visible:Visibility.Hidden)
            .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
            .onClick(()=>{if(this.item.complete){this.stopped=false;this.visible=true;}})
            .bindContentCover(this.visible,this.viewer,{enableSafeArea:true,onDisappear:()=>{this.visible=false;}})
        this.code()
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(this.group.superseded?0:S.Lg)
      .backgroundColor(this.group.superseded?$r('app.color.eta_transparent'):$r('app.color.pang_surface')).borderRadius(R.Md)
  }
}
