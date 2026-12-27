// Dedicated preview-only synthetic state; excluded from production routes.
// Uses actual repository/controller/capability APIs. No request can leave the fixture.
import { FoundationController } from '../../foundation/controller';
import { ConversationRepository } from '../../conversations';
import { DraftRepository } from '../../drafts';
import { ProfileRepository } from '../../profiles';
import { HttpTransport } from '../../model';

export interface ModelPickerPreviewFixture {
  controller:FoundationController;
  requestCount:()=>number;
}
export function modelPickerPreviewFixture():ModelPickerPreviewFixture {
  let next=0,requests=0;
  const memory=(initial='')=>{let raw=initial;return{read:async()=>raw,write:async(value:string)=>{raw=value;}};};
  const syntheticProfile={id:'model41-preview',name:'Fixture provider',baseUrl:'https://example.invalid/v1',
    protocol:'responses',model:'fixture-reasoning',models:['fixture-reasoning','fixture-small'],screenshots:false,
    allowInsecureHttp:false,metadata:[
      {id:'fixture-reasoning',name:'Example Model',source:'custom',vision:true,reasoning:true,toolCall:true,
        reasoningCapabilities:{supportedEfforts:['low','medium','high'],defaultEffort:'medium',canDisable:true}},
      {id:'fixture-small',name:'Small Model',source:'custom',vision:false,reasoning:false,toolCall:false}
    ]};
  const profiles=new ProfileRepository(memory(JSON.stringify({selectedId:syntheticProfile.id,profiles:[syntheticProfile]})),
    {async get(){throw Error('Preview has no secrets');},async put(){throw Error('Preview has no secrets');},async remove(){throw Error('Preview has no secrets');}},()=>String(++next));
  let controller:FoundationController;
  const chats=new ConversationRepository(memory(),()=>String(++next),Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(memory());
  const reject=async():Promise<string>=>{requests++;throw Error('Preview has no model requests');};
  const transport=():HttpTransport=>({post:reject,get:reject,cancel(){}});
  controller=new FoundationController({chats,profiles,drafts,transport,uuid:()=>String(++next),
    load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  return {controller,requestCount:()=>requests};
}
