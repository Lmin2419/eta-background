// Dedicated preview-only repository. No model transport exists in this fixture.
import {ConversationDocument,ConversationRepository} from '../../conversations';
class ProjectPreviewMemory {private raw:string='';async read():Promise<string>{return this.raw;}async write(value:string):Promise<void>{this.raw=value;}}
export class ProjectHubPreviewFixture {
 private seq:number=0;
 private tick:number=1;
 private storage:ProjectPreviewMemory=new ProjectPreviewMemory();
 private repo:ConversationRepository=new ConversationRepository(this.storage,()=>`project-preview-${++this.seq}`,()=>++this.tick);
 private ready:boolean=false;
 async initialize():Promise<void>{if(this.ready)return;this.repo.useEtaEmptyConversationPolicy();await this.repo.load();const p=await this.repo.createLocalProject('工作');const chat=await this.repo.create();const turn=await this.repo.begin(chat,'季度复盘提纲','local synthetic','','chat');await this.repo.finish(chat,turn.turnId,'completed','synthetic fixture response');await this.repo.moveLocalConversation(chat,p);this.ready=true;}
 snapshot():ConversationDocument|null{return this.ready?this.repo.snapshot():null;}
 async create(name:string):Promise<boolean>{if(!this.ready)return false;await this.repo.createLocalProject(name);return true;}
 async rename(id:string,name:string):Promise<boolean>{if(!this.ready)return false;await this.repo.renameLocalProject(id,name);return this.repo.snapshot().projects?.some(p=>p.id===id&&p.name===name.trim())===true;}
 async move(id:string,projectId:string|null):Promise<boolean>{if(!this.ready)return false;await this.repo.moveLocalConversation(id,projectId);return (this.repo.get(id)?.projectId??null)===projectId;}
 async select(id:string):Promise<boolean>{if(!this.ready)return false;await this.repo.select(id);return this.repo.selectedId===id;}
}
