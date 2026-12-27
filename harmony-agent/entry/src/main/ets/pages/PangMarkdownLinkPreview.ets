// Isolated actual Markdown span renderer and confirmation. No system or network opening:
// the fixture receives exactly one inert synthetic destination only after explicit confirmation.
import { MarkdownValueFixture,markdownLinkFixtureParagraphs } from '../core/pang/chat/markdownLinkPreviewFixture';
import { MarkdownTextView } from '../ui/eta/markdown/MarkdownText';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct PangMarkdownLinkPreview{
  @State private opens:number=0;
  @State private last:string='';
  private values=markdownLinkFixtureParagraphs();
  private confirmFixture(destination:string):void{
    if(destination===MarkdownValueFixture.target){this.opens++;this.last=destination;}
  }
  aboutToAppear():void{
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme',false);
  }
  build(){
    Column({space:16}){
      Text('Fixture opens: '+String(this.opens)).id('pang-link-fixture-count').fontSize(14)
      Text(this.last||'No confirmed destination').id('pang-link-fixture-target').fontSize(14)
      Column({space:16}){
        MarkdownTextView({value:this.values.web,testOnlyOpenConfirmedLink:(destination:string)=>this.confirmFixture(destination)})
        MarkdownTextView({value:this.values.unsupported,testOnlyOpenConfirmedLink:(destination:string)=>this.confirmFixture(destination)})
      }.id('pang-link-fixture-content').width('100%')
    }.width('100%').height('100%').padding(16).alignItems(HorizontalAlign.Start).backgroundColor($r('app.color.pang_canvas'))
  }
}
