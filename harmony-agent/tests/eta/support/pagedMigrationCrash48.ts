// File-backed crash tests for the paged ConversationDao.kt migration @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { writeFileSync } from 'node:fs';
import { RuntimeConversations } from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { SqlValue, SqlRow } from '../../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { SqliteConversationConnection } from './sqliteConversationConnection';

const [database,report,point]=process.argv.slice(2);
class PagedMigrationCrash extends SqliteConversationConnection {
  private inserted=0;
  private activated=false;
  queryCommitted(_sql:string,_args:SqlValue[]):SqlRow[]{
    throw Error('A staged view must not request committed bodies during migration');
  }
  private checkpoint(at:string):void{
    if(at!==point)return;
    writeFileSync(report,JSON.stringify({at,inserted:this.inserted,activated:this.activated}));
    // No SQL shutdown, cleanup handler or explicit rollback before the next open.
    process.kill(process.pid,'SIGKILL');
  }
  override async execute(sql:string,args:SqlValue[]=[]):Promise<void>{
    await super.execute(sql,args);
    if(sql.startsWith('INSERT INTO pang_turns')&&++this.inserted===64)this.checkpoint('during-write');
    if(sql.startsWith('INSERT OR REPLACE INTO documents')&&args[0]==='pang_eta_active_v1'){
      this.activated=true;
      this.checkpoint('before-commit');
    }
  }
  override async commit():Promise<void>{
    await super.commit();
    if(this.activated)this.checkpoint('after-commit');
  }
}
const connection=new PagedMigrationCrash(database);
await new RuntimeConversations(connection).open(async()=>{throw Error('unexpected fallback');});
throw Error('paged migration did not reach the injection point');
