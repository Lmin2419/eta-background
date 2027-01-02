import { ScreenQuestionPill49 } from './ScreenQuestionPill49';
import { AskCard49 } from './AskCard49';
// Ported from AdaptiveWorkspace.kt and ui/app/AgentAppRoot.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { activeGlow } from '../../../core/pang/shell/runIndicators';
import { RuntimeGlow49 } from './RuntimeGlow49';
import { accentInk, accentSample, chosenAccent, glowColors } from '../../../core/eta/appearanceColors';
import { WallpaperAccent } from '../../../platform/WallpaperAccent';
import { RenderDiagnosticsOverlay } from './RenderDiagnosticsOverlay';
import { window } from '@kit.ArkUI';
import { WorkspaceMetrics as W, workspacePaneSizes } from '../../../core/pang/shell/workspaceSizing';
import { PangAdaptiveWorkspace } from './PangAdaptiveWorkspace';
import { PangWorkspaceConversationList } from './PangWorkspaceConversationList';
import { PangWorkspaceSettingsList } from './PangWorkspaceSettingsList';
import { PangSettingsCategory, PangSettingsCategoryKey, availableSettingsCategories, availableShellSettingRows } from '../../../core/pang/shell/settingsCategories';
import { WorkspaceListPage, workspaceListPage } from '../../../core/pang/shell/workspaceRouting';
import { HubBarEditor } from './HubBarEditor';
import { PangHomeTabs, PangHubTab } from '../../eta/components/PangHomeTabs';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { AgentAppShell } from '../../eta/navigation/AgentAppShell';
import { LongImagePaletteInput } from '../data/PangLongImageMemoryPreview';

/** The production window and the headless entry share a single editor and
 * the same split-pane routing. Only the host owns persistence and services. */
