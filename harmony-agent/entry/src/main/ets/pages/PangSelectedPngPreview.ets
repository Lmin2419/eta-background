// Dedicated Previewer-only own-app fixture, never registered in production main_pages.
// Fixed synthetic 2x1 red/green PNG and a separate ordinary Markdown text fixture.
// No picker, URI, file, real image, account or network.
import { AttachmentPreviewSelection,ATTACHMENT_PREFIX_BYTES } from '../core/attachment/selectedAttachmentPreview';
import { SelectedPngBytes } from '../core/pang/media/selectedPngPreview';
import { SelectedPngViewer } from '../ui/pang/media/SelectedPngViewer';
import { LocalTextPage,prepareSelectedTextPages } from '../core/pang/media/selectedTextPreview';
import { SelectedTextDocumentViewer } from '../ui/pang/media/SelectedTextDocumentViewer';
import { registerEtaFonts } from '../platform/EtaFonts';
const FIXTURE_PNG:number[]=[137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,2,0,0,0,1,8,6,0,0,0,244,34,127,138,0,0,0,14,73,68,65,84,120,156,99,248,207,192,240,31,4,1,16,248,3,253,78,149,193,111,0,0,0,0,73,69,78,68,174,66,96,130];
@Entry
@Component
struct PangSelectedPngPreview {
  @State private shown:boolean=false;
  @State private textShown:boolean=false;
  @State private failed:boolean=false;
  private selection:AttachmentPreviewSelection=new AttachmentPreviewSelection();
  private selected:SelectedPngBytes|null=null;
  private textPages:readonly LocalTextPage[]=[];
  aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);}
  aboutToDisappear():void{this.selection.clear();this.selected=null;this.textPages=[];}
  private open():void{
    this.failed=false;
    const bytes=new Uint8Array(FIXTURE_PNG),generation=this.selection.begin();
    if(this.selection.complete(generation,[{displayName:'fixture.png',mimeType:'image/png',sizeBytes:bytes.length,header:bytes.slice(0,ATTACHMENT_PREFIX_BYTES)}])!=='accepted'){
      this.failed=true;return;
    }
    const candidate=this.selection.snapshot()[0];if(!candidate){this.failed=true;return;}
    this.selected={candidate:candidate,bytes:bytes};this.shown=true;
  }
  private close():void{this.shown=false;this.selection.clear();this.selected=null;}
  private openText():void{
    const source='# Synthetic outline\n'+'x\n'.repeat(99)+'[literal](https://example.invalid)\nLast source line';
    const bytes=new Uint8Array(source.length);
    for(let i=0;i<source.length;i++)bytes[i]=source.charCodeAt(i);
    const generation=this.selection.begin();
    if(this.selection.complete(generation,[{displayName:'synthetic.md',mimeType:'text/markdown',sizeBytes:bytes.length,header:bytes.slice(0,ATTACHMENT_PREFIX_BYTES)}])!=='accepted'){bytes.fill(0);return;}
    const candidate=this.selection.snapshot()[0],pages=candidate?prepareSelectedTextPages({candidate,bytes}):null;
    bytes.fill(0);
    if(pages){this.textPages=pages;this.textShown=true;}
  }
  private closeText():void{this.textShown=false;this.selection.clear();this.textPages=[];}

  build(){
    Column(){
      if(this.shown){SelectedPngViewer({selected:this.selected,selectedId:this.selected?.candidate.id??'',onClose:()=>this.close()})}
      else if(this.textShown){SelectedTextDocumentViewer({pages:this.textPages,onClose:()=>this.closeText()})}
      else{
        Button($r('app.string.chat_image_attachment')).id('pang-media-fixture-open').onClick(()=>this.open())
        Button($r('app.string.attachment_file')).id('pang-media-text-fixture-open').onClick(()=>this.openText())
        if(this.failed){Text($r('app.string.imagegen_store_error_read_image_failed')).id('pang-media-fixture-failed')}
      }
    }.width('100%').height('100%')
  }
}
