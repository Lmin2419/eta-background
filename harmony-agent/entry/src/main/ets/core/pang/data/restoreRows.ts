// Harmony RDB equivalent of EtaBackupRepository.import @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { localProjectConversationMeta } from '../../eta/presentation/localProjects';
import { emptyChildDocument } from '../tools/subagents';
import { ConversationDocument } from '../../conversations';
import { backupFailure } from './backupFailure';
import { RestoreRows } from './androidBackup';

export interface RestoreSql {
  begin():void;
  run(sql:string,values:string[]):Promise<void>;
  rows(sql:string):Promise<Map<string,string>>;
  // Executed on the same connection, before finish. Owns snapshot, replacement
  // and verification for the Android message / checkpoint / chunk tables.
  replaceConversations?(doc:ConversationDocument):Promise<void>;
  finish():void;
  abort():void;
}
function verify(expected:Map<string,string>,actual:Map<string,string>):void {
  if(expected.size!==actual.size)throw Error('BACKUP_VERIFY_FAILED');
  for(const [id,payload] of expected)if(actual.get(id)!==payload)throw Error('BACKUP_VERIFY_FAILED');
}

// The retained previous snapshot and both destination tables participate in the
// same transaction. A crash at any point rolls back to the original state.
export async function swapBackupRows(db:RestoreSql,rows:RestoreRows):Promise<void>{
  const docs=new Map<string,string>(),chats=new Map<string,string>();
  const tables=db.replaceConversations?['documents']:['documents','conversations'];
  if(!db.replaceConversations)docs.set('conversation_meta',localProjectConversationMeta(rows.chats));
  docs.set('profiles',rows.profiles);
  const children=emptyChildDocument();
  if(rows.subagents)children.settings={...rows.subagents,enabled:false};
  docs.set('subagent_sessions',JSON.stringify(children));
  if(!rows.preserveMemory)docs.set('eta_memory_md',rows.memory);
  docs.set('drafts',JSON.stringify({version:1,messages:[],providers:[]}));
  if(rows.roles!==undefined)docs.set('pang_local_role_library_v1',rows.roles);
  if(!db.replaceConversations)for(const chat of rows.chats.conversations)chats.set(chat.id,JSON.stringify(chat));
  const scope=' WHERE id IN ('+Array.from(docs.keys()).map(key=>"'"+key+"'").join(',')+')';
  db.begin();
  try{
    for(const table of tables){
      const condition=table==='documents'?scope:'';
      await db.run('CREATE TABLE IF NOT EXISTS backup_previous_'+table+' (id TEXT PRIMARY KEY, payload TEXT NOT NULL)',[]);
      await db.run('DELETE FROM backup_previous_'+table,[]);
      await db.run('INSERT INTO backup_previous_'+table+' SELECT id,payload FROM '+table+condition,[]);
      verify(await db.rows('SELECT id,payload FROM '+table+condition),await db.rows('SELECT id,payload FROM backup_previous_'+table));
    }
    for(const table of tables){
      const expected=table==='documents'?docs:chats;
      await db.run('CREATE TEMP TABLE backup_stage_'+table+' (id TEXT PRIMARY KEY, payload TEXT NOT NULL)',[]);
      for(const [id,payload] of expected)await db.run('INSERT INTO backup_stage_'+table+' VALUES(?,?)',[id,payload]);
      verify(expected,await db.rows('SELECT id,payload FROM backup_stage_'+table));
    }
    for(const table of tables){
      const condition=table==='documents'?scope:'';
      await db.run('DELETE FROM '+table+condition,[]);
      await db.run('INSERT INTO '+table+' SELECT id,payload FROM backup_stage_'+table,[]);
      verify(table==='documents'?docs:chats,await db.rows('SELECT id,payload FROM '+table+condition));
      await db.run('DROP TABLE backup_stage_'+table,[]);
    }
    if(db.replaceConversations)await db.replaceConversations(rows.chats);
    db.finish();
  }catch(error){
    // SQLite can auto-rollback on SQLITE_FULL. A subsequent ROLLBACK must
    // not replace the actionable error with 'no transaction is active'.
    try{db.abort();}catch(_){if(backupFailure(error)!=='space')throw Error('BACKUP_CLEANUP_FAILED');}
    throw error;
  }
}
