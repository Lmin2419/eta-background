// Own test-only bundled catalog preview. No actual transport, credentials, external refresh or model requests.
import { FoundationController } from '../../foundation/controller';
import { ConversationRepository } from '../../conversations';
import { DraftRepository } from '../../drafts';
import { ProfileRepository } from '../../profiles';
import { CommunityCatalogRepository } from '../../eta/communityCatalog';
import { HttpTransport } from '../../model';

export interface ModelCatalogPreviewFixture {
  controller:FoundationController;
  initializeLocal():Promise<void>;
  fetchAttempts():number;
  requestAttempts():number;
  secretAttempts():number;
  importedDisabledEmptyKey():boolean;
  importedModels():string;
}
/** The supplied read callback can obtain only the existing bundled static catalog.
 * Do not invoke production openCatalog/openCommunity automatic refresh in this fixture. */
export function modelCatalogPreviewFixture(readBundled:()=>Promise<string>):ModelCatalogPreviewFixture{
  let sequence=0,fetches=0,requests=0,secrets=0;
  const memory=(initial='')=>{let raw=initial;return{read:async()=>raw,write:async(value:string)=>{raw=value;}};};
  const profiles=new ProfileRepository(memory(),{
    async get(){secrets++;throw Error('Preview has no keys');},
    async put(){secrets++;throw Error('Preview has no keys');},
    async remove(){secrets++;throw Error('Preview has no keys');}
  },()=> 'catalog41-profile-'+String(++sequence));
  let controller:FoundationController;
  const chats=new ConversationRepository(memory(),()=> 'catalog41-chat-'+String(++sequence),Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(memory());
  const catalog=new CommunityCatalogRepository({
    readCache:async()=>null,readSnapshot:readBundled,
    async fetch(){fetches++;throw Error('Catalog Preview forbids online refresh');},
    async writeCache(){throw Error('Catalog Preview does not change cache');},
    cancel(){}
  });
  const reject=async():Promise<string>=>{requests++;throw Error('Catalog Preview forbids model requests');};
  const transport=():HttpTransport=>({post:reject,get:reject,cancel(){}});
  controller=new FoundationController({profiles,chats,drafts,transport,communityCatalog:catalog,
    uuid:()=> 'catalog41-run-'+String(++sequence),load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  return {controller,
    async initializeLocal(){
      await controller.initialize();
      await controller.community?.ensureLoaded();
      // Only the existing route state and already loaded local snapshot. No automatic refresh.
      controller.navigation.community();controller.changed();
    },
    fetchAttempts:()=>fetches,requestAttempts:()=>requests,secretAttempts:()=>secrets,
    importedDisabledEmptyKey:()=>{
      const p=profiles.document.profiles;
      return p.length===1&&p[0].isEnabled===false&&p[0].protocol==='chat_completions'&&p[0].hasApiKey!==true&&!p[0].secretRef&&!profiles.document.selectedId;
    },
    importedModels:()=>profiles.document.profiles.length===1?profiles.document.profiles[0].models?.join(',')||'':''
  };
}
