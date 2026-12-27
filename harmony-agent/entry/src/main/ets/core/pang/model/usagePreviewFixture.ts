// Own test-only read-only usage fixture; no production route or model/transport dependency.
import { ConversationRepository, ConversationDocument, ChatTurn } from '../../conversations';
import { TokenUsage } from '../../usage';

export type UsageFixtureKind='empty'|'recorded'|'large';
export const USAGE_FIXTURE_DATE=new Date(2026,11,25,16).getTime();
function turn(id:string,daysAgo:number,model:string,usage?:TokenUsage):ChatTurn{
  return {id,request:'fixture',reply:'fixture',status:'completed',mode:'chat',modelLabel:model,
    startedAt:new Date(2026,11,25-daysAgo,12).getTime(),steps:[],notice:'',...(usage?{usage}:{})};
}
export function usagePreviewDocument(kind:UsageFixtureKind):ConversationDocument{
  if(kind==='empty')return {version:1,selectedId:'',conversations:[]};
  if(kind==='large')return {version:1,selectedId:'usage43-large',conversations:[{
    id:'usage43-large',title:'Large fixture',createdAt:USAGE_FIXTURE_DATE,updatedAt:USAGE_FIXTURE_DATE,
    profileId:'usage43-fixture',mode:'chat',turns:[
      turn('usage43-earlier',3,'Example Model',{input:9999,output:0,total:9999}),
      turn('usage43-unknown',2,''),
      turn('usage43-zero',1,'Example Model',{input:0,output:0,total:0}),
      turn('usage43-large',0,'Example Model',{input:1234567,output:123456,total:1358023})
    ]
  }]};
  return {version:1,selectedId:'usage41-chat',conversations:[{
    id:'usage41-chat',title:'Fixture',createdAt:USAGE_FIXTURE_DATE,updatedAt:USAGE_FIXTURE_DATE,
    profileId:'usage41-fixture',mode:'chat',turns:[
      turn('usage41-old',3,'Example Model',{input:48,output:12,total:60}),
      turn('usage41-unknown',2,''),
      turn('usage41-zero',1,'Example Model',{input:0,output:0,total:0}),
      turn('usage41-first',0,'Example Model',{input:12,output:3,total:15}),
      turn('usage41-second',0,'Example Model',{input:12,output:3,total:15})
    ]
  }]};
}
export interface UsagePreviewFixture {
  load():Promise<void>;
  readSnapshot():ConversationDocument|null;
  readCount():number;
  unchanged():boolean;
  writeCount():number;
}
/** A genuine retained ConversationRepository loads one bounded synthetic local document.
 * All usage is read through its snapshot; no send/start/annotation, no network or credentials. */
export function usagePreviewFixture(kind:UsageFixtureKind):UsagePreviewFixture{
  const original=JSON.stringify(usagePreviewDocument(kind));
  let stored=original,baseline='',reads=0,writes=0,loaded=false;
  const repository=new ConversationRepository({
    read:async()=>stored,write:async(value:string)=>{writes++;stored=value;}
  },()=>{throw Error('Read-only usage fixture cannot create records');},()=>USAGE_FIXTURE_DATE);
  return {
    async load(){await repository.load();baseline=JSON.stringify(repository.snapshot());loaded=true;},
    readSnapshot(){if(!loaded)return null;reads++;return repository.snapshot();},
    readCount:()=>reads,
    unchanged:()=>loaded&&stored===original&&JSON.stringify(repository.snapshot())===baseline,
    writeCount:()=>writes
  };
}
