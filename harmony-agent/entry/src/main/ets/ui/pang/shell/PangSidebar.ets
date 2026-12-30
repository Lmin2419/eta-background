// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/hub/PangDrawer.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {homeTextLength,homeSpacing,sidebarLineHeight} from '../../../core/pang/shell/homeType50';
import { ConversationDrawerGroup, ConversationSummaryUi } from '../../../core/eta/conversationDrawer';
import { projectPangSidebar, PangSidebarProjection } from '../../../core/pang/chat/conversationPane';
import { PangSpacing as G, PangTypography as T, PangShapes as SH } from '../../../core/eta/pangTokens';
import { EtaFontFamilies } from '../../../platform/EtaFonts';
import { homeTouchHeight } from '../../../core/pang/shell/compactWindow49';
import { TypedText } from '../../../core/eta/typedText';
import { renderKey } from '../../../core/eta/renderKey';
import { FoundationController } from '../../../core/foundation/controller';
import { BarDestination,BarTab,decodeBar,encodeBar,pinBar,sidebarDestinations,DEFAULT_BAR } from '../../../core/pang/shell/hubBar';
import { barIcon,barName } from './HubBarEditor';
import { settingText } from './SettingText';

class PinGesture implements GestureModifier {
  private action:(()=>void)|undefined;
  constructor(action:(()=>void)|undefined){this.action=action;}
  applyGesture(event:UIGestureEvent):void{
    event.removeGestureByTag('pin-to-navigation');
    if(this.action)event.addGesture(new LongPressGestureHandler().tag('pin-to-navigation').onAction(()=>{this.action?.();}));
  }
}
@Builder
function EmptySidebarRow(_item:ConversationSummaryUi){}
@Component
export struct PangSidebar {
  @StorageProp('pangWindowUnitRatio51') private unitRatio:number=1;
  private touch(normal:number=48):number{return homeTouchHeight(this.unitRatio,normal);}
  @Prop @Watch('refresh') groups:ConversationDrawerGroup[]=[];
  @Require @BuilderParam rowContent:(item:ConversationSummaryUi)=>void=EmptySidebarRow;
  controller:FoundationController|undefined=undefined;
  @Prop configured:string=DEFAULT_BAR;
  @State private pinning:boolean=false;
  @Prop query:string='';
  onFilter:((text:string)=>void)|undefined=undefined;
  private typed:TypedText=new TypedText();
  onClose:()=>void=()=>{};
  onOpenHistory:()=>void=()=>{};
  onOpenSearch:()=>void=()=>{};
  onOpenSettings:()=>void=()=>{};
  onNew:()=>void=()=>{};
  onOpenGallery:(()=>void)|undefined=undefined;
  @State private projection:PangSidebarProjection={pinned:[],recent:[],archiveCount:0};
  @State private sideScale:number=1;
  private readScale():void{
    const ui=this.getUIContext();
    const scale=ui.px2vp(ui.fp2px(1));
    if(Number.isFinite(scale)&&scale>0&&scale!==this.sideScale)this.sideScale=scale;
  }
  private typeSize(size:number):string{return homeTextLength(size,size,this.sideScale);}
  private sideLine():string{return sidebarLineHeight(this.sideScale);}
  aboutToAppear():void{this.readScale();this.refresh();}
  private refresh():void{this.projection=projectPangSidebar(this.groups);}
  @Builder private circle(icon:Resource,label:Resource,id:string,action:()=>void,primary:boolean=false){
    Button({type:ButtonType.Normal}){
      Stack(){Image(icon).width(primary?G.Xl:22).height(primary?G.Xl:22).fillColor(primary?$r('app.color.pang_on_primary_button'):$r('app.color.pang_text_primary'))}
        .width(G.Huge).height(G.Huge).borderRadius(G.Huge/2).backgroundColor(primary?$r('app.color.pang_primary_button'):$r('app.color.pang_surface_sunken'))
    }.width(this.touch()).height(this.touch()).padding(0).backgroundColor($r('app.color.eta_transparent')).id(id)
      .accessibilityText(label).onClick(action)
  }
  @Builder private heading(title:Resource){Text(title).fontSize(this.typeSize(T.Footnote)).fontColor($r('app.color.pang_text_secondary')).width('100%')
    .constraintSize({minHeight:36}).padding({left:G.Sm,top:G.Xs})}
  @Builder private recentHeading(){
    Row(){
      Text($r('app.string.history_recent')).fontSize(this.typeSize(T.Footnote)).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
      Button({type:ButtonType.Normal}){
        Row(){
          Text($r('app.string.sidebar_view_all')).fontSize(this.typeSize(T.Footnote)).fontColor($r('app.color.pang_text_secondary'))
          Image($r('app.media.ic_rounded_chevron_right')).width(G.Lg).height(G.Lg).fillColor($r('app.color.pang_text_secondary'))
        }
      }.constraintSize({minHeight:this.touch(44)}).padding({left:G.Sm,right:G.Xs}).backgroundColor($r('app.color.eta_transparent'))
        .id('pang-sidebar-view-all').accessibilityText($r('app.string.theme_all_conversations')).onClick(this.onOpenHistory)
    }.width('100%').constraintSize({minHeight:36}).padding({left:G.Sm,top:G.Xs})
  }
  @Builder private historyLink(){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Image($r('app.media.pang_symbol_history')).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_primary'))
        Text($r('app.string.sidebar_view_all')).fontSize(this.typeSize(T.Body)).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        Image($r('app.media.ic_rounded_chevron_right')).width(G.Lg).height(G.Lg).fillColor($r('app.color.pang_text_secondary'))
      }.width('100%')
    }.width('100%').constraintSize({minHeight:this.touch(45)}).padding({left:G.Md,right:G.Md,top:10,bottom:10}).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-sidebar-view-all').accessibilityText($r('app.string.theme_all_conversations')).onClick(this.onOpenHistory)
  }
  private available():BarDestination[]{
    const c=this.controller;
    if(!c)return [];
    return sidebarDestinations(this.configured).filter((key:BarDestination):boolean=>{
      if(key==='Images')return !!c.ports.images;
      if(key==='Scheduled')return !!c.ports.scheduled;
      if(key==='Characters')return !!c.ports.localRoles;
      if(key==='Memory')return !!c.memory;
      if(key==='Skills')return !!c.ports.activeSkills;
      return true;
    });
  }
  private async pin(key:BarDestination):Promise<void>{
    const c=this.controller;
    if(!c?.ports.appearance||this.pinning)return;
    this.pinning=true;
    const encoded=encodeBar(pinBar(decodeBar(this.configured),key));
    let saved=false;
    try{
      if(encoded!==this.configured)await c.updateAppearance({barSlots:encoded});
      saved=(c.ports.appearance.snapshot().barSlots??DEFAULT_BAR)===encoded;
    }catch(_){c.log('chat','bar preference save failed');}
    finally{this.pinning=false;}
    try{
      const name=settingText(this.getUIContext(),'hub_tab_'+key.toLowerCase());
      this.getUIContext().getPromptAction().showToast({message:saved?$r('app.string.sidebar_pinned_to_bar',name):$r('app.string.page_save_failed_40525a')});
    }catch(_){c.log('chat','bar preference toast unavailable');}
  }
  private go(key:BarDestination):void{
    const c=this.controller;
    if(!c||this.pinning)return;
    c.drawer(false);
    switch(key){
      case 'Projects':c.navigateHub('projects');break;
      case 'Desktop':c.openLinePage('DesktopSessions');break;
      case 'Tasks':c.navigateHub('tasks');break;
      case 'Images':c.openLinePage('ImageGenGallery');break;
      case 'Scheduled':c.openLinePage('ScheduledTasks');break;
      case 'Skills':c.openLinePage('Skills');break;
      case 'Memory':c.openMemory();break;
      case 'Characters':c.openLinePage('Characters');break;
    }
  }
  private icon(key:BarDestination):Resource{
    if(key==='Characters')return $r('app.media.ic_rounded_contacts');
    if(key==='Memory')return $r('app.media.pang_symbol_neurology_filled');
    if(key==='Skills')return $r('app.media.pang_symbol_menu_book');
    return barIcon(key.toLowerCase() as BarTab);
  }
  @Builder private more(id:string,label:Resource,icon:Resource,action:()=>void,pin?:()=>void){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Image(icon).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')
        Text(label).fontSize(this.typeSize(T.Body)).lineHeight(this.sideLine()).translate({y:-1.5*homeSpacing(this.sideScale)}).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      }.width('100%')
    }.width('100%').constraintSize({minHeight:this.touch(45)})
      .padding({left:G.Md,right:G.Md,top:9-4*homeSpacing(this.sideScale),bottom:11+4*homeSpacing(this.sideScale)}).borderRadius(SH.Xl).backgroundColor($r('app.color.eta_transparent'))
      .id('sidebar-more-'+id).accessibilityText(label).accessibilityDescription(pin?settingText(this.getUIContext(),'sidebar_pin_to_bar'):'')
      .onClick(action).gestureModifier(new PinGesture(pin))
  }
  @Builder private destination(key:BarDestination){
    this.more(key,barName(key.toLowerCase() as BarTab),this.icon(key),()=>this.go(key),
      this.controller?.ports.appearance?()=>{void this.pin(key);}:undefined)
  }
  @Builder private galleryLink(){
    Button({type:ButtonType.Normal}){
      Row({space:G.Md}){
        Image($r('app.media.pang_symbol_image')).width(G.Xl).height(G.Xl).fillColor($r('app.color.pang_text_primary'))
        Text($r('app.string.library39_title')).id('pang-hub-tab-gallery').fontSize(this.typeSize(T.Body)).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
      }.width('100%')
    }.width('100%').constraintSize({minHeight:this.touch(45)}).padding({left:G.Md,right:G.Md,top:10,bottom:10}).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-sidebar-gallery').accessibilityText($r('app.string.library39_title')).onClick(()=>this.onOpenGallery?.())
  }
  @Builder private footer(){
    Row({space:G.Xs}){
      this.circle($r('app.media.pang_symbol_settings'),$r('app.string.route_settings'),'eta-settings-open',this.onOpenSettings)
      Row(){
        Button({type:ButtonType.Normal}){
          Image($r('app.media.pang_symbol_search')).width(18).height(18).fillColor($r('app.color.pang_text_secondary'))
        }.width(this.touch(40)).height(this.touch(44)).padding({left:6}).backgroundColor($r('app.color.eta_transparent'))
          .id('pang-sidebar-search').accessibilityText($r('app.string.hub_settings_search')).onClick(this.onOpenSearch)
        if(this.onFilter){
          TextInput({text:this.typed.show(this.query),placeholder:$r('app.string.hub_settings_search')})
            .id('eta-conversation-search').padding(0).fontSize(this.typeSize(T.Body)).placeholderFont({size:this.typeSize(T.Body)}).placeholderColor($r('app.color.pang_text_secondary')).fontColor($r('app.color.pang_text_primary'))
            .height(this.touch(44)).enterKeyType(EnterKeyType.Search).backgroundColor($r('app.color.eta_transparent')).layoutWeight(1)
            .onChange((value:string)=>this.onFilter?.(this.typed.typed(value)))
            .onSubmit(()=>{this.onOpenSearch();})
        }else{
          Text($r('app.string.hub_settings_search')).fontSize(this.typeSize(T.Body)).fontColor($r('app.color.pang_text_secondary'))
            .layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).onClick(this.onOpenSearch)
        }
      }.layoutWeight(1).constraintSize({minHeight:this.touch(44)}).borderRadius(22)
        .backgroundColor($r('app.color.pang_surface_sunken')).clip(true)
      this.circle($r('app.media.pang_symbol_edit_square'),$r('app.string.eta_new_session'),'pang-sidebar-new',this.onNew,true)
    }.width('100%').padding(G.Sm)
  }
  build(){
    Column(){
      Row(){
        Text('PANG').fontSize(this.typeSize(T.BrandTitle)).lineHeight(homeTextLength(T.BrandTitleLineHeight,T.BrandTitle,this.sideScale)).onAreaChange(()=>this.readScale()).padding({top:2}).fontFamily(EtaFontFamilies.BrandMedium).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        this.circle($r('app.media.pang_symbol_chevron_left'),$r('app.string.sidebar_close'),'pang-sidebar-close',this.onClose)
      }.width('100%').padding({left:G.Xl,right:G.Sm,top:G.Sm+4.5*homeSpacing(this.sideScale),bottom:G.Xs+homeSpacing(this.sideScale)})
      Column(){
      List({space:0}){
        if(this.projection.pinned.length>0){
          ListItem(){this.heading($r('app.string.sidebar_pinned'))}
          ForEach(this.projection.pinned,(item:ConversationSummaryUi)=>{ListItem(){this.rowContent(item)}},(item:ConversationSummaryUi)=>renderKey(item.id,item))
        }
        if(this.projection.recent.length===0){ListItem(){this.historyLink()}}
        else{ListItem(){this.recentHeading()}}
        ForEach(this.projection.recent,(item:ConversationSummaryUi)=>{ListItem(){this.rowContent(item)}},(item:ConversationSummaryUi)=>renderKey(item.id,item))
        if(this.onOpenGallery){
          ListItem(){this.heading($r('app.string.sidebar_more'))}
          ForEach(this.available(),(key:BarDestination)=>{
            ListItem(){this.destination(key)}
            if(key==='Images'){ListItem(){this.galleryLink()}}
          },(key:BarDestination)=>key)
          if(!this.controller?.ports.images){ListItem(){this.galleryLink()}}
          if(this.controller){
            ListItem(){this.more('browser',$r('app.string.pang49_sidebar_browser'),$r('app.media.ic_rounded_language'),()=>{
              this.controller?.drawer(false);this.controller?.toggleBrowser();
            })}
            if(this.controller.mcp){
              ListItem(){this.more('mcp',$r('app.string.hub_me_mcp'),$r('app.media.ic_rounded_hub'),()=>{
                this.controller?.drawer(false);this.controller?.openMcp();
              })}
            }
            ListItem(){this.more('models',$r('app.string.hub_me_models'),$r('app.media.pang_symbol_memory'),()=>{
              this.controller?.drawer(false);this.controller?.navigate('providers');
            })}
          }
        }
      }.width('100%').layoutWeight(1).padding({left:G.Md,right:G.Md,top:G.Xs,bottom:G.Xs}).scrollBar(BarState.Off).id('pang-sidebar-list')
      }.id('eta-conversation-list').layoutWeight(1).width('100%')
      this.footer()
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas')).id('pang-sidebar')
  }
}
