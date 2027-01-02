// Adapted from ReferenceCatalog.kt, ReferenceTurn.kt and DocumentShelf.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { AttachmentShelf } from '../media/chatAttachments';
import type { FoundationDependencies } from '../../foundation/controller';
import { referenceDirectory } from './referenceCatalog53';
import { projectRelativePath } from '../library/projectDirectory';

/** The model receives opaque run-local attachment keys. The native reader only sees a
 * short-lived private copy after project grant and path checks, even on subsequent pages. */
export function projectReader(ports:FoundationDependencies,shelf:AttachmentShelf,owner:string,projects:Map<string,string>):AttachmentShelf{
  if(!projects.size)return shelf;
  return {
    select:(id,kind,directory)=>shelf.select(id,kind,directory),
    thumbnail:(id,key)=>shelf.thumbnail(id,key),
    remove:(id,key)=>shelf.remove(id,key),
    async read(id,key,offset,budget,limit,query){
      const path=projects.get(key);
      if(!path)return shelf.read(id,key,offset,budget,limit,query);
      const root=referenceDirectory(ports,id);
      if(id!==owner||!shelf.receive||!projectRelativePath(root,path)||!await ports.projectDirectory?.readable?.(root,path))throw Error('Project file unavailable');
      const temporary=await shelf.receive(id,[{uri:path,image:false}]);
      try{
        if(temporary.length!==1||referenceDirectory(ports,id)!==root)throw Error('Project file unavailable');
        const page=await shelf.read(id,temporary[0],offset,budget,limit,query);
        if(referenceDirectory(ports,id)!==root)throw Error('Project file unavailable');
        return page;
      }finally{
        for(const item of temporary)await shelf.remove(id,item);
      }
    }
  };
}
