// Synthetic-only Previewer page. Never listed in production main_pages.
import { ConversationRepository } from '../core/conversations';
import { CatalogEntry,localArtifactCatalog } from '../core/eta/presentation/localArtifactCatalog';
import { SelectedCsvArtifact,openSelectedCsvArtifact } from '../core/pang/data/selectedCsvArtifact';
import { SelectedCsvArtifactViewer } from '../ui/pang/data/SelectedCsvArtifactViewer';
import { selectedCsvFixtureReply } from './PangSelectedCsvFixture';
import { registerEtaFonts } from '../platform/EtaFonts';
class PreviewTableStore{private raw:string='';async read():Promise<string>{return this.raw;}async write(value:string):Promise<void>{this.raw=value;}}
@Entry
@Component
struct PangSelectedCsvArtifactPreview {
  @State private entries:CatalogEntry[]=[];
  @State private selected:SelectedCsvArtifact|null=null;
  @State private failed:boolean=false;
  private generation:number=0;
  private sequence:number=0;
  private store:PreviewTableStore=new PreviewTableStore();
  private repo:ConversationRepository|undefined=undefined;
  private nextId():string{return 'fixture-table-'+String(++this.sequence);}
  aboutToAppear():void{registerEtaFonts(this.getUIContext());AppStorage.setOrCreate('darkTheme',false);void this.initialize();}
  aboutToDisappear():void{this.generation++;this.repo=undefined;this.entries=[];this.selected=null;}
  private async initialize():Promise<void>{
    const current=++this.generation;this.failed=false;this.selected=null;this.entries=[];
    try{
      const first=new ConversationRepository(this.store,()=>this.nextId(),()=>1000);await first.load();
      const c=await first.create('fixture-profile','chat'),turn=await first.begin(c,'Synthetic table fixture','fixed-model','fixture-profile','chat','fixture-run');
      await first.finish(c,turn.turnId,'completed',selectedCsvFixtureReply());
      // Actual repository re-read of the committed synthetic source, not hand-built display rows.
      const reopened=new ConversationRepository(this.store,()=>this.nextId(),()=>2000);await reopened.load();
      if(current!==this.generation)return;
      const catalog=localArtifactCatalog(reopened.snapshot());if(!catalog.complete){this.failed=true;return;}
      this.repo=reopened;this.entries=catalog.entries.filter(e=>e.reference.kind==='table').sort((a,b)=>a.reference.offset-b.reference.offset);
      if(this.entries.length!==2)this.failed=true;
    }catch(_){if(current===this.generation)this.failed=true;}
  }
  private open(entry:CatalogEntry):void{
    this.failed=false;
    const repo=this.repo;if(!repo){this.failed=true;return;}
    const result=openSelectedCsvArtifact(repo.get(entry.reference.conversationId)??null,entry);
    if(!result){this.selected=null;this.failed=true;return;}
    this.selected=result;
  }
  build(){Column(){
    if(this.selected){SelectedCsvArtifactViewer({artifact:this.selected,onClose:()=>{this.selected=null;}})}
    else{
      ForEach(this.entries,(entry:CatalogEntry,index:number)=>{
        Column(){Text(entry.title||$r('app.string.artifact_csv'))
          Button($r('app.string.artifact_open')).id('pang-fixture-table-entry-'+String(index)).onClick(()=>this.open(entry))}
      },(entry:CatalogEntry)=>entry.id)
      if(this.failed){Text($r('app.string.library39_missing')).id('pang-fixture-table-failed')}
    }
  }.width('100%').height('100%')}
}
