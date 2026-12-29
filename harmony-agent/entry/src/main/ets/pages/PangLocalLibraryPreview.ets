// Test-only Previewer wrapper. Catalog and selected identity use real repository;
// receipt explicitly is not a simulated source conversation page.
import { ConversationDocument } from '../core/conversations';
import { LocalLibraryGallery } from '../ui/pang/data/LocalLibraryGallery';
import { LibraryFixtureSource,createLocalLibraryFixture,createNumberLibraryFixture,selectFixtureSource } from './PangLocalLibraryFixture';
import { registerEtaFonts } from '../platform/EtaFonts';
import { LocalImportFlowFixture, createLocalImportFlowFixture } from './PangLocalImportFlowFixture';
import { MarkdownExportFlowFixture, createMarkdownExportFlowFixture, MARKDOWN_EXPORT_FIXTURE_TEXT } from './PangMarkdownExportFlowFixture';
import { ProductGalleryFlowFixture, createProductGalleryFlowFixture } from './PangProductGalleryFlowFixture';
import { createStaticGraphicFlowFixture } from './PangStaticGraphicFlowFixture';
import { PangMemoryLongImageSelectionFixture } from './PangMemoryLongImageSelectionFixture';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
@Entry
@Component
struct PangLocalLibraryPreview {
  @State private ready:boolean=false;
  @State private longImageShown:boolean=false;
  @State private failed:boolean=false;
  @State private shown:boolean=false;
  @State private receipt:string='';
  @State private importShown:boolean=false;
  @State private importState:ShellState=emptyShellState();
  @State private exportShown:boolean=false;
  @State private exportState:ShellState=emptyShellState();
  @State private exportReceipt:string='';
  private exportFixture:MarkdownExportFlowFixture|undefined=undefined;
  private exportUnsubscribe:(()=>void)|undefined=undefined;
  @State private productGalleryShown:boolean=false;
  @State private productGalleryStarting:boolean=false;
  @State private productGalleryState:ShellState=emptyShellState();
  private productGalleryFixture:ProductGalleryFlowFixture|undefined=undefined;
  private productGalleryUnsubscribe:(()=>void)|undefined=undefined;
  private importFixture:LocalImportFlowFixture|undefined=undefined;
  private importUnsubscribe:(()=>void)|undefined=undefined;
  private fixture:LibraryFixtureSource|undefined=undefined;
  private generation:number=0;
  aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);void this.initialize();}
  aboutToDisappear():void{this.generation++;this.fixture=undefined;this.ready=false;this.shown=false;this.receipt='';this.longImageShown=false;
    this.importUnsubscribe?.();this.importUnsubscribe=undefined;this.importFixture=undefined;this.importShown=false;
    this.exportUnsubscribe?.();this.exportUnsubscribe=undefined;this.exportFixture=undefined;this.exportShown=false;this.exportReceipt='';
    this.productGalleryUnsubscribe?.();this.productGalleryUnsubscribe=undefined;this.productGalleryFixture=undefined;this.productGalleryShown=false;this.productGalleryStarting=false;}
  private async initialize():Promise<void>{const generation=++this.generation;try{const f=await createLocalLibraryFixture();if(generation!==this.generation)return;this.fixture=f;this.ready=true;this.shown=true;}catch(_){if(generation===this.generation)this.failed=true;}}
  private async showNumberFixture():Promise<void>{
    // Explicit, test-only switch after leaving the ordinary gallery. Never mixes
    // synthetic number data into the original five-artifact lifecycle fixture.
    const generation=++this.generation;this.ready=false;this.shown=false;this.failed=false;this.receipt='';
    try{const result=await createNumberLibraryFixture();if(generation!==this.generation)return;this.fixture=result;this.ready=true;this.shown=true;}
    catch(_){if(generation===this.generation)this.failed=true;}
  }
  private snapshot():ConversationDocument|null{return this.fixture?.repository.snapshot()??null;}
  private async openSource(id:string):Promise<boolean>{const f=this.fixture,generation=this.generation;if(!f||!this.shown)return false;try{if(!await selectFixtureSource(f,id)||generation!==this.generation||!this.shown)return false;this.receipt=f.repository.selectedId;this.shown=false;return true;}catch(_){return false;}}
  private openImportFlow(subset:boolean=false):void{
    if(this.shown||this.importShown||!this.ready)return;
    const fixture=createLocalImportFlowFixture(subset);this.importFixture=fixture;
    this.importState=fixture.controller.snapshot();
    this.importUnsubscribe=fixture.controller.subscribe(()=>{this.importState=fixture.controller.snapshot();});
    this.importShown=true;void fixture.controller.initialize();
  }
  private openExportFlow():void{
    if(this.shown||this.importShown||this.exportShown||!this.ready)return;
    const fixture=createMarkdownExportFlowFixture();this.exportFixture=fixture;
    fixture.controller.ports.shareMarkdown=async(file:string,body:string):Promise<void>=>{
      if(file.includes('Selected source B')&&file.endsWith('.md')&&body.includes('Synthetic selected answer B')&&
        !body.includes('Synthetic 中文 question A')&&fixture.attempts()===0){
        this.exportReceipt='Test-only Markdown share B, no filesystem or destination';
      }else throw Error('Wrong document');
    };
    this.exportState=fixture.controller.snapshot();
    this.exportReceipt='Test-only Markdown destination calls: 0; no filesystem';
    this.exportUnsubscribe=fixture.controller.subscribe(()=>{
      this.exportState=fixture.controller.snapshot();
      this.exportReceipt='Test-only Markdown destination calls: '+fixture.attempts()+'; no filesystem'+
        (fixture.capturedText()===MARKDOWN_EXPORT_FIXTURE_TEXT?'; exact synthetic A text':'');
    });
    this.exportShown=true;void fixture.controller.initialize();
  }
  private async openProductGalleryFlow(staticGraphic:boolean=false):Promise<void>{
    if(this.shown||this.importShown||this.exportShown||this.productGalleryShown||this.productGalleryStarting||!this.ready)return;
    this.productGalleryStarting=true;const generation=this.generation;
    try{
      const fixture=staticGraphic?await createStaticGraphicFlowFixture():await createProductGalleryFlowFixture();if(generation!==this.generation)return;
      this.productGalleryFixture=fixture;this.productGalleryState=fixture.controller.snapshot();
      this.productGalleryUnsubscribe=fixture.controller.subscribe(()=>{this.productGalleryState=fixture.controller.snapshot();});
      this.productGalleryShown=true;void fixture.controller.initialize();
    }catch(_){if(generation===this.generation){this.ready=false;this.failed=true;}}
    finally{if(generation===this.generation)this.productGalleryStarting=false;}
  }
  onBackPress():boolean{
    if(this.productGalleryShown)return this.productGalleryFixture?.controller.back()??false;
    if(this.exportShown)return this.exportFixture?.controller.back()??false;
    return this.importShown?(this.importFixture?.controller.back()??false):false;
  }
  build(){Column(){
    if(this.longImageShown){PangMemoryLongImageSelectionFixture({onBack:()=>{this.longImageShown=false;}})}
    else if(this.productGalleryShown&&this.productGalleryFixture){AgentAppShell({state:this.productGalleryState,keyboardVisible:false,preview:true,controller:this.productGalleryFixture.controller})}
    else if(this.exportShown&&this.exportFixture){
      Text(this.exportReceipt).id('pang-markdown-export-fixture-receipt').fontSize(10)
      AgentAppShell({state:this.exportState,keyboardVisible:false,preview:true,controller:this.exportFixture.controller}).layoutWeight(1)
    }
    else if(this.importShown&&this.importFixture){AgentAppShell({state:this.importState,keyboardVisible:false,preview:true,controller:this.importFixture.controller})}
    else if(this.shown&&this.ready){LocalLibraryGallery({readSnapshot:()=>this.snapshot(),onOpenSource:(id:string)=>this.openSource(id),onBack:()=>{this.shown=false;this.receipt='';}})}
    else if(this.ready){
      if(this.receipt){Text('Test-only persisted selected ID: '+this.receipt).id('pang-library-fixture-source-receipt')}
      else{
        Text('Test-only returned from library').id('pang-library-fixture-returned')
        Button('Open synthetic number fixture').id('pang-library-fixture-number').onClick(()=>{void this.showNumberFixture();})
      }
      Button($r('app.string.library39_title')).id('pang-library-fixture-return').onClick(()=>{this.receipt='';this.shown=true;})
      Button('Test-only import flow').id('pang-library-fixture-import-flow').onClick(()=>this.openImportFlow())
      Button('Test-only Markdown export flow').id('pang-library-fixture-export-flow').onClick(()=>this.openExportFlow())
      Button('Test-only actual gallery route').id('pang-library-fixture-product-gallery').enabled(!this.productGalleryStarting).onClick(()=>{void this.openProductGalleryFlow();})
      Button('Test-only static graphic route').id('pang-library-fixture-static-graphic').enabled(!this.productGalleryStarting).onClick(()=>{void this.openProductGalleryFlow(true);})
      Button('Test-only native memory long image').id('pang-library-fixture-long-image').onClick(()=>{this.longImageShown=true;})
      Button('Test-only selected import subset').id('pang-library-fixture-import-subset').onClick(()=>this.openImportFlow(true))
    }else if(this.failed){Text($r('app.string.library39_failed')).id('pang-library-fixture-failed')}
  }.width('100%').height('100%')}
}