@Component
export struct PangShellWorkspace {
  // Subscribe to the window's existing projection, avoiding a second deep
  // copy of long replies at every streaming update.
  @Consume('pangWorkspaceState') @Watch('refreshColors') private state:ShellState=emptyShellState();
  @Prop keyboardVisible:boolean=false;
  @Prop preview:boolean=false;
  @Prop gallerySettings:boolean=false;
  @Provide('pangSettingsGallery') private gallery:boolean=false;
  @Provide('pangSettingsPreview') private simulated:boolean=false;
  @Prop preferredVp:number=W.DefaultListWidth;
  controller:FoundationController|undefined=undefined;
  readLongImagePreviewFixturePalette:()=>LongImagePaletteInput|null=()=>null;
  onResizeEnd:(width:number)=>void=()=>{};
  @Provide('pangAccentInk') private ink:string='';
  @Provide('pangRunColors') private ring:string[]=[];
  @Provide('pangWallpaperSeed') private seed:number=-1;
  @StorageProp('darkTheme') @Watch('refreshColors') private darkTheme:boolean=false;
  private colorsKey:string='';
  private wallpaper:WallpaperAccent=new WallpaperAccent();
  private refreshColors():void{
    const cfg=this.state.appearance;
    const dark=cfg.themeMode==='dark'||(cfg.themeMode==='system'&&this.darkTheme);
    const signature=[dark,cfg.accentColor,cfg.monetEnabled,cfg.customAccentArgb,cfg.glowPalette,cfg.themePreset,this.seed].join('/');
    if(signature===this.colorsKey)return;
    this.colorsKey=signature;
    const sample=this.seed<0?null:this.seed;
    const key=chosenAccent(cfg);
    const classic=key==='caramel'&&cfg.themePreset==='classic';
    this.ink=classic?'':accentInk(accentSample(key,cfg,sample,dark),dark);
    this.ring=glowColors(cfg,sample);
  }
  private unbindFeedback?:()=>void;
  @State private remoteActive:boolean=false;
  private releaseGlow?:()=>void;
  private glowShape():number{return activeGlow(this.state.appearance,this.state.runningCount??0,this.remoteActive);}
  aboutToDisappear():void{this.wallpaper.stop();this.unbindFeedback?.();this.unbindFeedback=undefined;this.releaseGlow?.();this.releaseGlow=undefined;}
  aboutToAppear():void{
    this.releaseGlow=this.controller?.ports.desktop?.observeRunIndicators((_:boolean,active:boolean)=>{this.remoteActive=active;});
    this.unbindFeedback=this.controller?.feedback.subscribe((key:string,value:string)=>{
      const message:Resource=key==='conversation_model_unavailable'?$r('app.string.conversation_model_unavailable',value):
        key==='eta_model_queued_next_turn'?$r('app.string.eta_model_queued_next_turn',value):
        key==='composer_reference_deferred'?$r('app.string.composer_reference_deferred'):
        key==='chat_queue_steer_images_deferred'?$r('app.string.chat_queue_steer_images_deferred'):
        key==='conversation_load_failed'?$r('app.string.conversation_load_failed'):
        key==='conversation_load_turn_start'?$r('app.string.conversation_load_turn_start'):
        key==='ui_misc_compaction_interrupted'?$r('app.string.ui_misc_compaction_interrupted'):
        key==='ui_misc_compaction_stopped'?$r('app.string.ui_misc_compaction_stopped'):
        $r('app.string.state_ui_the_earlier_context_has_been_compressed_and_will_cf6c86');
      this.getUIContext().getPromptAction().showToast({message});
    });
    this.simulated=this.preview;
    this.gallery=this.preview&&this.gallerySettings;
    // Android appearance-30 screenshot fixture uses system_accent1_500.
    if(this.preview)this.seed=0xff007fac;
    this.refreshColors();
    if(!this.preview){
      void this.wallpaper.start((v:number)=>{this.seed=v;this.refreshColors();},
        (step:string)=>this.controller?.log('app',step,'Appearance palette unavailable'));
    }
    // Seed the first measure before onAreaChange. A real area change takes
    // precedence when a window is resized or the device is folded.
    const ui=this.getUIContext();
    try{
      const name=this.preview?undefined:ui.getWindowName();
      if(name){
        const width=ui.px2vp(window.findWindow(name).getWindowProperties().windowRect.width);
        if(Number.isFinite(width)&&width>0){this.viewport=width;return;}
      }
    }catch(_){ /* no native window in the headless host */ }
    try{
      const media=ui.getMediaQuery();
      if(media.matchMediaSync('(min-width: 840vp)').matches)this.viewport=W.RailBreakpoint;
      else if(media.matchMediaSync('(min-width: 600vp)').matches)this.viewport=this.preferredVp+W.DetailMinWidth;
    }catch(_){this.viewport=0;}
  }
  @Provide('pangViewportVp') private viewport:number=0;
  private active():PangHubTab{
    if(this.state.screen==='projects')return 'projects';
    if(this.state.screen==='gallery')return 'gallery';
    if(this.state.screen==='tasks')return 'tasks';
    return 'chat';
  }
  // A sheet, drawer or message selection is still the same route. Keep its
  // editor, list and divider in place while the overlay owns input.
  private unobstructed():boolean{
    // Only the chat route displays the conversation pane and selection bar.
    return this.state.sheet==='none'&&(this.state.screen!=='chat'||(!this.state.drawer&&!this.state.chat.messageSelection.active));
  }
  private interactive():boolean{
    return this.state.ready&&this.unobstructed()&&!this.state.busy;
  }
  @State private browserFull:boolean=false;
  private workspacePage():WorkspaceListPage{
    // Fullscreen means the whole window. Preserve the user's divider width for exit.
    if(this.browserFull&&this.state.browserOpen&&this.state.screen==='chat')return 'none';
    return workspaceListPage(this.state.screen,this.state.localPanel,this.state.linePages.length);
  }
  private settingsCategory():PangSettingsCategoryKey|''{
    return this.state.localPanel?.kind==='settingsCategory'?this.state.localPanel.category:'';
  }
  private settingsCategories():PangSettingsCategory[]{
    const c=this.controller;
    if(!c)return [];
    const ready=this.state.ready;
    const rows=availableShellSettingRows({memory:!!c.memory,appearance:!!c.ports.appearance,haptics:!!c.ports.appearance,language:!!c.ports.setLanguage,
      localImport:ready&&!!c.ports.chats.selectedId,localBackup:ready,localDiagnostics:ready,localRoles:ready&&!!c.ports.localRoles,
      harmonyEntries:true,runtimePreferences:!!c.ports.runtimePreferences,sourceLink:true,linePages:ready});
    return availableSettingsCategories(rows);
  }
  private selectCategory(key:PangSettingsCategoryKey):void{
    if(this.interactive())this.controller?.selectWorkspaceSettingsCategory(key,this.settingsCategories().map(category=>category.key));
  }
  @Builder private list(){
    if(this.workspacePage()==='settings'){
      PangWorkspaceSettingsList({categories:this.settingsCategories(),selected:this.settingsCategory(),interactive:this.interactive(),onSelect:(key:PangSettingsCategoryKey)=>this.selectCategory(key)})
    }else if(this.workspacePage()==='chat'){
      PangWorkspaceConversationList({items:this.state.conversations,selectedId:this.state.chat.id,interactive:this.interactive(),
      onNew:()=>{void this.controller?.newConversation();},
      onSearch:()=>{this.controller?.openLocalSearch();},
      onSettings:()=>this.controller?.navigate('settings'),
      onSelect:(id:string)=>{void this.controller?.selectConversation(id);}})
    }
  }
  @Builder private rail(){
    PangHomeTabs({controller:this.controller,running:this.state.runningCount??0,
      pending:this.state.pendingDesktopCount??-1,configured:this.state.appearance.barSlots,active:this.active(),vertical:true,galleryInSidebar:true,onSelectDesktop:()=>{this.controller?.openLinePage('DesktopSessions');},interactive:this.interactive(),onSelect:(tab:PangHubTab)=>this.controller?.navigateHub(tab)})
  }
  @Builder private detail(){
    AgentAppShell({state:this.state,keyboardVisible:this.keyboardVisible,controller:this.controller,
      preview:this.preview,readLongImagePreviewFixturePalette:this.readLongImagePreviewFixturePalette,
      externalWorkspaceList:workspacePaneSizes(this.viewport,this.preferredVp,this.workspacePage()!=='none').listVp>0,
      onBrowserFull:(active:boolean)=>{this.browserFull=active;},
      externalWorkspaceRail:workspacePaneSizes(this.viewport,this.preferredVp,this.workspacePage()!=='none').railVp>0})
  }
  // The wide workspace rail is removed when the window folds.
  @Provide('pangHubBarEditing') private editingBar:boolean=false;
  @Builder private editBar(){
    HubBarEditor({controller:this.controller,configured:this.state.appearance.barSlots,onClose:()=>{this.editingBar=false;}})
  }
  build(){
    Stack({alignContent:Alignment.Top}){
      PangAdaptiveWorkspace({showList:this.workspacePage()!=='none',preferredListVp:this.preferredVp,
      initialViewportVp:Number(this.viewport),canResize:this.unobstructed(),onResizeEnd:this.onResizeEnd,
      onMeasureWidth:(width:number)=>{if(this.viewport!==width)this.viewport=width;},
      listContent:()=>{this.list();},railContent:()=>{this.rail();},detailContent:()=>{this.detail();}})
      if(this.state.appearance.renderDiagnosticsEnabled){
        RenderDiagnosticsOverlay({controller:this.controller,blurEnabled:this.state.appearance.blurEnabled})
      }
      if(this.glowShape()!==2){
        RuntimeGlow49({shape:this.glowShape(),settings:this.state.appearance,seed:this.seed})
      }
      // 这层只有胶囊那么大，不占别处的触摸。
      Stack(){
        ScreenQuestionPill49({controller:this.controller,preview:this.preview,eligible:this.state.ready&&!this.state.busy&&
          !this.state.ask&&!this.state.runningCount&&this.state.sheet==='none'})
      }.layoutGravity(LocalizedAlignment.END)
      if(this.state.ask){
        AskCard49({view:this.state.ask,voice:this.state.voice,controller:this.controller,preview:this.preview,language:this.state.language})
      }
    }.width('100%').height('100%')
      .bindSheet($$this.editingBar,this.editBar,{height:SheetSize.FIT_CONTENT,showClose:false,
        backgroundColor:$r('app.color.eta_transparent')})
      .onAreaChange((_previous:Area,current:Area)=>{
        // Previewer does not create a WindowStage. Native input uses the
        // unoccluded window size, independent of keyboard animation.
        const h=Number(current.height);
        if(this.preview&&Number.isFinite(h)&&h>0&&AppStorage.get<number>('pangWindowHeight49')!==h){
          AppStorage.setOrCreate('pangWindowHeight49',h);
        }
      })
  }
}
