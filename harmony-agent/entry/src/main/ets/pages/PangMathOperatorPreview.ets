// Dedicated static local math Previewer; excluded from production routes.
// Uses the actual Markdown and native formula components with literal synthetic fixtures.
import { mathOperatorFixtureBlocks } from '../core/pang/chat/mathOperatorPreviewFixture';
import { MarkdownBlocks } from '../ui/eta/markdown/MarkdownContent';
import { MarkdownBlock } from '../core/eta/markdown/markdownModel';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangMathOperatorPreview{
  private blocks:MarkdownBlock[]=mathOperatorFixtureBlocks();
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
  }
  build(){
    Column(){
      MarkdownBlocks({blocks:this.blocks,tone:'Answer'})
    }.width('100%').height('100%').id('pang-math-operator-fixture-preview')
      .padding({left:16,right:16,top:12,bottom:12}).alignItems(HorizontalAlign.Start)
      .backgroundColor($r('app.color.pang_canvas'))
  }
}
