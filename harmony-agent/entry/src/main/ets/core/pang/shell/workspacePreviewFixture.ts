// Dedicated own-app workspace candidate fixture: memory only, no external
// request, no physical device or hidden feature activation.
import { ConversationDocument, ConversationRepository } from '../../conversations';
import { DraftRepository } from '../../drafts';
import { ProfileRepository } from '../../profiles';
import { FoundationController } from '../../foundation/controller';
import { HttpTransport } from '../../model';

class WorkspaceFixtureMemory {
  constructor(private raw:string='',private written:()=>Promise<void>=async()=>{}){}
  async read():Promise<string>{return this.raw;}
  async write(value:string):Promise<void>{this.raw=value;await this.written();}
}
export interface WorkspacePreviewFixture {
  controller:FoundationController;
  nextDetailMount:()=>number;
  transportAttempts:()=>number;
  persistedDraftText:()=>string;
  subscribePersistedDraft:(listener:()=>void)=>(()=>void);
}
export function createWorkspacePreviewFixture():WorkspacePreviewFixture {
  let counter=0,calls=0,mounts=0;
  let persistedDraft='';
  const draftListeners=new Set<()=>void>();
  const id=()=> 'workspace-preview-'+String(++counter);
  const profiles=new ProfileRepository(new WorkspaceFixtureMemory(JSON.stringify({selectedId:'workspace-profile',profiles:[{
    id:'workspace-profile',name:'示例模型服务',baseUrl:'https://fixture.invalid/v1',model:'示例模型',models:['示例模型'],
    streaming:true,screenshots:false,allowInsecureHttp:false
  }]})),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  const now=Date.UTC(2026,11,25);
  const document:ConversationDocument={version:1,selectedId:'workspace-selected',conversations:[
    {id:'workspace-selected',title:'Workspace fixture selected',createdAt:now,updatedAt:now,profileId:'workspace-profile',mode:'chat',manualTitle:true,turns:[{id:'workspace-selected-run',request:'Saved workspace question',reply:'Saved workspace answer',status:'completed',mode:'chat',modelLabel:'示例模型',startedAt:now,endedAt:now+1,steps:[],notice:''}]},
    {id:'workspace-other',title:'Workspace fixture archived example',createdAt:now,updatedAt:now-1000,profileId:'workspace-profile',mode:'chat',
      manualTitle:true,archived:true,turns:[{id:'workspace-archive-run',request:'Archived workspace question',reply:'Archived workspace answer',status:'completed',mode:'chat',modelLabel:'示例模型',startedAt:now-1000,endedAt:now-999,steps:[],notice:''}]}
  ]};
  let controller:FoundationController;
  const chats=new ConversationRepository(new WorkspaceFixtureMemory(JSON.stringify(document)),id,Date.now,()=>controller?.changed(),2);
  // The production composer intentionally does not notify the shell every
  // keystroke. Its existing delayed flush writes this memory storage normally.
  // Observe that write by reading a fresh repository back from the same storage;
  // do not echo the expected fixture text, and do not call controller.changed().
  const draftStorage=new WorkspaceFixtureMemory('',async()=>{
    const readback=new DraftRepository(draftStorage);
    await readback.load();
    persistedDraft=readback.message(chats.selectedId).text;
    for(const listener of draftListeners)listener();
  });
  const drafts=new DraftRepository(draftStorage);
  const transport=():HttpTransport=>({
    cancel:()=>{},
    get:async()=>{calls++;throw Error('Workspace preview has no external service');},
    post:async()=>{calls++;throw Error('Workspace preview has no external service');},
    stream:async()=>{calls++;throw Error('Workspace preview has no external service');}
  });
  controller=new FoundationController({chats,profiles,drafts,uuid:id,transport,
    load:async()=>{await profiles.load();await chats.load();await drafts.load();}});
  return {controller,nextDetailMount:()=>++mounts,transportAttempts:()=>calls,persistedDraftText:()=>persistedDraft,
    subscribePersistedDraft:(listener:()=>void)=>{draftListeners.add(listener);return ()=>{draftListeners.delete(listener);};}};
}
