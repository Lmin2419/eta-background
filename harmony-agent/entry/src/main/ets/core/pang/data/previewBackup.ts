// FoundationPreview only. No picker, filesystem, credentials or network access.
// Uses the same v6 codec and installation checks as a user-selected local file.
import type { ProfileStorage, SecretStorage } from '../../profiles';
import { PangTextReader } from '../../import/pangTextReader';
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { BackupPort, installAndroidBackup, writeAndroidBackup } from './androidBackup';

export function previewBackup(chats:ProfileStorage,profiles:ProfileStorage,drafts:ProfileStorage):BackupPort{
  // A truncated initial sample exercises the error path before the first
  // export. Subsequent selections reopen exactly the last exported document.
  let file='{',selected:Uint8Array|undefined;
  const values=new Map<string,string>();
  const secrets:SecretStorage={async get(k){return values.get(k)||'';},async put(k,v){values.set(k,v);},async remove(k){values.delete(k);}};
  return {
    protectedExport:false,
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
