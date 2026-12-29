// Dedicated preview-only provider fixture. No production route imports it.
// The same actual ProfileRepository and FoundationController are used; every request is rejected.
import { FoundationController } from '../../foundation/controller';
import { ConversationRepository } from '../../conversations';
import { DraftRepository } from '../../drafts';
import { ModelProfile, ProfileRepository } from '../../profiles';
import { HttpTransport } from '../../model';
import { PANG_CATALOG_REVISION } from '../../eta/officialModelCatalog';
import { BUILTIN_PROVIDERS } from '../../eta/builtinProviders';

export const PREVIEW_MOVED_PROVIDER_ID='builtin-openai';
export const PREVIEW_MOVED_ADDRESS='https://provider-moved.invalid/v1';
const fixtureSecretRef='model-key-provider41-synthetic';
const fixtureSecret='synthetic-fixture-key-41-do-not-use';

export interface ModelProviderPreviewFixture {
  controller:FoundationController;
  profiles:ProfileRepository;
  requestCount:()=>number;
  hasStoredFixtureKey:()=>boolean;
  metadata:()=>string;
}
function profile(id:string,name:string,enabled:boolean,baseUrl:string):ModelProfile {
  return {id,name,baseUrl,protocol:'chat_completions',model:'fixture-model',models:['fixture-model'],isEnabled:enabled,
    screenshots:false,allowInsecureHttp:false,streaming:false};
}
export function modelProviderPreviewFixture(builtinsOnly=false):ModelProviderPreviewFixture {
  let seq=0,requests=0;
  const memory=(initial='')=>{let raw=initial;return{read:async()=>raw,write:async(v:string)=>{raw=v;}};};
  const defaultBuiltin=BUILTIN_PROVIDERS.find(p=>p.id===PREVIEW_MOVED_PROVIDER_ID)!;
  const moved:ModelProfile={...defaultBuiltin,baseUrl:PREVIEW_MOVED_ADDRESS,secretRef:fixtureSecretRef,
    model:'fixture-model',models:['fixture-model'],metadata:[],screenshots:false,systemPrompt:''};
  const alpha=profile('provider41-alpha','Fixture Alpha',true,'https://alpha.invalid/v1');
  const beta=profile('provider41-beta','Fixture Beta',true,'https://beta.invalid/v1');
  const disabled=profile('provider41-disabled','Fixture Disabled',false,'https://disabled.invalid/v1');
  let metadata=builtinsOnly?'':JSON.stringify({selectedId:alpha.id,profiles:[alpha,beta,moved,disabled]});
  const secrets=new Map<string,string>(builtinsOnly?[]:[[fixtureSecretRef,fixtureSecret]]);
  const profiles=new ProfileRepository({read:async()=>metadata,write:async(v:string)=>{metadata=v;}},{
    async get(alias){const value=secrets.get(alias);if(value===undefined)throw Error('Synthetic secure value absent');return value;},
    async put(alias,value){secrets.set(alias,value);},async remove(alias){secrets.delete(alias);}
  },()=> 'provider41-'+(++seq));
  let controller:FoundationController;
  const chats=new ConversationRepository(memory(),()=> 'chat41-'+(++seq),Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(memory());
  const reject=async():Promise<string>=>{requests++;throw Error('Provider preview forbids all requests');};
  const transport=():HttpTransport=>({post:reject,get:reject,cancel(){}});
  controller=new FoundationController({profiles,chats,drafts,transport,uuid:()=> 'run41-'+(++seq),
    load:async()=>{await profiles.load();if(builtinsOnly)await profiles.ensureBuiltInsMerged(PANG_CATALOG_REVISION);await chats.load();await drafts.load();}});
  return {controller,profiles,requestCount:()=>requests,hasStoredFixtureKey:()=>secrets.has(fixtureSecretRef),metadata:()=>metadata};
}
