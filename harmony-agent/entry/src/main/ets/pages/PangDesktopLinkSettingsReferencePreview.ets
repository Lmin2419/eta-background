// DesktopScreensRenderTest.linkSettingsLight @ bc970716. The Android test
// wraps just desktopLinkSections(DesktopLinkPrefs()) in a page titled 电脑.
// Register this page only in the SDK preview overlay.
import { linkedDesktopPreview } from '../core/pang/desktop/linkedPreview';
import { ShellState,emptyShellState } from '../core/foundation/controller';
import { DesktopNotificationPreferences } from '../ui/pang/desktop/DesktopLinkSettings';
import { MiuixScaffoldPage } from '../ui/eta/components/MiuixScaffoldPage';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangDesktopLinkSettingsReferencePreview {
  private controller=linkedDesktopPreview(true);
  private release:(()=>void)|undefined;
  @State private state:ShellState=emptyShellState();
  @State private showApp:boolean=false;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.release=this.controller.subscribe(()=>{this.state=this.controller.snapshot();});
    void this.controller.initialize();
  }
  aboutToDisappear():void{this.release?.();}
  onBackPress():boolean{return this.showApp?this.controller.back():false;}
  @Builder private sections(){
    Column(){
      DesktopNotificationPreferences({client:this.controller.ports.desktop,
        openIndicators:():void=>{this.controller.openAppearance();this.showApp=true;}})
    }.width('100%').padding({left:16,right:16})
  }
  build(){
    Column(){
      if(this.showApp){
        AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.controller})
      }else{
        MiuixScaffoldPage({tightTitle:true,tightTitleTop:2,tightTitleBottom:0,title:'电脑',pageColor:$r('app.color.pang_grouped_canvas'),
          onBack:()=>{this.showApp=true;},content:()=>{this.sections();}})
      }
    }.width('100%').height('100%')
  }
}
