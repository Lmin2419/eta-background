// Embedded ArkWeb counterpart of the PANG browser. Only site origins are saved.
import { common } from '@kit.AbilityKit';
import { webview } from '@kit.ArkWeb';
import { BrowserPageReset,clearBrowserData,userBrowserTarget,browserDisplayHost } from '../core/eta/browser/browserStage';
import { preferences } from '@kit.ArkData';
import { BrowserNavigation,BrowserPageConfirmation } from '../core/eta/browser/browserPanelState';
import { browserAgentForMode,desktopViewport,DesktopViewport,compactAddressBar,shortBrowserPage,canRefreshPage } from '../core/eta/browser/browserViewport';
import { EtaHaptics } from '../platform/EtaHaptics';
import { EtaHaptic } from '../core/eta/hapticFeedback';
import { BrowserDockTimeline,DockMode,dockDrag,dockRelease } from '../core/eta/browser/chatBrowserDock';
import { BrowserHost } from '../platform/BrowserHost';
import { browserAddress,browserNavigationAllowed,isExternalAppScheme } from '../core/pang/tools/chatBrowser';
import { AsyncBrowserSites,SitePreferences } from '../core/pang/tools/browserSites';
import { EtaListDataSource } from '../ui/eta/components/EtaListDataSource';
import { TypedText } from '../core/eta/typedText';

import { EtaDialogContent,MiuixDialogActions } from '../ui/eta/components/EtaDialogs';
import { MiuixFontSizes as F } from '../core/eta/tokens';
import { PangTypography as T } from '../core/eta/pangTokens';

class BrowserPreferences implements SitePreferences {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private open():Promise<preferences.Preferences>{return preferences.getPreferences(this.context,{name:'pang_browser'});}
  async read(key:string):Promise<string>{return String(await (await this.open()).get(key,''));}
  async write(key:string,value:string):Promise<void>{const store=await this.open();await store.put(key,value);await store.flush();}
  async remove(key:string):Promise<void>{const store=await this.open();await store.delete(key);await store.flush();}
  async clear():Promise<void>{const store=await this.open();await store.clear();await store.flush();}
}

@CustomDialog
struct BrowserConfirmationDialog {
  controller?:CustomDialogController;
  origin:string='';
  message:string='';
  answer:(accepted:boolean)=>void=()=>{};
  @Builder private content(){
    Column({space:12}){
      Scroll(){
        Column({space:8}){
          Text(this.origin).fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary')).width('100%')
          Text(this.message).fontSize(F.Body1).fontColor($r('app.color.pang_text_primary')).width('100%')
        }.width('100%')
      }.width('100%').constraintSize({maxHeight:220}).scrollBar(BarState.Auto)
      MiuixDialogActions({confirmId:'browser-dialog-confirm',cancelId:'browser-dialog-cancel',
        confirmText:$r('app.string.browser_stage_dialog_confirm'),cancelText:$r('app.string.browser_stage_dialog_cancel'),
        onCancel:()=>{this.answer(false);this.controller?.close();},
        onConfirm:()=>{this.answer(true);this.controller?.close();}})
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:$r('app.string.browser_stage_dialog_title'),content:()=>{this.content();}}).margin(16)
  }
}

@CustomDialog
struct BrowserDataConfirmation {
  controller?:CustomDialogController;
  accept:()=>void=()=>{};
  @Builder private actions(){
    MiuixDialogActions({confirmText:$r('app.string.browser_clear_shared_data'),confirmId:'browser-data-delete',cancelId:'browser-data-cancel',
      destructive:true,onCancel:():void=>{this.controller?.close();},onConfirm:():void=>{this.controller?.close();this.accept();}})
  }
  build(){
    EtaDialogContent({title:$r('app.string.browser_clear_shared_data'),summary:$r('app.string.browser_clear_shared_data_message'),
      content:()=>{this.actions();}}).margin(16)
  }
}

// ArkWeb presents the live page itself. Animate just the outline and only
// while the user can see the page and the assistant is driving it.
@Component
struct BrowserActivityOutline {
  @State private pulse:boolean=false;
  build(){
    Row(){}.width('100%').height('100%').border({width:2,color:$r('app.color.pang_accent'),radius:16})
      .opacity(this.pulse?0.55:0.20)
      .animation({duration:1200,iterations:-1,playMode:PlayMode.Alternate,curve:Curve.FastOutSlowIn})
      .hitTestBehavior(HitTestMode.None).accessibilityLevel('no').onAppear(()=>{this.pulse=true;})
  }
}

