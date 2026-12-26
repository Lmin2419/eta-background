// Independent Previewer-only scene. Never in the production main_pages profile.
import { PangLocalAttachmentPreview } from '../ui/harmony/PangLocalAttachmentPreview';
import { PangSpacing as S, PangTypography as T } from '../core/eta/pangTokens';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangLocalAttachmentPreviewFixture {
  aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);}
  build(){
    Column({space:S.Md}){
      PangLocalAttachmentPreview({fixtureUnavailable:true,pickerEnabled:false})
      Text($r('app.string.pang_attachment_preview_unavailable')).fontSize(T.Body)
        .fontColor($r('app.color.pang_text_secondary')).width('100%')
    }.padding(S.Lg).width('100%').alignItems(HorizontalAlign.Start)
  }
}
