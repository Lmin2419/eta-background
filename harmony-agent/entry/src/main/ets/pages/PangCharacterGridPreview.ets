// Android CharacterGridDeviceModeTest.kt @ bc970716. Isolated in-memory roles in Android display order.
import { registerEtaFonts } from '../platform/EtaFonts';
import { previewController } from '../core/foundation/previewFixture';
import { PangCharacterScreen } from '../ui/pang/library/PangCharacterScreen';

@Entry
@Component
struct PangCharacterGridPreview {
  @State private ready:boolean=false;
  private controller=previewController(true,'zh-Hans');
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',this.getUIContext().getMediaQuery().matchMediaSync('(dark-mode: true)').matches);
    void this.seed();
  }
  private async seed():Promise<void>{
    const library=this.controller.ports.localRoles;
    if(!library)return;
    for(const name of ['常安','青川','风禾','南山','林舟']){
      await library.save({name,description:''},null);
    }
    this.ready=true;
  }
  build(){
    Column(){
      if(this.ready){
        PangCharacterScreen({controller:this.controller,repository:this.controller.ports.localRoles||null,route:'Characters',language:'zh-Hans'})
      }
    }.width('100%').height('100%')
  }
}
