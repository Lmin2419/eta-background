// Android EtaBackupValidation.kt @ bc970716 accepts any nonblank unique
// chat, message, project and provider IDs. A local ID is also an attachment directory
// name or a component of a database key. Translate only incompatible IDs.
import { JsonObject, object, array } from '../../eta/protocol/providerTypes';

class LocalIds {
  private names=new Map<string,string>();
  private used=new Set<string>();
  private sequence=0;
  constructor(private prefix:string,private directory=false){}
  local(raw:unknown):unknown{
    // Keep invalid data invalid. The caller applies the usual validation,
    // including duplicate, dangling reference and missing field checks.
    if(typeof raw!=='string'||!raw.trim())return raw;
    // Ordinary Android UUIDs can never conflict with the generated prefix.
    // Do not build a second in-memory index of all ordinary message IDs.
    const valid=this.directory?/^[A-Za-z0-9_-]{1,128}$/.test(raw):raw.length<=128;
    if(valid&&!raw.startsWith(this.prefix))return raw;
    const known=this.names.get(raw);
    if(known)return known;
    let name=raw;
    if(!valid||this.used.has(name)){
      do{name=this.prefix+(++this.sequence);}while(this.used.has(name));
    }
    this.names.set(raw,name);
    this.used.add(name);
    return name;
  }
}

/** One mapping per restore. A reference can arrive before the source row,
 * including when the messages precede all conversation headers. */
export class BackupRecordIds {
  private chats=new LocalIds('restored_chat_',true);
  private projects=new LocalIds('restored_project_');
  private messages=new LocalIds('restored_message_');
  private providers=new LocalIds('restored_provider_');
  messageId(raw:string):string{return this.messages.local(raw) as string;}
  translate(key:string,row:JsonObject):void{
    switch(key){
      case 'providers':{
        const provider=object(row.provider);
        if(provider)provider.id=this.providers.local(provider.id);
        for(const raw of array(row.models)){
          const model=object(raw);
          if(model)model.providerId=this.providers.local(model.providerId);
        }
        break;
      }
      case 'header':
        if(row.selectedProviderId!=null)row.selectedProviderId=this.providers.local(row.selectedProviderId);
        break;
      case 'conversationGroups':row.id=this.projects.local(row.id);break;
      case 'conversations':
        row.id=this.chats.local(row.id);
        if(row.group_id!=null)row.group_id=this.projects.local(row.group_id);
        break;
      case 'messages':
        // The marker is not a standalone local key. Translate its paired user
        // id even if a long Android id had to be shortened on import.
        if(typeof row.id==='string'&&row.id.startsWith('offline37-')&&row.content==='marker'&&
          typeof row.type==='string'&&row.type.toLowerCase()==='system_notice'){
          row.id='offline37-'+this.messageId(row.id.slice('offline37-'.length));
        }else row.id=this.messages.local(row.id);
        row.conversationId=this.chats.local(row.conversationId);
        break;
      case 'contextCheckpoints':row.conversationId=this.chats.local(row.conversationId);break;
      case 'conversationState':row.selectedConversationId=this.chats.local(row.selectedConversationId);break;
    }
  }
}
