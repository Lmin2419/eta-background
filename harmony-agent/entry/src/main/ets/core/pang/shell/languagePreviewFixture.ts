// Dedicated own-app settings Previewer only. This is a memory preference port
// that emits regional tags, not a real system locale change or ResourceManager test.
import { ConversationRepository } from '../../conversations';
import { DraftRepository } from '../../drafts';
import { ProfileRepository } from '../../profiles';
import { FoundationController } from '../../foundation/controller';
import { HttpTransport } from '../../model';

class LanguageFixtureMemory {
  constructor(private raw:string=''){}
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{this.raw=value;}
}

export interface LanguagePreviewFixture {
  controller:FoundationController;
  requestedLanguage:()=>string;
  writes:()=>number;
  transportAttempts:()=>number;
}

export function createLanguagePreviewFixture():LanguagePreviewFixture {
  let counter=0,writes=0,calls=0,requested='',language='zh-Hant-TW';
  const id=()=> 'language-preview-'+String(++counter);
  const profiles=new ProfileRepository(new LanguageFixtureMemory(),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  let controller:FoundationController;
  const chats=new ConversationRepository(new LanguageFixtureMemory(),id,Date.now,()=>controller?.changed(),2);
  const drafts=new DraftRepository(new LanguageFixtureMemory());
  const transport=():HttpTransport=>({
    cancel:()=>{},
    get:async()=>{calls++;throw Error('Language preview has no external service');},
    post:async()=>{calls++;throw Error('Language preview has no external service');},
    stream:async()=>{calls++;throw Error('Language preview has no external service');}
  });
  controller=new FoundationController({chats,profiles,drafts,uuid:id,transport,
    language:()=>language,setLanguage:(value:string)=>{
      if(value!=='default'&&value!=='en'&&value!=='zh-Hans'&&value!=='zh-Hant')throw Error('Unexpected language');
      writes++;requested=value;
      language=value==='en'?'en-US':value==='zh-Hans'?'zh-Hans-CN':value==='zh-Hant'?'zh-Hant-TW':value;
    },
    load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  return {controller,requestedLanguage:()=>requested,writes:()=>writes,transportAttempts:()=>calls};
}
