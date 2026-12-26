// Independent Previewer-only local repository fixture. No model transport or production entry.
import {ConversationDocument,ConversationRepository} from '../../conversations';
class ArchivePreviewMemory {private raw:string='';async read():Promise<string>{return this.raw;}async write(value:string):Promise<void>{this.raw=value;}}
export class ProjectHubArchivePreviewFixture {
 private seq:number=0;
 private tick:number=1;
 private storage:ArchivePreviewMemory=new ArchivePreviewMemory();
 private repo:ConversationRepository=new ConversationRepository(this.storage,()=>`archive-preview-${++this.seq}`,()=>++this.tick);
 private ready:boolean=false;
 private async chat(title:string,projectId:string):Promise<string>{const id=await this.repo.create();const turn=await this.repo.begin(id,title,'local synthetic','','chat');await this.repo.finish(id,turn.turnId,'completed','synthetic fixture response');await this.repo.moveLocalConversation(id,projectId);return id;}
 async initialize():Promise<void>{if(this.ready)return;this.repo.useEtaEmptyConversationPolicy();await this.repo.load();const p=await this.repo.createLocalProject('work local');await this.repo.createLocalProject('reading local');const a=await this.chat('active synthetic',p);const b=await this.chat('archived synthetic',p);await this.repo.setListFlag(b,'archived',true);await this.repo.select(a);this.ready=true;}
 snapshot():ConversationDocument|null{return this.ready?this.repo.snapshot():null;}
 async create(name:string):Promise<boolean>{if(!this.ready)return false;const id=await this.repo.createLocalProject(name);return this.repo.snapshot().projects?.some(p=>p.id===id)===true;}
 async rename(id:string,name:string):Promise<boolean>{if(!this.ready)return false;await this.repo.renameLocalProject(id,name);return this.repo.snapshot().projects?.some(p=>p.id===id&&p.name===name.trim())===true;}
 async move(id:string,projectId:string|null):Promise<boolean>{if(!this.ready)return false;await this.repo.moveLocalConversation(id,projectId);return (this.repo.get(id)?.projectId??null)===projectId;}
 async select(id:string):Promise<boolean>{if(!this.ready)return false;await this.repo.select(id);return this.repo.selectedId===id;}
}
