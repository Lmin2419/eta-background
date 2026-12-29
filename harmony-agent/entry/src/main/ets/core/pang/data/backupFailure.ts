// Storage failures from EtaBackupRepository.kt / EtaBackupJsonStreams.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type BackupFailure='space'|'format'|'version'|'changed'|'size'|'read'|'write'|'image'|'collision'|'verify'|'cleanup'|'busy'|'active'|'runtime'|'persistence'|'unlock'|'crypto'|'unknown';

type StorageOperation='read'|'write'|'cleanup';
class StorageFailure extends Error{
  readonly code:string;
  constructor(reason:StorageOperation,operation:string){
    super('Local storage '+operation);
    this.code='PANG_STORAGE_'+reason.toUpperCase();
  }
}

/** Use static operation names only. Keep a quota, validation or integrity
 * failure from an inner layer instead of reporting an unrelated I/O failure. */
export function storageFailure(error:unknown,reason:StorageOperation,operation:string):Error{
  return backupFailure(error)==='unknown'?new StorageFailure(reason,operation):error as Error;
}

/** Never display a path, key, parser excerpt or a raw database error. Harmony
 * uses different codes for filesystem ENOSPC and RDB SQLITE_FULL. */
export function backupFailure(error:unknown):BackupFailure{
  if(!error||typeof error!=='object')return 'unknown';
  const value=error as {code?:string|number;errcode?:number;message?:string};
  if(value.code===13900025||value.code===13900041||value.code===14800029||
     value.code==='ENOSPC'||value.code==='EDQUOT'||value.code==='SQLITE_FULL'||
     value.errcode===13)return 'space';
  // A platform adapter and its consumer may load the module independently.
  if(value.code==='PANG_STORAGE_READ')return 'read';
  if(value.code==='PANG_STORAGE_WRITE')return 'write';
  if(value.code==='PANG_STORAGE_CLEANUP')return 'cleanup';
  if(error instanceof SyntaxError)return 'format';
  switch(value.message){
    case 'INVALID_BACKUP':case 'Invalid local JSON preview':return 'format';
    case 'BACKUP_VERSION':return 'version';
    case 'BACKUP_CHANGED':return 'changed';
    case 'BACKUP_SIZE':return 'size';
    case 'BACKUP_READ':case 'BACKUP_URI':return 'read';
    case 'BACKUP_WRITE':case 'BACKUP_TARGET':return 'write';
    case 'BACKUP_IMAGE':return 'image';
    case 'BACKUP_COLLISION':return 'collision';
    case 'BACKUP_VERIFY_FAILED':return 'verify';
    case 'BACKUP_CLEANUP_FAILED':return 'cleanup';
    case 'BACKUP_ACTIVE':return 'active';
    case 'BACKUP_RUNTIME':return 'runtime';
    case 'BACKUP_PERSISTENCE':return 'persistence';
    case 'BACKUP_BUSY':return 'busy';
    case 'BACKUP_UNLOCK':return 'unlock';
    case 'BACKUP_CRYPTO_UNAVAILABLE':return 'crypto';
    default:return 'unknown';
  }
}
