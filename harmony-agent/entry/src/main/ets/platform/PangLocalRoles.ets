// Only a fixed document key in the existing local RuntimeDatabase. No new schema.
import { PangLocalRoleRepository } from '../core/role/localRoleLibrary';
import { RuntimeDatabase, DatabaseDocumentStorage } from './RuntimeStorage';
export function createPangLocalRoleRepository(db:RuntimeDatabase,uuid:()=>string):PangLocalRoleRepository {
  return new PangLocalRoleRepository(new DatabaseDocumentStorage(db,'pang_local_role_library_v1'),uuid);
}
