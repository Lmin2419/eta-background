// Storage failures from EtaBackupRepository.kt / EtaBackupJsonStreams.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type BackupFailure='space'|'format'|'version'|'changed'|'size'|'read'|'write'|'image'|'collision'|'verify'|'cleanup'|'busy'|'unlock'|'unknown';

/** Never display a path, key, parser excerpt or a raw database error. Harmony
 * uses different codes for filesystem ENOSPC and RDB SQLITE_FULL. */
export function backupFailure(error:unknown):BackupFailure{
  if(!error||typeof error!=='object')return 'unknown';
  const value=error as {code?:string|number;errcode?:number;message?:string};
  if(value.code===13900025||value.code===13900041||value.code===14800029||
     value.code==='ENOSPC'||value.code==='EDQUOT'||value.code==='SQLITE_FULL'||
     value.errcode===13)return 'space';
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
    case 'BACKUP_BUSY':return 'busy';
    case 'BACKUP_UNLOCK':return 'unlock';
    default:return 'unknown';
  }
}
