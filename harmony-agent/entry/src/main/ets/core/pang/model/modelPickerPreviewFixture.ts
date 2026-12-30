// Dedicated preview-only synthetic state; excluded from production routes.
// Uses actual repository/controller/capability APIs. No request can leave the fixture.
import { FoundationController } from '../../foundation/controller';
import { ConversationRepository, MAX_ACTIVE_CHAT_RUNS } from '../../conversations';
import { RuntimePreferencesRepository } from '../../eta/runtimePreferences';
import { AppearanceSettingsRepository } from '../../eta/appearanceSettings';
import { DraftRepository } from '../../drafts';
import { ProfileRepository } from '../../profiles';
import { HttpTransport } from '../../model';
import { ModelPresetRepository } from './modelPresets';

export interface ModelPickerPreviewFixture {
  controller:FoundationController;
  requestCount:()=>number;
  rejectNextPresetRead:()=>void;
}
export function modelPickerPreviewFixture(many=false):ModelPickerPreviewFixture {
  let next=0,requests=0;
  const memory=(initial='')=>{let raw=initial;return{read:async()=>raw,write:async(value:string)=>{raw=value;}};};
  const syntheticProfile={id:'model41-preview',name:'Fixture provider',baseUrl:'https://example.invalid/v1',
    protocol:'responses',model:'fixture-reasoning',models:['fixture-reasoning','fixture-small'],screenshots:false,
    allowInsecureHttp:false,metadata:[
      {id:'fixture-reasoning',name:'Example Model',source:'custom',vision:true,reasoning:true,toolCall:true,
        reasoningCapabilities:{supportedEfforts:['low','medium','high'],defaultEffort:'medium',canDisable:true}},
      {id:'fixture-small',name:'Small Model',source:'custom',vision:false,reasoning:false,toolCall:false}
    ]};
  const sourceProfiles=many?[{...syntheticProfile,models:[...syntheticProfile.models,'fixture-a','fixture-b','fixture-c','fixture-d','fixture-e','fixture-f']},
    {id:'model41-second',name:'Second provider',baseUrl:'https://second.example.invalid/v1',protocol:'chat_completions',
      model:'fixture-extra',models:['fixture-extra'],screenshots:false,allowInsecureHttp:false}]:[syntheticProfile];
  const profiles=new ProfileRepository(memory(JSON.stringify({selectedId:syntheticProfile.id,profiles:sourceProfiles})),
    {async get(){throw Error('Preview has no secrets');},async put(){throw Error('Preview has no secrets');},async remove(){throw Error('Preview has no secrets');}},()=>String(++next));
  let controller:FoundationController;
  const chats=new ConversationRepository(memory(),()=>String(++next),Date.now,()=>controller?.changed(),MAX_ACTIVE_CHAT_RUNS);
  const drafts=new DraftRepository(memory());
  const reject=async():Promise<string>=>{requests++;throw Error('Preview has no model requests');};
  const transport=():HttpTransport=>({post:reject,get:reject,cancel(){}});
  const runtimePreferences=new RuntimePreferencesRepository(memory(),()=>controller.changed());
  const appearance=new AppearanceSettingsRepository(memory(),{apply:async()=>{}},()=>controller.changed());
  let rejectPreset=false;
  const presets=memory(JSON.stringify({version:1,presets:[{
    id:'fixture-preset',name:'Fixture preset',profileId:'model41-preview',modelId:'fixture-reasoning',effort:'medium'}]}));
  const presetStore=new ModelPresetRepository({
    async read(){if(rejectPreset){rejectPreset=false;throw Error('Preview preset storage unavailable');}return presets.read();},
    write:presets.write
  },()=>String(++next));
  controller=new FoundationController({chats,profiles,drafts,transport,runtimePreferences,appearance,
    ...(many?{modelPresets:presetStore}:{}),
    uuid:()=>String(++next),
    load:async()=>{await profiles.load();await chats.load();await drafts.load();await runtimePreferences.load();await appearance.load();}});
  return {controller,requestCount:()=>requests,rejectNextPresetRead:()=>{rejectPreset=true;}};
}
