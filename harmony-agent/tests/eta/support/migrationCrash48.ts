// Exercises the transaction boundary of the ConversationDao.kt migration @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { writeFileSync } from 'node:fs';
import { RuntimeConversations } from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { SqlValue } from '../../../entry/src/main/ets/core/eta/storage/sqlConversationDatabase';
import { SqliteConversationConnection } from './sqliteConversationConnection';

// Only the isolated test process opens this temporary DB. There must be no
// graceful SQLite close, catch, finally or rollback before the next launch.
class MigrationCrash extends SqliteConversationConnection {
  private inserted=0;
  override async execute(sql:string,args:SqlValue[]=[]):Promise<void>{
    await super.execute(sql,args);
    if(sql.startsWith('INSERT INTO pang_turns')&&++this.inserted===64){
      writeFileSync(process.argv[3],String(this.inserted));
      process.kill(process.pid,'SIGKILL');
    }
  }
}
const connection=new MigrationCrash(process.argv[2]);
await new RuntimeConversations(connection).open(async()=>{throw Error('unexpected fallback');});
throw Error('migration failed to reach the injection point');
