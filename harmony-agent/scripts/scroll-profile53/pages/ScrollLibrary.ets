// ScrollFrameProfileTest.library @ 263f2bc56. Preview-only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatTurn, ConversationDocument } from '../core/conversations';
import { CatalogEntry, LocalPreview } from '../core/eta/presentation/localArtifactCatalog';
import { ArtifactLibraryScreen } from '../ui/pang/data/ArtifactLibraryScreen';
import { libraryReply, librarySize } from './ScrollLibrarySource';
import { registerEtaFonts } from '../platform/EtaFonts';

function library():ConversationDocument {
  const turns:ChatTurn[]=[];
  for(let i=0;i<librarySize;i++){
    turns.push({id:'fixture-'+i,request:'',reply:libraryReply,mode:'chat',
      startedAt:1766450000000,endedAt:1766450000000,modelLabel:'',status:'completed',steps:[],notice:''});
  }
  return {version:1,selectedId:'fixture',conversations:[{id:'fixture',title:'Library',profileId:'',
    mode:'chat',createdAt:1766450000000,updatedAt:1766450000000,turns:turns}]};
}

@Entry
@Component
struct ScrollLibrary {
  private source:ConversationDocument=library();
  private tile:LocalPreview={kind:'table',rows:[['A','B'],['1','2']],hasMore:false};
  aboutToAppear():void { registerEtaFonts(this.getUIContext()); }
  build(){
    Column(){
      ArtifactLibraryScreen({readSnapshot:()=>this.source,loadTile:()=>this.tile,
        cardLabel:(entry:CatalogEntry)=>'Table '+entry.reference.turnId.slice(8)})
    }.width('100%').height('100%')
  }
}
