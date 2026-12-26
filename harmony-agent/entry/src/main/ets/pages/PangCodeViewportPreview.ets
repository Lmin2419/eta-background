// Dedicated static local Markdown viewport Previewer; excluded from production routes.
// No synthetic model, executable script, external source, or external navigation.
import { codeViewportFixtureBlocks } from '../core/pang/chat/codeViewportFixture';
import { MarkdownBlocks } from '../ui/eta/markdown/MarkdownContent';
import { registerEtaFonts } from '../platform/EtaFonts';
import { MarkdownBlock } from '../core/eta/markdown/markdownModel';

@Entry
@Component
struct PangCodeViewportPreview{
  private blocks:MarkdownBlock[]=codeViewportFixtureBlocks();
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
  }
  build(){
    Column(){
      MarkdownBlocks({blocks:this.blocks,tone:'Answer'})
    }.id('pang-code-viewport-preview').width('100%').height('100%')
      .padding({left:16,right:16,top:12,bottom:12})
      .alignItems(HorizontalAlign.Start).backgroundColor($r('app.color.pang_canvas'))
  }
}
