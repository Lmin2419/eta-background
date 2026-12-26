// Test-only existing ModelEditDialog fixture; one disabled synthetic local profile, no keys/network.
import { FoundationController } from '../../foundation/controller';
import { ConversationRepository } from '../../conversations';
import { DraftRepository } from '../../drafts';
import { ModelProfile,ProfileRepository } from '../../profiles';
import { HttpTransport } from '../../model';
export const CONTEXT_PREVIEW_PROVIDER='context41-disabled';
export interface ModelContextPreviewFixture{
  controller:FoundationController;
  initializeLocal():Promise<void>;
  openLocal():Promise<void>;
  persistedContext():number;
  disabledEmptyKey():boolean;
  metadataUnchanged():boolean;
  secretAttempts():number;
  transportAttempts():number;
  requestAttempts():number;
}
export function modelContextPreviewFixture():ModelContextPreviewFixture{
  let seq=0,secrets=0,transports=0,requests=0;
  const model={id:'fixture-context',name:'Example Model',source:'custom' as const,contextWindow:128000,vision:false,reasoning:true};
  const profile:ModelProfile={id:CONTEXT_PREVIEW_PROVIDER,name:'Fixture Context',baseUrl:'https://context.invalid/v1',
    protocol:'chat_completions',model:model.id,models:[model.id],metadata:[model],screenshots:false,allowInsecureHttp:false,isEnabled:false};
  const memory=(initial='')=>{let raw=initial;return{read:async()=>raw,write:async(value:string)=>{raw=value;}};};
  const profiles=new ProfileRepository(memory(JSON.stringify({selectedId:'',profiles:[profile]})),{
    async get(){secrets++;throw Error('Preview has no keys');},async put(){secrets++;throw Error('Preview has no keys');},
    async remove(){secrets++;throw Error('Preview has no keys');}
  },()=>{throw Error('Preview must retain existing profile identity');});
  let controller:FoundationController;
  const chats=new ConversationRepository(memory(),()=> 'context41-chat-'+String(++seq),Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(memory());
  const transport=():HttpTransport=>{transports++;const reject=async():Promise<string>=>{requests++;throw Error('Preview forbids model requests');};
    return{post:reject,get:reject,cancel(){}};};
  controller=new FoundationController({profiles,chats,drafts,transport,uuid:()=> 'context41-run-'+String(++seq),
    load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  const current=()=>profiles.document.profiles[0];
  return{controller,
    async initializeLocal(){await controller.initialize();await controller.openProvider(CONTEXT_PREVIEW_PROVIDER);},
    async openLocal(){await controller.openProvider(CONTEXT_PREVIEW_PROVIDER);},
    persistedContext:()=>current()?.metadata?.[0].contextWindow??0,
    disabledEmptyKey:()=>current()?.isEnabled===false&&!profiles.document.selectedId&&!current()?.secretRef&&current()?.hasApiKey!==true,
    metadataUnchanged:()=>{
      const p=current(),m=p?.metadata?.[0];
      return profiles.document.profiles.length===1&&p?.id===profile.id&&p?.protocol===profile.protocol&&p?.baseUrl===profile.baseUrl&&
        p?.model===model.id&&p?.models?.length===1&&p.models[0]===model.id&&m?.id===model.id&&m?.name===model.name&&
        m?.vision===model.vision&&m?.reasoning===model.reasoning;
    },
    secretAttempts:()=>secrets,transportAttempts:()=>transports,requestAttempts:()=>requests};
}
