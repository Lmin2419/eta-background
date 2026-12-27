// Synthetic own-app settings flow; not in production main_pages.
// Does not change device or host language; records the actual controller intent.
import { createLanguagePreviewFixture } from '../core/pang/shell/languagePreviewFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangLanguagePreferencePreview {
  @State private state:ShellState=emptyShellState();
  @State private receipt:string='';
  private fixture=createLanguagePreviewFixture();
  private unsubscribe:(()=>void)|undefined;
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
    this.unsubscribe=this.fixture.controller.subscribe(()=>{
      this.state=this.fixture.controller.snapshot();
      this.receipt='Fixture language: '+this.state.language+'; requested: '+this.fixture.requestedLanguage()+
        '; writes: '+String(this.fixture.writes())+'; transport: '+String(this.fixture.transportAttempts());
    });
    void this.fixture.controller.initialize();
  }
  aboutToDisappear():void{this.unsubscribe?.();}
  onBackPress():boolean{return this.fixture.controller.back();}
  build(){
    Column(){
      Text(this.receipt).id('pang-language-fixture-receipt').fontSize(12).width('100%').height(32)
      Column(){AgentAppShell({state:this.state,keyboardVisible:false,preview:true,controller:this.fixture.controller})}.layoutWeight(1).width('100%')
    }.width('100%').height('100%')
  }
}
