// Ported from AdaptiveWorkspace.kt and ui/app/AgentAppRoot.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { RenderDiagnosticsOverlay } from './RenderDiagnosticsOverlay';
import { window } from '@kit.ArkUI';
import { WorkspaceMetrics as W, workspacePaneSizes } from '../../../core/pang/shell/workspaceSizing';
import { PangAdaptiveWorkspace } from './PangAdaptiveWorkspace';
import { PangWorkspaceConversationList } from './PangWorkspaceConversationList';
import { PangWorkspaceSettingsList } from './PangWorkspaceSettingsList';
import { PangSettingsCategory, PangSettingsCategoryKey, availableSettingsCategories, availableShellSettingRows } from '../../../core/pang/shell/settingsCategories';
import { WorkspaceListPage, workspaceListPage, workspaceSettingsCategoryAllowed } from '../../../core/pang/shell/workspaceRouting';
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
  @Consume('pangWorkspaceState') private state:ShellState=emptyShellState();
  @Prop keyboardVisible:boolean=false;
  @Prop preview:boolean=false;
  @Prop preferredVp:number=W.DefaultListWidth;
  controller:FoundationController|undefined=undefined;
  readLongImagePreviewFixturePalette:()=>LongImagePaletteInput|null=()=>null;
  onResizeEnd:(width:number)=>void=()=>{};
  aboutToAppear():void{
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
  @State private viewport:number=0;
  private active():PangHubTab{
    if(this.state.screen==='projects')return 'projects';
    if(this.state.screen==='gallery')return 'gallery';
    if(this.state.screen==='tasks')return 'tasks';
    return 'chat';
  }
  // A sheet, drawer or message selection is still the same route. Keep its
  // editor, list and divider in place while the overlay owns input.
  private unobstructed():boolean{
    return !this.state.drawer&&this.state.sheet==='none'&&!this.state.chat.messageSelection.active;
  }
  private interactive():boolean{
    return this.state.ready&&this.unobstructed()&&!this.state.busy;
  }
  private workspacePage():WorkspaceListPage{
    return workspaceListPage(this.state.screen,this.state.localPanel,this.state.linePages.length);
  }
  private settingsCategory():PangSettingsCategoryKey|''{
    return this.state.localPanel?.kind==='settingsCategory'?this.state.localPanel.category:'';
  }
  private settingsCategories():PangSettingsCategory[]{
    const c=this.controller;
    if(!c)return [];
    const ready=this.state.ready;
    const rows=availableShellSettingRows({memory:!!c.memory,appearance:!!c.ports.appearance,language:!!c.ports.setLanguage,
      localImport:ready&&!!c.ports.chats.selectedId,localBackup:ready,localDiagnostics:ready,localRoles:ready&&!!c.ports.localRoles,
      harmonyEntries:true,runtimePreferences:!!c.ports.runtimePreferences,sourceLink:true,linePages:ready});
    return availableSettingsCategories(rows).filter(category=>!category.direct&&workspaceSettingsCategoryAllowed(category.key));
  }
  private selectCategory(key:PangSettingsCategoryKey):void{
    if(this.settingsCategories().some(category=>category.key===key))this.controller?.selectWorkspaceSettingsCategory(key);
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
    PangHomeTabs({active:this.active(),vertical:true,galleryInSidebar:true,onSelectDesktop:()=>{this.controller?.openLinePage('DesktopSessions');},interactive:this.interactive(),onSelect:(tab:PangHubTab)=>this.controller?.navigateHub(tab)})
  }
  @Builder private detail(){
    AgentAppShell({state:this.state,keyboardVisible:this.keyboardVisible,controller:this.controller,
      preview:this.preview,readLongImagePreviewFixturePalette:this.readLongImagePreviewFixturePalette,
      externalWorkspaceRail:workspacePaneSizes(this.viewport,this.preferredVp,this.workspacePage()!=='none').railVp>0})
  }
  build(){
    Stack({alignContent:Alignment.Top}){
      PangAdaptiveWorkspace({showList:this.workspacePage()!=='none',preferredListVp:this.preferredVp,
      initialViewportVp:this.viewport,canResize:this.unobstructed(),onResizeEnd:this.onResizeEnd,
      onMeasureWidth:(width:number)=>{if(this.viewport!==width)this.viewport=width;},
      listContent:()=>{this.list();},railContent:()=>{this.rail();},detailContent:()=>{this.detail();}})
      if(this.state.appearance.renderDiagnosticsEnabled){
        RenderDiagnosticsOverlay({controller:this.controller,blurEnabled:this.state.appearance.blurEnabled})
      }
    }.width('100%').height('100%')
  }
}
