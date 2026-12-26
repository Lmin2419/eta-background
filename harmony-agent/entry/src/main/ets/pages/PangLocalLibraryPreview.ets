// Test-only Previewer wrapper. Catalog and selected identity use real repository;
// receipt explicitly is not a simulated source conversation page.
import { ConversationDocument } from '../core/conversations';
import { LocalLibraryGallery } from '../ui/pang/data/LocalLibraryGallery';
import { LibraryFixture,createLocalLibraryFixture,selectFixtureSource } from './PangLocalLibraryFixture';
import { registerEtaFonts } from '../platform/EtaFonts';
@Entry
@Component
struct PangLocalLibraryPreview {
  @State private ready:boolean=false;
  @State private failed:boolean=false;
  @State private shown:boolean=false;
  @State private receipt:string='';
  private fixture:LibraryFixture|undefined=undefined;
  private generation:number=0;
  aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);void this.initialize();}
  aboutToDisappear():void{this.generation++;this.fixture=undefined;this.ready=false;this.shown=false;this.receipt='';}
  private async initialize():Promise<void>{const generation=++this.generation;try{const f=await createLocalLibraryFixture();if(generation!==this.generation)return;this.fixture=f;this.ready=true;this.shown=true;}catch(_){if(generation===this.generation)this.failed=true;}}
  private snapshot():ConversationDocument|null{return this.fixture?.repository.snapshot()??null;}
  private async openSource(id:string):Promise<boolean>{const f=this.fixture,generation=this.generation;if(!f||!this.shown)return false;try{if(!await selectFixtureSource(f,id)||generation!==this.generation||!this.shown)return false;this.receipt=f.repository.selectedId;this.shown=false;return true;}catch(_){return false;}}
  build(){Column(){
    if(this.shown&&this.ready){LocalLibraryGallery({readSnapshot:()=>this.snapshot(),onOpenSource:(id:string)=>this.openSource(id),onBack:()=>{this.shown=false;this.receipt='';}})}
    else if(this.ready){
      if(this.receipt){Text('Test-only persisted selected ID: '+this.receipt).id('pang-library-fixture-source-receipt')}
      else{Text('Test-only returned from library').id('pang-library-fixture-returned')}
      Button($r('app.string.library39_title')).id('pang-library-fixture-return').onClick(()=>{this.receipt='';this.shown=true;})
    }else if(this.failed){Text($r('app.string.library39_failed')).id('pang-library-fixture-failed')}
  }.width('100%').height('100%')}
}
