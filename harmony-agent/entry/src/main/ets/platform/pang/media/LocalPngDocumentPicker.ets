// Only the current user-selected local Download URI; no path conversion or fallback.
// OpenHarmony 6.0 public FileUri, DocumentViewPicker and CoreFileKit FileIO APIs.
import { common } from '@kit.AbilityKit';
import { fileIo, fileUri, picker } from '@kit.CoreFileKit';
import { LocalPngPickerPort,LocalPngHandle,LocalPngStamp } from '../../../core/pang/media/localPngPicker';
// A failed close is an uncertain outstanding FD. No more reads in this app process.
let readQuarantined:boolean=false;
class SelectedLocalReadHandle implements LocalPngHandle {
  constructor(private file:fileIo.File){}
  async stat():Promise<LocalPngStamp>{
    const s=await fileIo.stat(this.file.fd);
    return {regular:s.isFile(),localOnly:s.location===fileIo.LocationType.LOCAL,ino:s.ino,size:s.size,mtime:s.mtime,ctime:s.ctime,mtimeNs:s.mtimeNs,ctimeNs:s.ctimeNs};
  }
  async read(buffer:ArrayBuffer):Promise<number>{return fileIo.read(this.file.fd,buffer);}
  async close():Promise<void>{try{await fileIo.close(this.file);}catch(_){readQuarantined=true;throw new Error('Selected image close failed');}}
}
export class LocalPngDocumentPicker implements LocalPngPickerPort {
  constructor(private context:common.UIAbilityContext){}
  async select():Promise<string[]>{const options=new picker.DocumentSelectOptions();options.maxSelectNumber=1;options.fileSuffixFilters=['.png'];return new picker.DocumentViewPicker(this.context).select(options);}
  isRemote(uri:string):boolean{return new fileUri.FileUri(uri).isRemoteUri();}
  async canReadLocal(uri:string):Promise<boolean>{
    // The official LOCAL overload documents an application sandbox path;
    // its support for the actual selected URI must be verified on-device.
    // If unsupported, false or exception rejects. Never translate to a path.
    if(readQuarantined)return false;
    return fileIo.access(uri,fileIo.AccessModeType.READ,fileIo.AccessFlagType.LOCAL);
  }
  async openReadOnly(uri:string):Promise<LocalPngHandle>{if(readQuarantined)throw new Error('Selected image reader unavailable');return new SelectedLocalReadHandle(await fileIo.open(uri,fileIo.OpenMode.READ_ONLY|fileIo.OpenMode.NOFOLLOW|fileIo.OpenMode.NONBLOCK));}
}
