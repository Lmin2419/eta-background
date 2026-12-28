// Embedded ArkWeb counterpart of the PANG browser. Only site origins are saved.
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { BrowserNavigation,BrowserPageConfirmation } from '../core/eta/browser/browserPanelState';
import { BrowserHost } from '../platform/BrowserHost';
import { browserAddress,browserNavigationAllowed,isExternalAppScheme } from '../core/pang/tools/chatBrowser';
import { BrowserSites } from '../core/pang/tools/browserSites';
import { EtaListDataSource } from '../ui/eta/components/EtaListDataSource';
import { TypedText } from '../core/eta/typedText';

import { EtaDialogContent,MiuixDialogActions } from '../ui/eta/components/EtaDialogs';
import { MiuixFontSizes as F } from '../core/eta/tokens';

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

@Component
export struct BrowserPanel {
  chatId:string='';
  onClose:()=>void=()=>{};
  @State private siteCount:number=0;
  private tabs:EtaListDataSource<string>=new EtaListDataSource<string>();
  private sites:BrowserSites|undefined;
  @State private url:string='';
  @State private failed:boolean=false;
  @State private external:boolean=false;
  @State private shortcutsUnavailable:boolean=false;
  @State private loading:boolean=false;
  @State private progress:number=0;
  @State private canGoBack:boolean=false;
  private typed:TypedText=new TypedText();
  private host:BrowserHost=new BrowserHost();
  private navigation:BrowserNavigation=new BrowserNavigation();
  private confirmation=new BrowserPageConfirmation();
  private pageDialog?:CustomDialogController;
  private cancelPageDialog():void{
    const dialog=this.pageDialog;
    this.pageDialog=undefined;
    try{this.confirmation.dismiss();}catch(_){this.failed=true;}
    try{dialog?.close();}catch(_){this.failed=true;}
  }
  private confirmPage(event:OnConfirmEvent):boolean{
    const url=event.url;
    const owner=this.chatId;
    try{
      const request=this.confirmation.ask(url,event.message,():boolean=>this.host.ready()&&this.host.owner===owner&&
        this.chatId===owner&&browserNavigationAllowed(url)&&this.host.controller.getUrl()===url,
        (accepted:boolean):void=>{if(accepted)event.result.handleConfirm();else event.result.handleCancel();});
      if(!request)return true;
      const answer=(accepted:boolean):void=>{
        if(this.confirmation.pending!==request)return;
        this.pageDialog=undefined;
        try{this.confirmation.resolveFromUser(request,accepted);}catch(_){this.failed=true;}
      };
      this.pageDialog=new CustomDialogController({
        builder:BrowserConfirmationDialog({origin:request.origin,message:request.message,answer:answer}),
        cancel:()=>answer(false),onDidDisappear:()=>answer(false),customStyle:true,closeAnimation:{duration:0}
      });
      this.pageDialog.open();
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
  private confirmClear():void{
    const sites=this.sites;
    if(!sites)return;
    this.getUIContext().showAlertDialog({
      title:$r('app.string.pang_browser_clear_sites'),
      message:$r('app.string.pang_browser_clear_sites_hint'),
      primaryButton:{value:$r('app.string.action_cancel'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}},
      secondaryButton:{value:$r('app.string.action_delete'),fontColor:$r('app.color.miuix_error'),action:()=>{
        if(this.sites!==sites||!this.host.ready())return;
        try{sites.clear();this.displaySites([]);this.shortcutsUnavailable=false;}catch(_){this.shortcutsUnavailable=true;}
      }}
    });
  }
  aboutToAppear():void{
    this.host.activate(this.chatId,()=>this.cancelPageDialog());
    try{
      const store=preferences.getPreferencesSync(this.getUIContext().getHostContext() as common.UIAbilityContext,{name:'pang_browser'});
      this.sites=new BrowserSites(this.chatId,{
        read:(key:string):string=>String(store.getSync(key,'')),
        write:(key:string,value:string):void=>{store.putSync(key,value);store.flushSync();},
        remove:(key:string):void=>{store.deleteSync(key);store.flushSync();}
      });
      this.displaySites(this.sites.all());
    }catch(_){this.displaySites([]);this.shortcutsUnavailable=true;}
  }
  aboutToDisappear():void{
    this.host.release(this.chatId);
    this.sites=undefined;
  }
  private open(text:string):void{
    this.cancelPageDialog();
    this.external=false;
    try{
      this.url=browserAddress(text);
      this.failed=false;
      this.host.invalidate();
      this.host.controller.loadUrl(this.url);
    }catch(_){this.external=isExternalAppScheme(text);this.failed=true;}
  }
  private refreshOrStop():void{
    this.cancelPageDialog();
    if(!this.host.ready())return;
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
    if(!request||!this.host.ready())return;
    try{
      if(!this.navigation.fail(request.getRequestUrl(),request.isMainFrame()))return;
      this.cancelPageDialog();
    }catch(_){return;}
    this.host.invalidate();
    this.loading=false;
    this.failed=true;
  }
  private loaded(url:string):void{
    if(!this.host.ready()||!url)return;
    try{
      if(!this.navigation.end(url,this.host.controller.getUrl()))return;
      this.loading=false;
      if(url==='about:blank'){this.canGoBack=false;return;}
      this.canGoBack=this.host.controller.accessBackward();
      this.url=browserAddress(url);
      if(this.sites){
        try{this.displaySites(this.sites.visit(this.url));this.shortcutsUnavailable=false;}
        catch(_){this.shortcutsUnavailable=true;}
      }
    }catch(_){this.failed=true;}
  }
  @Builder private icon(symbol:Resource,title:Resource,key:string,action:()=>void){
    Button({type:ButtonType.Normal}){
      Image(symbol).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
    }.width(48).height(48).padding(0).id(key).accessibilityText(title).onClick(action)
      .backgroundColor($r('app.color.eta_transparent'))
  }
  build(){
    Column(){
      Row(){
        this.icon($r('app.media.ic_rounded_arrow_back'),this.canGoBack?$r('app.string.browser_back'):$r('app.string.action_back'),'browser-back',()=>{
          this.cancelPageDialog();
          this.host.invalidate();
          if(!this.canGoBack){this.onClose();return;}
          try{
            if(this.host.controller.accessBackward())this.host.controller.backward();
            else this.onClose();
          }catch(_){this.failed=true;}
        })
        TextInput({text:this.typed.show(this.url),placeholder:$r('app.string.browser_search_or_address')})
          .layoutWeight(1).constraintSize({minHeight:48}).padding({left:8,right:8})
          .accessibilityText($r('app.string.browser_search_or_address')).id('browser-address').onChange((v:string)=>{this.url=this.typed.typed(v);this.external=false;this.failed=false;})
          .onSubmit(()=>this.open(this.url))
        Button($r('app.string.action_open')).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button')).constraintSize({minHeight:48,minWidth:48}).id('browser-open').onClick(()=>this.open(this.url))
        this.icon(this.loading?$r('app.media.ic_rounded_close'):$r('app.media.ic_rounded_refresh'),
          this.loading?$r('app.string.browser_stop_loading'):$r('app.string.browser_refresh'),
          'browser-refresh',()=>this.refreshOrStop())
        this.icon($r('app.media.ic_rounded_close'),$r('app.string.browser_close_page'),'browser-close',this.onClose)
      }.width('100%')
      // The status and shortcuts share one row. A new page or an invalid
      // address must not resize the Web viewport or move the composer.
      Stack({alignContent:Alignment.Start}){
        Text(this.shortcutsUnavailable?$r('app.string.pang_browser_sites_unavailable'):$r('app.string.pang_browser_sites_hint')).fontSize(12).fontColor($r('app.color.pang_text_secondary'))
          .visibility(!this.failed&&!this.loading&&(!this.siteCount||this.shortcutsUnavailable)?Visibility.Visible:Visibility.Hidden)
        if(this.failed){
          Text(this.external?$r('app.string.pang_browser_external_blocked'):$r('app.string.browser_user_action_failed')).fontSize(12).fontColor($r('app.color.miuix_error')).id('browser-error')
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
      }.width('100%').constraintSize({minHeight:48}).padding({left:8,right:8})
      Web({src:'about:blank',controller:this.host.controller}).javaScriptAccess(true).fileAccess(false)
        .domStorageAccess(true).mixedMode(MixedMode.None).layoutWeight(1).width('100%')
        .onAppear(()=>{this.host.attached=true;}).onDisAppear(()=>{this.host.attached=false;this.cancelPageDialog();this.host.invalidate();})
        .onAreaChange((_previous:Area,current:Area)=>{
          this.host.setViewport(this.getUIContext().vp2px(Number(current.width)),this.getUIContext().vp2px(Number(current.height)));
        })
        .onConfirm((event)=>event?this.confirmPage(event):false)
        .onPageBegin((event)=>{
          this.cancelPageDialog();
          if(this.host.ready()){
            this.navigation.begin(event?.url||'');
            this.external=false;
            if(event?.url&&event.url!=='about:blank')this.failed=false;
            this.progress=this.navigation.progress;
            this.loading=true;this.host.invalidate();
          }
        })
        .onProgressChange((event)=>{
          if(!this.host.ready()||!this.navigation.loading||!event)return;
          this.navigation.progressChanged(event.newProgress);
          this.progress=this.navigation.progress;
        })
        .onErrorReceive((event)=>this.loadFailed(event?.request))
        .onHttpErrorReceive((event)=>this.loadFailed(event?.request))
        .onPageEnd((event)=>{this.loaded(event?.url||'');})
        .onTouch(()=>this.host.invalidate())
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
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
  }
}
