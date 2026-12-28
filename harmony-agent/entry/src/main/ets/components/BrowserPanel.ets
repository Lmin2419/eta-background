// Embedded ArkWeb counterpart of the PANG browser. Only site origins are saved.
import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { BrowserNavigation } from '../core/eta/browser/browserPanelState';
import { BrowserHost } from '../platform/BrowserHost';
import { browserAddress,browserNavigationAllowed,rememberSite } from '../core/pang/tools/chatBrowser';
import { TypedText } from '../core/eta/typedText';

@Component
export struct BrowserPanel {
  chatId:string='';
  onClose:()=>void=()=>{};
  @State private tabs:string[]=[];
  @State private url:string='';
  @State private failed:boolean=false;
  @State private loading:boolean=false;
  private typed:TypedText=new TypedText();
  private host:BrowserHost=new BrowserHost();
  private navigation:BrowserNavigation=new BrowserNavigation();
  private store:preferences.Preferences|undefined;
  aboutToAppear():void{
    this.host.activate(this.chatId);
    try{
      this.store=preferences.getPreferencesSync(this.getUIContext().getHostContext() as common.UIAbilityContext,{name:'pang_browser'});
      const sites=JSON.parse(String(this.store.getSync('origins','[]'))) as string[];
      for(const site of sites)this.tabs=rememberSite(this.tabs,site);
    }catch(_){this.tabs=[];}
  }
  aboutToDisappear():void{
    this.host.release(this.chatId);
  }
  private open(text:string):void{
    try{
      this.url=browserAddress(text);
      this.failed=false;
      this.host.invalidate();
      this.host.controller.loadUrl(this.url);
    }catch(_){this.failed=true;}
  }
  private loaded(url:string):void{
    if(!this.host.ready()||!url)return;
    try{
      if(!this.navigation.end(url,this.host.controller.getUrl()))return;
      this.loading=false;
      if(url==='about:blank')return;
      this.url=browserAddress(url);
      this.tabs=rememberSite(this.tabs,url);
      this.store?.putSync('origins',JSON.stringify(this.tabs));
      this.store?.flushSync();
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
        this.icon($r('app.media.ic_rounded_arrow_back'),$r('app.string.browser_back'),'browser-back',()=>{
          this.host.invalidate();if(this.host.controller.accessBackward())this.host.controller.backward();
        })
        TextInput({text:this.typed.show(this.url),placeholder:$r('app.string.browser_search_or_address')})
          .layoutWeight(1).id('browser-address').onChange((v:string)=>{this.url=this.typed.typed(v);})
          .onSubmit(()=>this.open(this.url))
        Button($r('app.string.action_open')).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button')).constraintSize({minHeight:48,minWidth:48}).id('browser-open').onClick(()=>this.open(this.url))
        this.icon($r('app.media.ic_rounded_refresh'),$r('app.string.browser_refresh'),'browser-refresh',()=>{
          this.host.invalidate();this.host.controller.refresh();
        })
        this.icon($r('app.media.ic_rounded_close'),$r('app.string.browser_close_page'),'browser-close',this.onClose)
      }.width('100%')
      if(this.tabs.length){
        Scroll(){Row({space:6}){
          ForEach(this.tabs,(tab:string)=>{
            Button(tab.replace(/^https?:\/\//i,'')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48,maxWidth:240}).fontSize(12).accessibilityText(tab).onClick(()=>this.open(tab))
          },(tab:string)=>tab)
        }}.scrollable(ScrollDirection.Horizontal).width('100%')
      }
      if(this.failed){Text($r('app.string.browser_user_action_failed')).fontColor($r('app.color.miuix_error')).id('browser-error')}
      if(this.loading){Text($r('app.string.tool_browser_loading')).fontColor($r('app.color.pang_text_secondary'))}
      Web({src:'about:blank',controller:this.host.controller}).javaScriptAccess(true).fileAccess(false)
        .domStorageAccess(true).mixedMode(MixedMode.None).layoutWeight(1).width('100%')
        .onAppear(()=>{this.host.attached=true;}).onDisAppear(()=>{this.host.attached=false;this.host.invalidate();})
        .onAreaChange((_previous:Area,current:Area)=>{
          this.host.setViewport(this.getUIContext().vp2px(Number(current.width)),this.getUIContext().vp2px(Number(current.height)));
        })
        .onPageBegin((event)=>{
          if(this.host.ready()){
            this.navigation.begin(event?.url||'');
            this.loading=true;this.host.invalidate();
          }
        })
        .onPageEnd((event)=>{this.loaded(event?.url||'');})
        .onTouch(()=>this.host.invalidate())
        // The SDK 26 Previewer has no onLoadIntercept method. Keep the URL
        // callback on every runtime and enforce one policy for both data shapes.
        .onUrlLoadIntercept((event)=>{
          const data=event?.data;
          let url='';
          try{url=typeof data==='string'?data:data?.getRequestUrl()||'';}catch(_){this.failed=true;return true;}
          if(browserNavigationAllowed(url))return false;
          this.failed=true;
          return true;
        })
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
  }
}
