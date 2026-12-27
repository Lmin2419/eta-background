// Isolated Previewer only. No production desktop route or connection/action.
import {PangDesktopReferenceScreen} from '../ui/pang/desktop/PangDesktopReferenceScreen';
import {registerEtaFonts} from '../platform/EtaFonts';
@Entry
@Component
struct PangDesktopGroupedReferencePreview {
 aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);}
 build(){Column(){PangDesktopReferenceScreen({referenceGrouped:true})}.width('100%').height('100%')}
}
