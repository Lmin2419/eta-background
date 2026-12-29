// Dedicated synthetic memory preview only; never imported by production.
// The full homepage uses an empty instance. It exercises the actual controller/repository.
import { ConversationRepository } from '../conversations';
import { DraftRepository } from '../drafts';
import { ProfileRepository } from '../profiles';
import { AgentMemoryRepository, MemoryStorage } from '../eta/memory/agentMemoryRepository';
import { FoundationController } from './controller';
import { HttpTransport } from '../model';
class MemoryPreviewStorage implements MemoryStorage {
  constructor(private raw:string=''){}
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{this.raw=value;}
}
async function fixtureRevision(content:string):Promise<string>{
  // Synthetic deterministic revision only (not a cryptographic hash).
  let value=0;
  for(let i=0;i<content.length;i++)value=(Math.imul(value,31)+content.charCodeAt(i))|0;
  return 'synthetic-'+String(content.length)+'-'+String(value);
}
export function previewMemoryRepository(seed:string=''):AgentMemoryRepository{
  return new AgentMemoryRepository(new MemoryPreviewStorage(seed),fixtureRevision,new MemoryPreviewStorage());
}
export function localMemoryPreviewController(seed:string=''):FoundationController{
  let sequence=0;
  const id=()=> 'memory-preview-'+String(++sequence);
  const memory=previewMemoryRepository(seed);
  const drafts=new DraftRepository(new MemoryPreviewStorage());
  const profiles=new ProfileRepository(new MemoryPreviewStorage(),{put:async()=>{},get:async()=>'',remove:async()=>{}},id);
  let controller:FoundationController;
  const chats=new ConversationRepository(new MemoryPreviewStorage(),id,Date.now,()=>controller?.changed(),2);
  const transport=():HttpTransport=>({
    cancel:()=>{},
    post:async()=>{throw Error('Synthetic memory preview: all model requests are disabled');},
    get:async()=>{throw Error('Synthetic memory preview: all model requests are disabled');},
    stream:async()=>{throw Error('Synthetic memory preview: all model requests are disabled');}
  });
  controller=new FoundationController({chats,profiles,drafts,memory,uuid:id,transport,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  return controller;
}
