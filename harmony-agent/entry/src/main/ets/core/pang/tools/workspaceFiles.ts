// Ported from ui/app/WorkspaceFileStore.kt and ui/screens/terminal/WorkspaceScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { WORKSPACE_EDIT_BYTES,safeWorkspaceName,WorkspaceBackend,WorkspaceFile,withWorkspaceMutation } from '../../workspace';

export interface WorkspaceTransfers {
  importFiles:()=>Promise<string[]>;
  exportFile:(name:string)=>Promise<boolean>;
}
export interface WorkspaceEdit { name:string; text:string; original:string|null }
function ordinaryName(value:string):string{
  const name=safeWorkspaceName(value);
  if(name!==name.trim()||/^MEMORY(?:-role-.*)?\.md$/i.test(name))throw Error('Reserved workspace name');
  return name;
}
export function workspaceText(name:string):boolean{
  return /\.(txt|md|json|csv|tsv|ts|js|py|html|css|xml|yaml|yml|log)$/i.test(name);
}
function sameFile(file:WorkspaceFile,item:WorkspaceFile):boolean{
  return file.name===item.name&&file.size===item.size&&file.modifiedAt===item.modifiedAt;
}

export class WorkspaceFiles{
  constructor(private files:WorkspaceBackend,private transfers:WorkspaceTransfers){}
  async list():Promise<WorkspaceFile[]>{
    return (await this.files.list()).filter(f=>{
      try{ordinaryName(f.name);return true;}catch(_){return false;}
    }).sort((a,b)=>a.name.toLocaleLowerCase().localeCompare(b.name.toLocaleLowerCase()));
  }
  private async verify(file:WorkspaceFile):Promise<string>{
    const name=ordinaryName(file.name);
    if(!(await this.list()).some(f=>sameFile(f,file)))throw Error('Workspace entry changed');
    return name;
  }
  async edit(file:WorkspaceFile):Promise<WorkspaceEdit>{
    const name=await this.verify(file);
    if(!workspaceText(name))throw Error('Not a text document');
    const text=await this.files.read(name);
    if(utf8Size(text)>WORKSPACE_EDIT_BYTES||/[\x00\uFFFD]/.test(text))throw Error('Not plain UTF-8');
    return {name,text,original:text};
  }
  async save(draft:WorkspaceEdit):Promise<void>{
    const name=ordinaryName(draft.name),text=draft.text,original=draft.original;
    if(!workspaceText(name)||utf8Size(text)>WORKSPACE_EDIT_BYTES||text.includes('\0'))throw Error('Invalid text document');
    await withWorkspaceMutation(this.files,async()=>{
      if(original===null){
        if((await this.files.list()).some(row=>row.name===name))throw Error('Name in use');
      }else if(await this.files.read(name)!==original)throw Error('Document changed');
      await this.files.write(name,text);
    });
  }
  async remove(file:WorkspaceFile):Promise<void>{
    await withWorkspaceMutation(this.files,async()=>this.files.remove(await this.verify(file)));
  }
  async importFiles():Promise<number>{return (await this.transfers.importFiles()).length;}
  async exportFile(file:WorkspaceFile):Promise<boolean>{return this.transfers.exportFile(await this.verify(file));}
}
