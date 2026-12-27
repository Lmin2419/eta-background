// Public CoreFileKit DocumentViewPicker supplies a temporary read-only URI grant.
// https://github.com/openharmony/docs/blob/master/en/application-dev/file-management/select-user-file.md
// No path conversion, remote fetch, directory permission, persistence or logs.
import { common } from '@kit.AbilityKit';
import { fileIo, fileUri, picker } from '@kit.CoreFileKit';
import { SelectedTextHandle, SelectedTextPickerPort, SelectedTextStamp, textMime } from '../../../core/pang/media/selectedTextPicker';
let closeFailed:boolean=false;
class ChosenTextDocument implements SelectedTextHandle {
  constructor(readonly name:string,private file:fileIo.File){}
  async stat():Promise<SelectedTextStamp>{
    const s=await fileIo.stat(this.file.fd);
    return {regular:s.isFile(),size:s.size,ino:s.ino,mtime:s.mtime,ctime:s.ctime};
  }
  async read(buffer:ArrayBuffer,offset:number):Promise<number>{return fileIo.read(this.file.fd,buffer,{offset});}
  async close():Promise<void>{
    try{await fileIo.close(this.file);}catch(_){closeFailed=true;throw new Error('selected document close failed');}
  }
}
export class SelectedTextDocumentPicker implements SelectedTextPickerPort {
  constructor(private context:common.UIAbilityContext){}
  async selectOpen(stillCurrent:()=>boolean):Promise<SelectedTextHandle|null>{
    if(!stillCurrent())return null;
    if(closeFailed)throw new Error('selected document reader unavailable');
    const options=new picker.DocumentSelectOptions();
    options.maxSelectNumber=1;
    options.fileSuffixFilters=['.txt','.md'];
    const selected=await new picker.DocumentViewPicker(this.context).select(options);
    if(!stillCurrent()||selected.length===0)return null;
    if(selected.length!==1||!selected[0].startsWith('file://'))throw new Error('invalid selection');
    // The picker supplies no provider MIME. Restrict the actual returned name
    // to the supported MIME mapping, then require complete strict UTF-8 bytes.
    const name=new fileUri.FileUri(selected[0]).name;
    if(!textMime(name))throw new Error('unsupported selection');
    return new ChosenTextDocument(name,await fileIo.open(selected[0],fileIo.OpenMode.READ_ONLY|fileIo.OpenMode.NOFOLLOW|fileIo.OpenMode.NONBLOCK));
  }
}
