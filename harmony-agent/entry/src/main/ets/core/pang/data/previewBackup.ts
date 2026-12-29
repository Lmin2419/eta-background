// FoundationPreview only. No picker, filesystem, credentials or network access.
// Uses the same v6 codec and installation checks as a user-selected local file.
import type { ProfileStorage, SecretStorage } from '../../profiles';
import { externalChatPages } from '../../import/externalChatArchive';
import { ETA_TEXT_IMPORT } from '../../conversations';
import { PangTextReader } from '../../import/pangTextReader';
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { BackupPort, installAndroidBackup, writeAndroidBackup } from './androidBackup';

export function previewBackup(chats:ProfileStorage,profiles:ProfileStorage,drafts:ProfileStorage):BackupPort{
  // A truncated initial sample exercises the error path before the first
  // export. Subsequent selections reopen exactly the last exported document.
  let externalAttempt=0;
  let file='{',selected:Uint8Array|undefined;
  const values=new Map<string,string>();
  const secrets:SecretStorage={async get(k){return values.get(k)||'';},async put(k,v){values.set(k,v);},async remove(k){values.delete(k);}};
  return {
    protectedExport:false,
    async previewExternalDocument(){
      // Preview-only document provider. Use production framing, identity, selection and commit.
      const rows=[
        {id:'first',title:'Trail map',create_time:1704067200,current_node:'q',mapping:{q:{parent:null,
          message:{author:{role:'user'},content:{content_type:'text',parts:['Choose a trail']}}}}},
        {uuid:'second',name:'Packing list',created_at:'2025-04-12T00:00:00Z',
          chat_messages:[{sender:'human',text:'What shall I bring?'},{sender:'assistant',text:'A warm jacket'}]},
        {unrecognized:true}
      ];
      if(++externalAttempt>=4){
        // ExternalChatPreview39Test.pickerListIsReadable
        const names=['周末去哪玩','旧电脑怎么清理','帮我改一封请假邮件','冰箱里还剩什么能做',
          '一个特别长的标题用来看它在一行里怎么收尾不会把右边的勾挤掉'];
        const fixture=Array.from({length:14},(_,n)=>({
          uuid:'chat-'+(n+1),name:names[(n+1)%names.length],updated_at:'2025-11-'+(11+n)+'T08:00:00Z',
          chat_messages:Array.from({length:n+1},(_,i)=>({sender:i%2?'assistant':'human',text:'synthetic '+(i+1)}))
        }));
        return externalChatPages(JSON.stringify(fixture),'auto',ETA_TEXT_IMPORT);
      }
      return externalChatPages(externalAttempt===1?'[{"unknown":true}]':JSON.stringify(rows),'auto',ETA_TEXT_IMPORT);
    },
    async previewTextDocument(){
      // The text importer and full restore share one selected file. Give
      // the same bytes to the production v6 reader, including invalid input.
      const reader=new PangTextReader();
      await reader.feed(file,utf8Size(file));
      return reader.pages();
    },
    async choose(){
      selected=new Uint8Array(file.slice(0,8).split('').map(c=>c.charCodeAt(0)));
      return selected;
    },
    async open(bytes){
      if(bytes!==selected)throw Error('BACKUP_CHANGED');
      return file;
    },
    async save(document,models,password,children){
      if(password)throw Error('BACKUP_UNAVAILABLE');
      file=await writeAndroidBackup(document,models,'',[],secrets,Date.now(),undefined,children);
      selected=undefined;
      return true;
    },
    async apply(plan){
      await installAndroidBackup(plan,secrets,async rows=>{
        await chats.write(JSON.stringify(rows.chats));
        await profiles.write(rows.profiles);
        await drafts.write(JSON.stringify({version:1,messages:[],providers:[]}));
      });
    }
  };
}
