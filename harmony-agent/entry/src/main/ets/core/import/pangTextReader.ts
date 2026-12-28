// Android EtaBackupJsonStreams.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { JsonObject, object } from '../eta/protocol/providerTypes';
import { BackupJsonStream } from '../pang/data/backupJsonStream';
import { MAX_BACKUP_BYTES } from '../pang/data/backupEncryption';
import { ImportTextPreview, previewPangRows } from './conversationPreview';
import { textPreviewPages } from './localConversationImport';

function invalid():never { throw Error('INVALID_BACKUP'); }

/** Text-only append from a user-selected Android v6 JSON document.
 * Do not retain tool bodies, attachments, credentials or hidden state.
 * Owners may occur after their messages. Validate all relations at EOF,
 * before exposing any selectable page, even if earlier rows look valid. */
export class PangTextReader {
  private conversations:JsonObject[]=[];
  private messages:JsonObject[]=[];
  private format:unknown;
  private schema:unknown;
  private bytes=0;
  private stream=new BackupJsonStream(async(key,value,inRoles)=>{
    if(inRoles)return;
    if(key==='format')this.format=value;
    if(key==='schemaVersion')this.schema=value;
    if(key!=='conversations'&&key!=='messages')return;
    const row=object(value)||invalid();
    if(key==='conversations'){
      this.conversations.push({id:row.id,title:row.title,deleted_at:row.deleted_at});
    }else{
      const content=row.type==='user'||row.type==='assistant'?row.content:undefined;
      this.messages.push({id:row.id,conversationId:row.conversationId,sortIndex:row.sortIndex,type:row.type,content});
    }
  });

  async feed(part:string,bytes:number):Promise<void>{
    if(!Number.isSafeInteger(bytes)||bytes<=0||bytes>MAX_BACKUP_BYTES-this.bytes)invalid();
    this.bytes+=bytes;
    await this.stream.feed(part);
  }

  pages():ImportTextPreview[]{
    this.stream.finish();
    if(!this.stream.hasField('conversations')||!this.stream.hasField('messages'))invalid();
    const preview=previewPangRows(this.format,this.schema,this.conversations,this.messages);
    this.conversations=[];this.messages=[];
    return textPreviewPages(preview);
  }
}