// Propagate every history, loading and viewport change to the native button,
// including its accessibility label. Ordinary builder arguments are snapshots.
@Component
struct BrowserBarButton {
  @Require @Prop symbol:Resource;
  @Require @Prop label:Resource;
  @Prop isEnabled:boolean=true;
  @Prop companion:boolean=false;
  @Prop highlighted:boolean=false;
  controlId:string='';
  action:()=>void=()=>{};
  private iconSize():number{return this.companion?(this.controlId==='browser-close'?15:16):20;}
  build(){
    Button({type:ButtonType.Circle}){
      Image(this.symbol).width(this.iconSize()).height(this.iconSize())
        .fillColor(this.highlighted?$r('app.color.pang_accent'):this.companion?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_primary'))
    }.width(this.companion?44:40).height(this.companion?44:40).padding(0).id(this.controlId)
      .accessibilityText(this.label).enabled(this.isEnabled)
      .onClick(()=>this.action()).backgroundColor(Color.Transparent)
  }
}
@Component
export struct BrowserPanel {
  chatId:string='';
  @Prop @Watch('syncDock') fullScreen:boolean=false;
  @Prop @Watch('syncDock') wide:boolean=false;
  @Prop compactBar:boolean=false;
  @State private measuredWidth:number=0;
  @State private shortPage:boolean=false;
  @State private canvasVisible:boolean=false;
  private compact():boolean{
    return this.measuredWidth>0?compactAddressBar(this.measuredWidth,this.inline()):this.compactBar;
  }
  @Prop @Watch('syncDock') running:boolean=false;
  @Prop @Watch('syncDock') reply:boolean=false;
  @Prop @Watch('syncDock') keyboard:boolean=false;
  @Prop @Watch('syncDock') hasAttachments:boolean=false;
  @Prop @Watch('expand') requestOpen:number=0;
  onDockMode:(mode:DockMode)=>void=(_mode:DockMode):void=>{};
  @State private mode:DockMode='expanded';
  @State private browsing:boolean=false;
  private dock:BrowserDockTimeline=new BrowserDockTimeline();
  private dockTimeout:number=-1;
  private idle:boolean=false;
  private inline():boolean{return !this.wide&&!this.fullScreen;}
  private companion():boolean{return this.wide&&!this.fullScreen;}
  private toggleControl():void {
    if(this.clearing||!this.mounted||!this.companion())return;
    this.setManual(!this.manual);
    this.syncDock();
  }
  @State private dragY:number=0;
  private dragMode:DockMode='hidden';
  private dragChat:string='';
  private beginDrag():void{
    this.dragMode=this.inline()?this.mode:'hidden';
    this.dragChat=this.chatId;
  }
  private canDrag():boolean{
    return this.mounted&&this.inline()&&this.mode!=='hidden'&&this.dragMode===this.mode&&
      this.chatId===this.dragChat&&!this.clearing&&!this.pageDialog;
  }
  private stretch():number{return Math.max(-.025,Math.min(.035,this.dragY/420));}
  private finishDrag(offset:number,cancelled:boolean):void{
    const action=dockRelease(this.dragMode,offset,cancelled||!this.canDrag());
    this.dragMode='hidden';
    if(this.mounted&&this.dragY!==0){
      this.getUIContext().animateTo({duration:180,curve:Curve.EaseOut},()=>{this.dragY=0;});
    }
    if(action==='none')return;
    EtaHaptics.perform(action==='full'?EtaHaptic.LongPress:EtaHaptic.TextHandleMove);
    if(action==='full')this.showStage(true);
    else if(action==='expand')this.expand();
    else if(action==='collapse')this.collapse();
    else{
      this.dock.choose('dismissed');
      if(!this.running&&!this.dock.agentActive)this.onClose();
      else this.syncDock();
    }
  }
  private collapse():void{
    this.dock.choose('collapsed');this.syncDock();
  }
  private expand():void{
    this.dock.choose('expanded');this.syncDock();
  }
  private syncDock():void{
    if(!this.mounted)return;
    clearTimeout(this.dockTimeout);
    const now=Date.now();
    this.dock.update(this.running,this.reply,now);
    this.browsing=this.dock.agentActive;
    const next=this.inline()?this.dock.mode(now,this.manual,!!this.pageDialog,
      this.keyboard&&!this.focused,this.hasAttachments&&!this.focused):'expanded';
    if(next!==this.mode||!this.inline()||this.pageDialog){
      this.dragMode='hidden';
      this.dragY=0;
    }
    if(next!==this.mode){this.mode=next;this.onDockMode(next);}
    this.host.setPaused(this.manual||next==='hidden');
    if(next==='hidden'&&this.dock.shouldRelease(now)){this.onClose();return;}
    const asleep=next==='hidden'&&this.dock.shouldPause(now);
    if(asleep!==this.idle){
      this.idle=asleep;
      try{if(this.idle)this.host.controller.onInactive();else this.host.controller.onActive();}catch(_){}
    }
    const delay=this.dock.next(now);
    if(delay>0)this.dockTimeout=setTimeout(()=>this.syncDock(),delay);
  }
  onFull:(active:boolean)=>void=()=>{};
  @State private manual:boolean=false;
  @State private agentUsed:boolean=false;
  @State private menuOpen:boolean=false;
  // onPageBegin also covers failed and stopped pages that can be reloaded.
  // The text field can contain an unsent draft, so it is never used here.
  @State private pageUrl:string='';
  @State private committed:string='';
  @State private clearing:boolean=false;
  @State @Watch('syncDock') private focused:boolean=false;
  private clearDialog?:CustomDialogController;
  private mounted:boolean=false;
  private setManual(value:boolean):void{
    this.manual=value;this.host.setPaused(value);
  }
  private showStage(full:boolean):void{
    this.menuOpen=false;this.setManual(full);this.onFull(full);this.expand();
  }
  private pageReset:BrowserPageReset=new BrowserPageReset();
  private closeCurrentPage():void{
    this.menuOpen=false;
    if(!this.mounted||this.clearing)return;
    if(!this.fullScreen){this.onClose();return;}
    this.cancelPageDialog();
    try{
      this.getUIContext().getFocusController().clearFocus();
      this.host.invalidate();
      if(this.loading||this.committed||this.canGoBack||this.canGoForward||this.agentUsed){
        if(!this.host.frameReady())throw Error();
        this.pageReset.request(this.navigation.loading,
          ()=>this.navigation.stopFromUser(()=>this.host.controller.stop()),
          ()=>this.host.controller.loadUrl('about:blank'));
      }
      this.typed=new TypedText();this.url='';this.committed='';this.pageUrl='';
      this.failed=false;this.external=false;this.canGoBack=false;this.canGoForward=false;
    }catch(_){this.loading=this.navigation.loading;this.failed=true;}
  }
  private async externalPage():Promise<void>{
    const current=this.committed;
    if(!this.mounted)return;
    const ui=this.getUIContext();
    try{
      if(!current||!this.host.frameReady()||this.host.controller.getUrl()!==current)throw Error();
      const safe=browserAddress(current);
      const context=ui.getHostContext() as common.UIAbilityContext;
      await context.startAbility({action:'ohos.want.action.viewData',uri:safe});
    }catch(_){if(this.mounted)ui.getPromptAction().showToast({message:$r('app.string.browser_no_external_app')});}
  }
  private confirmSharedData():void{
    if(this.clearing||!this.mounted)return;
    this.clearDialog=new CustomDialogController({customStyle:true,builder:BrowserDataConfirmation({
      accept:()=>{void this.resetBrowsing();}
    })});
    this.clearDialog.open();
  }
  private async resetBrowsing():Promise<void>{
    if(this.clearing||!this.mounted||BrowserHost.current!==this.host)return;
    const ui=this.getUIContext(),context=ui.getHostContext() as common.UIAbilityContext;
    const sites=this.sites||new AsyncBrowserSites(this.chatId,new BrowserPreferences(context));
    this.clearing=true;this.cancelPageDialog();this.setManual(true);
    const ok=await clearBrowserData({
      closePages:():void=>{
        try{this.host.controller.stop();}catch(_){}
        try{this.host.controller.clearHistory();}finally{this.host.release(this.chatId);this.onClose();}
      },
      clearCookies:async():Promise<void>=>{await webview.WebCookieManager.clearAllCookies();},
      clearStorage:():void=>{webview.WebStorage.deleteAllData();},
      clearCache:():void=>{webview.WebviewController.removeAllCache(true);},
      clearSites:():Promise<void>=>sites.clearAll()
    });
    if(!ok)ui.getPromptAction().showToast({message:$r('app.string.browser_user_action_failed')});
  }
  onClose:()=>void=()=>{};
  @State private siteCount:number=0;
  private tabs:EtaListDataSource<string>=new EtaListDataSource<string>();
  private sites:AsyncBrowserSites|undefined;
  @State private url:string='';
  @State private failed:boolean=false;
  @State private external:boolean=false;
  @State private shortcutsUnavailable:boolean=false;
  @State private loading:boolean=false;
  @State private progress:number=0;
  @State private canGoBack:boolean=false;
  @State private canGoForward:boolean=false;
  @State private desktop:boolean=false;
  @State private viewport:DesktopViewport=desktopViewport(320,200);
  private appliedDesktop:boolean=false;
  onDesktop:(value:boolean)=>void=(_value:boolean)=>{};
  private applyViewport(value:boolean):void{
    if(value===this.appliedDesktop)return;
    const original=webview.WebviewController.getDefaultUserAgent();
    this.host.controller.setCustomUserAgent(browserAgentForMode(original,value));
    this.appliedDesktop=value;
  }
  private toggleViewport():void{
    this.menuOpen=false;
    if(this.clearing||!this.mounted)return;
    const desktop=!this.desktop;
    try{
      this.cancelPageDialog();this.host.invalidate();
      if(this.committed||this.loading)this.applyViewport(desktop);
      this.desktop=desktop;this.onDesktop(desktop);
      if(this.committed&&!this.loading)this.host.controller.refresh();
    }catch(_){this.failed=true;}
  }
  private history(back:boolean):void{
    this.cancelPageDialog();this.host.invalidate();
    if(back&&!this.canGoBack){if(this.fullScreen)this.showStage(false);else this.onClose();return;}
    if(!this.host.frameReady())return;
    try{
      if(back&&this.host.controller.accessBackward())this.host.controller.backward();
      else if(!back&&this.host.controller.accessForward())this.host.controller.forward();
      else if(back){if(this.fullScreen)this.showStage(false);else this.onClose();}
    }catch(_){this.failed=true;}
  }
  private typed:TypedText=new TypedText();
  private addressController:TextInputController=new TextInputController();
  private host:BrowserHost=new BrowserHost();
  private navigation:BrowserNavigation=new BrowserNavigation();
  private confirmation=new BrowserPageConfirmation();
  private pageDialog?:CustomDialogController;
  private cancelPageDialog():void{
    const dialog=this.pageDialog;
    this.pageDialog=undefined;this.syncDock();
    try{this.confirmation.dismiss();}catch(_){this.failed=true;}
    try{dialog?.close();}catch(_){this.failed=true;}
  }
  private confirmPage(event:OnConfirmEvent):boolean{
    const url=event.url;
    const owner=this.chatId;
    try{
      const request=this.confirmation.ask(url,event.message,():boolean=>this.host.frameReady()&&this.host.owner===owner&&
        this.chatId===owner&&browserNavigationAllowed(url)&&this.host.controller.getUrl()===url,
        (accepted:boolean):void=>{if(accepted)event.result.handleConfirm();else event.result.handleCancel();});
      if(!request)return true;
      const answer=(accepted:boolean):void=>{
        if(this.confirmation.pending!==request)return;
        this.pageDialog=undefined;this.syncDock();
        try{this.confirmation.resolveFromUser(request,accepted);}catch(_){this.failed=true;}
      };
      this.pageDialog=new CustomDialogController({
        builder:BrowserConfirmationDialog({origin:request.origin,message:request.message,answer:answer}),
        cancel:()=>answer(false),onDidDisappear:()=>answer(false),customStyle:true,closeAnimation:{duration:0}
      });
      this.pageDialog.open();this.syncDock();
    }catch(_){
      this.cancelPageDialog();
      this.failed=true;
    }
    return true;
  }
  private displaySites(sites:string[]):void{
    this.tabs.replace(sites);
    this.siteCount=sites.length;
  }
  private async updateSites(sites:AsyncBrowserSites,action:Promise<string[]>):Promise<void>{
    try{
      const rows=await action;
      if(this.mounted&&this.sites===sites&&!this.clearing){this.displaySites(rows);this.shortcutsUnavailable=false;}
    }catch(_){if(this.mounted&&this.sites===sites&&!this.clearing)this.shortcutsUnavailable=true;}
  }
  private confirmClear():void{
    const sites=this.sites;
    if(!sites)return;
    this.getUIContext().showAlertDialog({
      title:$r('app.string.pang_browser_clear_sites'),
      message:$r('app.string.pang_browser_clear_sites_hint'),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_delete'),fontColor:$r('app.color.miuix_error'),action:()=>{
        if(this.sites!==sites||!this.host.frameReady())return;
        void this.updateSites(sites,sites.clear().then(():string[]=>[]));
      }}
    });
  }
  aboutToAppear():void{
    this.mounted=true;
    this.host.activate(this.chatId,()=>this.cancelPageDialog());
    this.host.onAgentUse=()=>{
      if(!this.mounted)return;
      this.agentUsed=true;this.dock.onAgent();this.syncDock();
    };
    this.syncDock();
    try{
      const store=new BrowserPreferences(this.getUIContext().getHostContext() as common.UIAbilityContext);
      const sites=new AsyncBrowserSites(this.chatId,store);
      this.sites=sites;
      void this.updateSites(sites,sites.all());
    }catch(_){this.displaySites([]);this.shortcutsUnavailable=true;}
  }
  aboutToDisappear():void{
    this.mounted=false;clearTimeout(this.dockTimeout);this.clearDialog?.close();this.host.onAgentUse=undefined;
    this.host.release(this.chatId);
    this.sites=undefined;
  }
  private open(text:string):void{
    this.cancelPageDialog();
    this.external=false;
    try{
      this.url=userBrowserTarget(text);
      // Android navigate() dismisses the keyboard only after resolving a valid target.
      // ArkWeb can reject the request without ever taking focus from the address field.
      if(this.focused){
        // A narrow field otherwise keeps the horizontal scroll offset of the editing cursor.
        if(this.fullScreen)this.addressController.caretPosition(0);
        this.getUIContext().getFocusController().clearFocus();
      }
      this.failed=false;
      this.host.invalidate();
      this.applyViewport(this.desktop);
      this.host.controller.loadUrl(this.url);
    }catch(_){this.external=isExternalAppScheme(text);this.failed=true;}
  }
  private canRefresh():boolean{
    return canRefreshPage(this.pageUrl,this.focused,this.loading,this.clearing);
  }
  private refreshOrStop():void{
    if(!this.canRefresh()||!this.host.frameReady())return;
    this.cancelPageDialog();
    this.host.invalidate();
    try{
      if(this.navigation.loading){
        this.navigation.stopFromUser(()=>this.host.controller.stop());
        this.loading=this.navigation.loading;
      }else{
        this.host.controller.refresh();
      }
    }catch(_){this.failed=true;}
  }
  private loadFailed(request:WebResourceRequest|undefined):void{
    if(!request||!this.host.frameReady())return;
    try{
      if(!this.navigation.fail(request.getRequestUrl(),request.isMainFrame()))return;
      this.cancelPageDialog();
    }catch(_){return;}
    this.host.invalidate();
    this.loading=false;
    this.failed=true;
  }
  private loaded(url:string):void{
    if(!this.host.frameReady()||!url)return;
    try{
      if(!this.navigation.end(url,this.host.controller.getUrl()))return;
      this.loading=false;
      this.pageUrl=url;
      this.pageReset.committed(url,()=>this.host.controller.clearHistory());
      this.canGoForward=this.host.controller.accessForward();
      if(url==='about:blank'){this.canGoBack=false;this.committed='';if(!this.focused)this.url='';return;}
      this.canGoBack=this.host.controller.accessBackward();
      this.committed=browserAddress(url);
      if(!this.focused)this.url=this.committed;
      if(this.sites){
        void this.updateSites(this.sites,this.sites.visit(this.committed));
      }
    }catch(_){this.failed=true;}
  }
  @Builder private browserOptions(){
    Menu(){
      if(!this.fullScreen){
        MenuItem({content:$r('app.string.browser_stage_companion_title')}).id('browser-stage-open').onClick(()=>this.showStage(true))
      }
      if(this.compact()){
        MenuItem({content:$r('app.string.browser_forward'),startIcon:$r('app.media.pang_symbol_arrow_forward')})
          .id('browser-forward').enabled(this.canGoForward&&!this.clearing).onClick(()=>{this.menuOpen=false;this.history(false);})
        MenuItem({content:this.loading?$r('app.string.browser_stop_loading'):$r('app.string.browser_refresh'),
          startIcon:this.loading?$r('app.media.pang_symbol_close'):$r('app.media.pang_symbol_refresh')})
          .id('browser-refresh').enabled(this.canRefresh()).onClick(()=>{this.menuOpen=false;this.refreshOrStop();})
      }
      MenuItem({content:this.desktop?$r('app.string.browser_stage_mobile_mode'):$r('app.string.browser_stage_desktop_mode'),
        startIcon:this.desktop?$r('app.media.pang_symbol_smartphone'):$r('app.media.pang_symbol_computer')})
        .id('browser-viewport-mode').enabled(!this.clearing).onClick(()=>this.toggleViewport())
      MenuItem({content:$r('app.string.browser_open_external'),startIcon:$r('app.media.pang_symbol_open_in_new')})
        .id('browser-open-external').enabled(!!this.committed&&!this.clearing).onClick(()=>{this.menuOpen=false;void this.externalPage();})
      MenuItem({content:$r('app.string.browser_close_page'),startIcon:$r('app.media.pang_symbol_remove')}).id('browser-close-menu')
        .enabled(!this.clearing).onClick(()=>this.closeCurrentPage())
      MenuItem({content:$r('app.string.browser_clear_shared_data'),startIcon:$r('app.media.pang_symbol_close')})
        .id('browser-shared-data').enabled(!this.clearing).onClick(()=>{
        this.menuOpen=false;this.confirmSharedData();
      })
    }
  }
  @Builder private icon(symbol:Resource,title:Resource,key:string,action:()=>void){
    Button({type:ButtonType.Normal}){
      Image(symbol).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
    }.width(48).height(48).padding(0).id(key).accessibilityText(title).onClick(action)
      .backgroundColor($r('app.color.eta_transparent'))
  }
  private status():ResourceStr{
    if(this.manual)return $r('app.string.browser_stage_user_controlling');
    if(this.loading)return $r('app.string.tool_browser_loading',this.progress);
    if(this.browsing)return $r('app.string.browser_stage_running');
    return browserDisplayHost(this.committed)||$r('app.string.tool_browser_use');
  }
  @Builder private indicator(){
    Stack(){
      Row(){}.width(6).height(6).borderRadius(3)
        .backgroundColor(this.browsing||this.loading?$r('app.color.pang_accent'):$r('app.color.pang_success'))
      if(this.browsing||this.loading){
        LoadingProgress().width(12).height(12).color($r('app.color.pang_accent'))
      }
    }.width(12).height(12)
  }
  @Builder private capsule(){
    Button({type:ButtonType.Capsule}){
      Row({space:8}){
        Image($r('app.media.ic_rounded_language')).width(26).height(26).fillColor($r('app.color.pang_text_secondary'))
        this.indicator()
        Text(this.status()).fontSize(12).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).constraintSize({maxWidth:160})
        Image($r('app.media.ic_rounded_chevron_right')).width(14).height(14).fillColor($r('app.color.pang_text_secondary'))
      }.constraintSize({minWidth:168,maxWidth:264}).height(44).padding({left:9,right:12})
    }.height(44).padding(0).backgroundColor($r('app.color.pang_surface_sunken'))
      .id('browser-dock-expand').accessibilityText($r('app.string.browser_stage_expand')).onClick(()=>this.expand())
      .gesture(PanGesture({direction:PanDirection.Vertical})
        .onActionStart(()=>this.beginDrag())
        .onActionUpdate((e:GestureEvent)=>{if(this.canDrag())this.dragY=dockDrag(e.offsetY);})
        .onActionEnd((e:GestureEvent)=>this.finishDrag(e.offsetY,false))
        .onActionCancel(()=>this.finishDrag(0,true)))
  }
  @Builder private dockControls(){
    Row({space:6}){
      this.indicator()
      Text(this.status()).fontSize(12).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1).id('browser-dock-status')
      Button($r('app.string.browser_stage_takeover')).fontSize(13)
        .backgroundColor($r('app.color.pang_surface_sunken')).fontColor($r('app.color.pang_text_primary'))
        .id('browser-dock-takeover').onClick(()=>this.showStage(true))
      Button({type:ButtonType.Circle}){
        Image($r('app.media.ic_rounded_chevron_right')).width(14).height(14).rotate({angle:90}).fillColor($r('app.color.pang_text_secondary'))
      }.width(44).height(44).padding(0).backgroundColor(Color.Transparent).id('browser-dock-collapse')
        .accessibilityText($r('app.string.browser_stage_collapse')).onClick(()=>this.collapse())
    }.height(44).width('100%').padding({left:6}).id('browser-dock-controls')
      .gesture(PanGesture({direction:PanDirection.Vertical})
        .onActionStart(()=>this.beginDrag())
        .onActionUpdate((e:GestureEvent)=>{if(this.canDrag())this.dragY=dockDrag(e.offsetY);})
        .onActionEnd((e:GestureEvent)=>this.finishDrag(e.offsetY,false))
        .onActionCancel(()=>this.finishDrag(0,true)))
  }
  @Builder private addressBar(){
    Row(){
      if(!this.focused){
        if(this.fullScreen&&!this.agentUsed&&!this.canGoBack){
          BrowserBarButton({symbol:$r('app.media.pang_symbol_chevron_left'),label:$r('app.string.action_back'),controlId:'browser-stage-exit',
            isEnabled:!this.clearing,action:()=>this.showStage(false)})
        }else{
          BrowserBarButton({symbol:$r('app.media.pang_symbol_chevron_left'),label:this.canGoBack?$r('app.string.browser_back'):$r('app.string.action_back'),controlId:'browser-back',
            isEnabled:!this.clearing,action:()=>this.history(true)})
        }
        if(!this.compact()){
          BrowserBarButton({symbol:$r('app.media.pang_symbol_arrow_forward'),label:$r('app.string.browser_forward'),controlId:'browser-forward',
          isEnabled:this.canGoForward&&!this.clearing,action:()=>this.history(false)})
        }
      }
      Row(){
        if(!this.compact()||this.committed.startsWith('https://')){
          Image(this.committed.startsWith('https://')&&this.url===this.committed?$r('app.media.pang_symbol_lock'):$r('app.media.pang_symbol_language'))
            .width(15).height(15).margin({right:8}).fillColor($r('app.color.pang_text_secondary'))
            .id('browser-security-icon')
        }
        TextInput({controller:this.addressController,text:this.typed.show(!this.focused&&this.committed&&this.url===this.committed?browserDisplayHost(this.committed):this.url),placeholder:$r('app.string.browser_search_or_address')})
          .layoutWeight(1).height(44).padding(0).fontSize(F.Body2).backgroundColor(Color.Transparent)
          .accessibilityText($r('app.string.browser_search_or_address')).id('browser-address').enterKeyType(EnterKeyType.Go)
          .selectAll(!!this.committed&&this.url===this.committed)
          .onChange((v:string)=>{this.url=this.typed.typed(v);this.external=false;this.failed=false;})
          .onFocus(()=>{this.focused=true;}).onBlur(()=>{this.focused=false;})
          .onSubmit(()=>this.open(this.url))
        if(!this.compact()||this.focused){
          Stack(){
            if(!this.fullScreen||this.focused){
              Button({type:ButtonType.Circle}){
                Image($r('app.media.pang_symbol_arrow_forward')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
              }.width(36).height(36).padding(0).id('browser-open').backgroundColor(Color.Transparent)
                .accessibilityText($r('app.string.action_open')).enabled(!this.clearing).onClick(()=>this.open(this.url))
            }
          }.width(44).height(44)
        }
      }.layoutWeight(1).height(44).margin({left:4,right:4}).padding({left:12,right:4}).borderRadius(20)
        .backgroundColor($r('app.color.miuix_surface_container_high'))
      if(!this.focused&&!this.compact()){
        BrowserBarButton({symbol:this.loading?$r('app.media.pang_symbol_close'):$r('app.media.pang_symbol_refresh'),label:this.loading?$r('app.string.browser_stop_loading'):$r('app.string.browser_refresh'),controlId:'browser-refresh',
          isEnabled:this.canRefresh(),action:()=>this.refreshOrStop()})
      }
      Button({type:ButtonType.Circle}){
        Image($r('app.media.pang_symbol_more_horiz')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
      }.width(40).height(40).padding(0).id('browser-options').accessibilityText($r('app.string.action_more'))
        .backgroundColor(Color.Transparent).onClick(()=>{this.menuOpen=!this.menuOpen;})
        .bindMenu(this.menuOpen,this.browserOptions,{onDisappear:()=>{this.menuOpen=false;}})
      if(!this.fullScreen){
        BrowserBarButton({symbol:$r('app.media.pang_symbol_close'),label:$r('app.string.browser_close_page'),controlId:'browser-close',
          isEnabled:!this.clearing,action:this.onClose})
      }
    }.width('100%').height(56).padding({left:8,right:8})
      .onAreaChange((_old:Area,area:Area)=>{
        const width=Number(area.width);
        if(width>0&&width!==this.measuredWidth)this.measuredWidth=width;
      })
  }
  @Builder private companionToolbar(){
    Row({space:4}){
      if(!this.focused){
        BrowserBarButton({symbol:$r('app.media.ic_rounded_chevron_left'),label:$r('app.string.browser_back'),controlId:'browser-back',
          isEnabled:this.canGoBack&&!this.clearing,action:()=>this.history(true),companion:true})
        BrowserBarButton({symbol:$r('app.media.ic_rounded_chevron_right'),label:$r('app.string.browser_forward'),controlId:'browser-forward',
          isEnabled:this.canGoForward&&!this.clearing,action:()=>this.history(false),companion:true})
      }
      Row({space:6}){
        Image(this.committed.startsWith('https://')&&this.url===this.committed?$r('app.media.ic_rounded_lock'):$r('app.media.ic_rounded_language'))
          .width(13).height(13).fillColor($r('app.color.pang_text_secondary'))
        TextInput({text:this.typed.show(!this.focused&&this.committed&&this.url===this.committed?browserDisplayHost(this.committed):this.url),
          placeholder:$r('app.string.browser_stage_companion_title')}).enterKeyType(EnterKeyType.Go)
          .layoutWeight(1).height(34).padding(0).fontSize(F.Footnote1).backgroundColor(Color.Transparent)
          .accessibilityText($r('app.string.browser_search_or_address')).id('browser-address')
          .onChange((value:string)=>{this.url=this.typed.typed(value);this.external=false;this.failed=false;})
          .onFocus(()=>{this.focused=true;}).onBlur(()=>{this.focused=false;}).onSubmit(()=>this.open(this.url))
      }.layoutWeight(1).height(34).padding({left:10,right:10}).borderRadius(17)
        .backgroundColor($r('app.color.miuix_surface_container_high'))
      if(!this.focused){
        BrowserBarButton({symbol:this.loading?$r('app.media.ic_rounded_close'):$r('app.media.ic_rounded_refresh'),label:this.loading?$r('app.string.browser_stop_loading'):$r('app.string.browser_refresh'),controlId:'browser-refresh',
          isEnabled:this.canRefresh(),action:()=>this.refreshOrStop(),companion:true})
        BrowserBarButton({symbol:this.desktop?$r('app.media.ic_rounded_computer'):$r('app.media.ic_rounded_smartphone'),label:this.desktop?$r('app.string.browser_stage_mobile_mode'):$r('app.string.browser_stage_desktop_mode'),controlId:'browser-viewport-quick',
          isEnabled:!this.clearing,action:()=>this.toggleViewport(),companion:true,highlighted:this.desktop})
      }
      BrowserBarButton({symbol:$r('app.media.ic_rounded_open_in_full'),label:$r('app.string.browser_stage_fullscreen'),controlId:'browser-fullscreen',
          isEnabled:!this.clearing,action:()=>this.showStage(true),companion:true})
      BrowserBarButton({symbol:$r('app.media.ic_rounded_close'),label:$r('app.string.browser_stage_dismiss'),controlId:'browser-close',
          isEnabled:!this.clearing,action:this.onClose,companion:true})
    }.height(44).width('100%').id('browser-companion-toolbar')
  }
  @Builder private companionFooter(){
    Row({space:8}){
      Row(){}.width(7).height(7).borderRadius(4)
        .backgroundColor(this.browsing||this.loading?$r('app.color.pang_accent'):$r('app.color.pang_success'))
      Text(this.status()).fontSize(12).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1).id('browser-companion-status')
      Button(this.manual?$r('app.string.browser_stage_resume_ai'):$r('app.string.browser_stage_takeover'))
        .fontSize(13).backgroundColor(this.manual?$r('app.color.pang_primary_button'):$r('app.color.pang_surface_raised'))
        .fontColor(this.manual?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary'))
        .id('browser-companion-control').onClick(()=>this.toggleControl())
    }.width('100%').padding({left:12,right:12,top:8,bottom:8}).borderRadius(14)
      .backgroundColor($r('app.color.miuix_surface_container_high')).margin({top:8})
  }
  @Builder private page(){
    Column(){
      if(this.companion()){this.companionToolbar()}else if(!this.fullScreen){this.addressBar()}
      // The status and shortcuts share one row. A new page or an invalid
      // address must not resize the Web viewport or move the composer.
      Stack({alignContent:Alignment.Start}){
        Text(this.shortcutsUnavailable?$r('app.string.pang_browser_sites_unavailable'):$r('app.string.pang_browser_sites_hint')).fontSize(12).fontColor($r('app.color.pang_text_secondary'))
          .visibility(!this.failed&&!this.loading&&(!this.siteCount||this.shortcutsUnavailable)?Visibility.Visible:Visibility.Hidden)
        if(this.failed){
          Text(this.external?$r('app.string.pang_browser_external_blocked'):$r('app.string.browser_user_action_failed')).fontSize(12).fontColor($r('app.color.miuix_error')).id(this.fullScreen?'':'browser-error')
        }else if(this.loading){
          Text($r('app.string.tool_browser_loading',this.progress)).fontSize(12).fontColor($r('app.color.pang_text_secondary'))
        }else if(this.siteCount&&!this.shortcutsUnavailable){
          Row(){
            List({space:6}){
              LazyForEach(this.tabs,(tab:string)=>{
                ListItem(){
                  Button(tab.slice(8)).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
                    .constraintSize({minHeight:48,minWidth:48,maxWidth:240}).fontSize(12).accessibilityText(tab).onClick(()=>this.open(tab))
                }
              },(tab:string)=>tab)
            }.listDirection(Axis.Horizontal).height(48).layoutWeight(1)
            this.icon($r('app.media.ic_rounded_delete_outline'),$r('app.string.pang_browser_clear_sites'),'browser-clear-sites',()=>this.confirmClear())
          }.width('100%')
        }
        if(this.companion()){
          Row(){Blank()
            BrowserBarButton({symbol:$r('app.media.ic_rounded_arrow_forward'),label:$r('app.string.action_open'),controlId:'browser-open',
          isEnabled:!this.clearing,action:()=>this.open(this.url)})
          }.width('100%').hitTestBehavior(HitTestMode.Transparent)
        }
      }.width('100%').constraintSize({minHeight:48}).padding({left:8,right:8})
        .visibility(this.fullScreen?Visibility.None:Visibility.Visible)
      Stack(){
      Web({src:'about:blank',controller:this.host.controller}).javaScriptAccess(true).fileAccess(false)
        .domStorageAccess(true).mixedMode(MixedMode.None)
        .width(this.desktop?this.viewport.width:'100%').height(this.desktop?this.viewport.height:'100%')
        .scale({x:this.desktop?this.viewport.scale:1,y:this.desktop?this.viewport.scale:1})
        .onAppear(()=>{this.host.attached=true;}).onDisAppear(()=>{this.host.attached=false;this.cancelPageDialog();this.host.invalidate();})
        .onAreaChange((_previous:Area,current:Area)=>{
          this.host.setViewport(this.getUIContext().vp2px(Number(current.width)),this.getUIContext().vp2px(Number(current.height)));
        })
        .onConfirm((event)=>event?this.confirmPage(event):false)
        .onPageBegin((event)=>{
          this.cancelPageDialog();
          if(this.host.frameReady()){
            this.pageUrl=event?.url||'';
            this.navigation.begin(this.pageUrl);
            this.committed='';
            this.external=false;
            if(event?.url&&event.url!=='about:blank')this.failed=false;
            this.progress=this.navigation.progress;
            this.loading=true;this.host.invalidate();
          }
        })
        .onProgressChange((event)=>{
          if(!this.host.frameReady()||!this.navigation.loading||!event)return;
          this.navigation.progressChanged(event.newProgress);
          this.progress=this.navigation.progress;
        })
        .onErrorReceive((event)=>this.loadFailed(event?.request))
        .onHttpErrorReceive((event)=>this.loadFailed(event?.request))
        .onPageEnd((event)=>{this.loaded(event?.url||'');})
        .onTouch((event:TouchEvent)=>{
          if(event.type===TouchType.Down)this.host.receipts.protect();
          if(event.type===TouchType.Down&&this.companion()&&!this.manual)this.setManual(true);
          this.host.invalidate();
        })
        // The SDK 26 Previewer has no onLoadIntercept method. Keep the URL
        // callback on every runtime and enforce one policy for both data shapes.
        .onUrlLoadIntercept((event)=>{
          const data=event?.data;
          let url='';
          try{url=typeof data==='string'?data:data?.getRequestUrl()||'';}catch(_){this.failed=true;return true;}
          if(browserNavigationAllowed(url))return false;
          this.external=isExternalAppScheme(url);
          this.failed=true;
          return true;
        })
        if(!this.committed&&!this.loading&&!this.agentUsed&&!this.focused){
          Scroll(){
            Column({space:this.shortPage?4:12}){
              if(!this.shortPage&&(this.fullScreen||this.inline()&&this.compact())){
                Button({type:ButtonType.Circle}){
                  Image($r('app.media.pang_symbol_language')).width(22).height(22).fillColor($r('app.color.pang_text_secondary'))
                }.width(32).height(32).padding(0).backgroundColor(Color.Transparent).id('browser-open')
                  .accessibilityText($r('app.string.action_open')).enabled(!this.clearing).onClick(()=>this.open(this.url))
              }
              Text($r('app.string.browser_stage_companion_title')).fontSize(this.fullScreen?T.Headline:F.Body1)
                .lineHeight(this.fullScreen?T.HeadlineLineHeight+'fp':0).fontWeight(this.fullScreen?600:FontWeight.Medium)
                .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center)
              Text(this.failed?$r('app.string.browser_user_action_failed'):$r('app.string.browser_search_or_address'))
                .fontSize(this.fullScreen?T.Body:F.Body2).lineHeight(this.fullScreen?T.BodyLineHeight+'fp':0)
                .fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
                .id(this.fullScreen&&this.failed?'browser-error':'browser-address-hint')
            }.width('100%').padding(this.shortPage?8:24)
              // Center the visible glyphs in the normal stage. Do not move
              // the first line of a scrollable short window above its inset.
              .offset({y:this.fullScreen&&!this.shortPage?-2:0})
          }.width('100%').height('100%').align(Alignment.Center).scrollBar(BarState.Auto)
            .backgroundColor($r('app.color.pang_canvas')).id('browser-empty')
        }
        if(this.canvasVisible&&this.browsing&&!this.manual){
          BrowserActivityOutline()
        }
        if(this.fullScreen&&this.failed&&(this.committed||this.agentUsed||this.focused)){
          Text(this.external?$r('app.string.pang_browser_external_blocked'):$r('app.string.browser_user_action_failed'))
            .fontSize(14).fontColor($r('app.color.miuix_error')).id('browser-error').padding(12)
            .backgroundColor($r('app.color.pang_surface_raised')).alignSelf(ItemAlign.Start)
        }
        if(this.fullScreen&&this.agentUsed){
          Column(){
            Blank()
            Button($r('app.string.browser_stage_resume_ai')).constraintSize({minHeight:44})
              .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button'))
              .id('browser-stage-exit').onClick(()=>this.showStage(false))
          }.width('100%').height('100%').alignItems(HorizontalAlign.End).padding(14).hitTestBehavior(HitTestMode.Transparent)
        }
      }.layoutWeight(1).width('100%').borderRadius(this.companion()?18:0).clip(true)
        .border({width:this.companion()?0.75:0,color:this.manual?$r('app.color.pang_accent'):$r('app.color.pang_outline')})
        .onAreaChange((_old:Area,area:Area)=>{
          const width=Number(area.width),height=Number(area.height);
          if(width>0&&height>0){
            this.viewport=desktopViewport(width,height);
            const ui=this.getUIContext();
            this.shortPage=shortBrowserPage(height,ui.fp2px(1)/ui.vp2px(1));
          }
        }).onVisibleAreaChange([0],(visible:boolean,ratio:number)=>{this.canvasVisible=visible&&ratio>0;})
      if(this.fullScreen){this.addressBar()}else if(this.inline()){this.dockControls()}else if(this.companion()){this.companionFooter()}
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
      .visibility(this.mode==='expanded'?Visibility.Visible:Visibility.None)
  }
  build(){
    Stack(){
      this.page()
      if(this.mode==='capsule'){this.capsule()}
    }.width('100%').height('100%').padding({top:this.companion()?8:this.inline()?6:0,bottom:this.companion()?12:this.inline()?6:0,
        left:this.companion()?12:this.inline()?6:0,right:this.companion()?12:this.inline()?6:0})
      .border({width:{left:this.companion()?1:0},color:$r('app.color.pang_outline')})
      .backgroundColor(this.inline()&&this.mode==='expanded'?$r('app.color.pang_surface_raised'):$r('app.color.eta_transparent'))
      .borderRadius(this.inline()?24:0).clip(true)
      .translate({y:this.dragY}).scale({x:1-this.stretch()*.6,y:1-this.stretch()*.35})
      .margin({left:0,right:0})
  }
}
