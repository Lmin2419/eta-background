import { relationalStore } from '@kit.ArkData';
import { common } from '@kit.AbilityKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { ConversationStorage, parseConversationDocument, ConversationDocument, Conversation } from '../core/conversations';
import { ConversationSqlConnection, SqlRow, SqlValue } from '../core/eta/storage/sqlConversationDatabase';
import { RuntimeConversations, readBackupPayloads } from '../core/eta/storage/runtimeConversations';
import { SystemNoticeCode } from '../core/eta/model/conversation';
import { localProjectConversationMeta } from '../core/eta/presentation/localProjects';
import { parseProfileDocument, ProfileStorage } from '../core/profiles';
import { BackupDocument } from '../core/backup';
import { backupFailure, storageFailure } from '../core/pang/data/backupFailure';
import { RestoreRows } from '../core/pang/data/androidBackup';
import { RestoreSql, swapBackupRows } from '../core/pang/data/restoreRows';
import { TaskDocument } from '../core/runtime';


function closeResult(result:relationalStore.ResultSet):void{
  try{result.close();}
  catch(error){throw storageFailure(error,'cleanup','close cursor');}
}

// A false cursor step need not mean "no record". Counted RDB queries also
// report how many rows the cursor should have delivered before it stopped.
function verifyRows(result:relationalStore.ResultSet,read:number):void{
  const count=result.rowCount;
  if(count!==undefined&&count!==read)throw Error('数据库返回的记录不完整');
}

async function legacyDocument(path:string):Promise<string|undefined>{
  try{
    if(!await fs.access(path))return undefined;
    const raw=await fs.readText(path);
    if(!raw)throw Error('旧版文件内容为空');
    return raw;
  }
  catch(error){throw storageFailure(error,'read','read legacy document');}
}

class HarmonyConversationConnection implements ConversationSqlConnection {
  private db:relationalStore.RdbStore;
  constructor(db:relationalStore.RdbStore){this.db=db;}
  // A WAL query made on the pool can see a different snapshot. Keep the
  // verification queries and temporary backup tables on the same transaction.
  private transaction:relationalStore.Transaction|undefined;
  async begin():Promise<void>{
    if(this.transaction)throw Error('会话事务尚未完成');
    try{this.transaction=await this.db.createTransaction();}
    catch(error){throw storageFailure(error,'write','begin');}
  }
  async commit():Promise<void>{
    if(!this.transaction)throw Error('没有可提交的会话事务');
    // Leave a failed commit available to the caller for rollback.
    try{await this.transaction.commit();}
    catch(error){throw storageFailure(error,'write','commit');}
    this.transaction=undefined;
  }
  async rollback():Promise<void>{
    if(!this.transaction)throw Error('没有可回滚的会话事务');
    try{await this.transaction.rollback();}
    catch(error){throw storageFailure(error,'cleanup','rollback');}
    finally{this.transaction=undefined;}
  }
  async execute(sql:string,args:SqlValue[]=[]):Promise<void>{
    try{
      if(this.transaction)await this.transaction.execute(sql,args);
      else await this.db.execute(sql,args);
    }catch(error){throw storageFailure(error,'write','execute statement');}
  }
  async query(sql:string,args:SqlValue[]=[]):Promise<SqlRow[]>{
    // PRAGMA foreign_keys is connection-local. Use the same writer as the
    // corresponding PRAGMA foreign_keys=ON outside a transaction.
    let result:relationalStore.ResultSet;
    try{
      if(!this.transaction&&sql==='PRAGMA foreign_keys'){
        const row:SqlRow={foreign_keys:Number(await this.db.execute(sql))};
        return [row];
      }
      result=this.transaction?await this.transaction.querySql(sql,args):await this.db.querySql(sql,args);
    }catch(error){throw storageFailure(error,'read','query');}
    return this.rows(result);
  }
  readonly backgroundReads:boolean=true;
  async queryCommitted(sql:string,args:SqlValue[]):Promise<SqlRow[]>{
    // A projected page belongs to the last committed WAL snapshot. Do not
    // observe a temporary replacement or an unfinished writer transaction.
    let result:relationalStore.ResultSet;
    try{result=await this.db.querySql(sql,args);}
    catch(error){throw storageFailure(error,'read','query committed page');}
    return this.rows(result);
  }
  private rows(result:relationalStore.ResultSet):SqlRow[]{
    try{
      const rows:SqlRow[]=[];
      const names=result.columnNames;
      while(result.goToNextRow()){
        const row:Record<string,SqlValue>={};
        for(let i=0;i<names.length;i++){
          const value=result.getValue(i);
          if(typeof value==='string'||typeof value==='number'||value===null)row[names[i]]=value as SqlValue;
          else throw Error('会话数据库列类型无效');
        }
        rows.push(row);
      }
      verifyRows(result,rows.length);
      return rows;
    }catch(error){throw storageFailure(error,'read','read row');}
    finally{closeResult(result);}
  }
}

/** One connection and serial transaction owner for all durable documents. */
// 开始、提交、回滚由外面那个 RDB 事务负责，这里只管在同一条连接上执行。
class TransactionRestoreSql implements RestoreSql {
  replaced:boolean=false;
  private db:HarmonyConversationConnection;private replace:(doc:ConversationDocument)=>Promise<void>;
  constructor(db:HarmonyConversationConnection,replace:(doc:ConversationDocument)=>Promise<void>){this.db=db;this.replace=replace;}
  begin():void{}
  finish():void{}
  abort():void{}
  async replaceConversations(doc:ConversationDocument):Promise<void>{await this.replace(doc);this.replaced=true;}
  run(sql:string,values:string[]):Promise<void>{return this.db.execute(sql,values);}
  rows(sql:string):Promise<Map<string,string>>{return readBackupPayloads(this.db,sql);}
}

export class RuntimeDatabase {
  private connection:Promise<relationalStore.RdbStore>|undefined;
  private tail:Promise<void>=Promise.resolve();
  private writerConnection:HarmonyConversationConnection|undefined;
  private async writer():Promise<HarmonyConversationConnection>{
    if(!this.writerConnection)this.writerConnection=new HarmonyConversationConnection(await this.database());
    return this.writerConnection;
  }
  private eta:RuntimeConversations|undefined;
  private async conversationStore():Promise<RuntimeConversations>{
    if(!this.eta)this.eta=new RuntimeConversations(await this.writer());
    return this.eta;
  }
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private async database():Promise<relationalStore.RdbStore>{
    if(!this.connection)this.connection=this.open().catch((e:Error):never=>{this.connection=undefined;throw e;});return this.connection;
  }
  private async open():Promise<relationalStore.RdbStore>{
    let db:relationalStore.RdbStore;
    try{db=await relationalStore.getRdbStore(this.context,{name:'assistant.db',securityLevel:relationalStore.SecurityLevel.S1});}
    catch(error){throw storageFailure(error,'read','open database');}
    try{
      await db.executeSql('CREATE TABLE IF NOT EXISTS documents (id TEXT PRIMARY KEY, payload TEXT NOT NULL)');
      await db.executeSql('CREATE TABLE IF NOT EXISTS conversations (id TEXT PRIMARY KEY, payload TEXT NOT NULL)');
      await db.executeSql('CREATE TABLE IF NOT EXISTS task_events (run_id TEXT, seq INTEGER, state TEXT, phase TEXT, reason TEXT, at INTEGER, PRIMARY KEY(run_id,seq))');
      return db;
    }catch(error){
      try{await db.close();}
      catch(cleanup){throw storageFailure(cleanup,'cleanup','close after schema setup');}
      throw storageFailure(error,'write','schema');
    }
  }
  serial<T>(fn:()=>Promise<T>):Promise<T>{const p=this.tail.then(fn);this.tail=p.then(()=>{},()=>{});return p;}
  read(key:string):Promise<string>{return this.serial(()=>this.readUnlocked(key));}
  private readUnlocked(key:string):Promise<string>{return this.readPayload(key,false);}
  private async readPayload(key:string,chat:boolean):Promise<string>{
    // RDB cursors have a per-row size limit. Use SQLite character offsets,
    // including for a long unsent draft or a retained 0.9 conversation.
    const db=await this.database(),table=chat?'conversations':'documents';
    const parts:string[]=[];
    let total=0;
    for(let offset=1;;offset+=16384){
      let rows:relationalStore.ResultSet;
      try{rows=await db.querySql('SELECT substr(payload,?,16384),length(payload) FROM '+table+' WHERE id=?',[offset,key]);}
      catch(error){throw storageFailure(error,'read','query document');}
      try{
        const found=rows.goToFirstRow();
        verifyRows(rows,found?1:0);
        if(!found){
          if(offset===1&&!chat)return '';
          throw Error('会话记录不完整');
        }
        const part=rows.getString(0),length=rows.getLong(1);
        // SQLite length/substr count code points, including a supplementary
        // character as one, whereas JS string.length counts UTF-16 code units.
        if(!Number.isSafeInteger(length)||length<offset||(offset>1&&total!==length)||
          Array.from(part).length!==Math.min(16384,length-offset+1))throw Error('数据库文档分段不完整');
        total=length;
        parts.push(part);
        if(offset+16384>total)return parts.join('');
      }catch(error){throw storageFailure(error,'read','read document');}
      finally{closeResult(rows);}
    }
  }
  /** 提交要等磁盘写完。这里用的事务在后台线程里提交，磁盘慢的时候界面不会跟着停住。 */
  private async documentTransaction(work:(db:HarmonyConversationConnection)=>Promise<void>):Promise<void>{
    const db=await this.writer();
    await db.begin();
    try{
      await work(db);
      await db.commit();
    }catch(error){
      // SQLITE_FULL may have rolled back before we can explicitly abort.
      try{await db.rollback();}
      catch(cleanup){
        if(backupFailure(error)!=='space')throw storageFailure(cleanup,'cleanup','rollback document transaction');
      }
      throw storageFailure(error,'write','write document');
    }
  }
  async write(key:string,raw:string):Promise<void>{return this.serial(async()=>{
    await this.documentTransaction(async(db:HarmonyConversationConnection):Promise<void>=>{
      await db.execute('INSERT OR REPLACE INTO documents(id,payload) VALUES(?,?)',[key,raw]);
      if(key==='tasks'){
        const tasks=(JSON.parse(raw) as TaskDocument).tasks;
        for(const t of tasks)await db.execute('INSERT OR IGNORE INTO task_events(run_id,seq,state,phase,reason,at) VALUES(?,?,?,?,?,?)',[t.id,t.seq,t.state,t.phase,t.reason,t.updatedAt]);
      }
    });
  });}
  applyAndroidRows(rows:RestoreRows):Promise<void>{
    return this.serial(async()=>{
      const db=await this.writer(),store=await this.conversationStore();
      await store.prepare();
      const adapter=new TransactionRestoreSql(db,(doc:ConversationDocument):Promise<void>=>store.replaceInTransaction(doc));
      await db.begin();
      try{
        await swapBackupRows(adapter,rows);
        if(!adapter.replaced)await store.replaceInTransaction(rows.chats);
        const indexed=await store.stagedView(rows.chats);
        await db.commit();
        rows.chats.conversations=indexed.conversations;
      }catch(e){
        try{await db.rollback();}
        catch(_){if(backupFailure(e)!=='space')throw Error('BACKUP_CLEANUP_FAILED');}
        throw e as Error;
      }
    });
  }
  async restore(backup:BackupDocument,workspaceRoot:string,nextNotificationId:number):Promise<void>{return this.serial(async()=>{
    const db=await this.writer(),store=await this.conversationStore();
    await store.prepare();
    await db.begin();
    try{
      await store.replaceInTransaction(backup.conversations);
      const docs:Map<string,string>=new Map();
      docs.set('profiles',JSON.stringify(backup.profiles));docs.set('extensions',JSON.stringify(backup.extensions));docs.set('workspace_root',workspaceRoot);
      docs.set('settings',JSON.stringify(backup.settings||{}));docs.set('drafts',JSON.stringify({version:1,messages:backup.editors||[],providers:[]}));docs.set('tasks',JSON.stringify({version:1,nextNotificationId,tasks:[]}));
      for(const key of docs.keys())await db.execute('INSERT OR REPLACE INTO documents(id,payload) VALUES(?,?)',[key,docs.get(key)||'']);
      await db.execute('DELETE FROM task_events');await db.commit();
    }catch(error){
      try{await db.rollback();}
      catch(cleanup){
        if(backupFailure(error)!=='space')throw storageFailure(cleanup,'cleanup','rollback restore');
      }
      throw error as Error;
    }
  });}
  readConversationDocument(filesDir:string):Promise<ConversationDocument>{
    return this.serial(async()=>{
      const store=await this.conversationStore();
      return store.open(async():Promise<string>=>{
        const legacy=await this.readConversationsUnlocked();
        if(legacy)return legacy;
        const file=filesDir+'/conversations.json';
        return await legacyDocument(file)||'';
      });
    });
  }
  writeChanges(before:ConversationDocument,after:ConversationDocument):Promise<void>{
    return this.serial(async()=>{
      const store=await this.conversationStore();
      await store.save(before,after,(raw:string):Promise<void>=>this.writeConversationsUnlocked(raw));
    });
  }
  searchMessages(query:string,codes:SystemNoticeCode[],check:()=>void):Promise<Set<string>|null>{
    return this.serial(async()=>{
      const store=await this.conversationStore();
      return store.search(query,codes,check);
    });
  }
  private async conversationIds(ordered:boolean):Promise<string[]>{
    const db=await this.database(),ids:string[]=[];
    let rows:relationalStore.ResultSet;
    try{rows=await db.querySql(ordered?'SELECT id FROM conversations ORDER BY rowid':'SELECT id FROM conversations');}
    catch(error){throw storageFailure(error,'read','query conversation IDs');}
    try{
      while(rows.goToNextRow())ids.push(rows.getString(0));
      verifyRows(rows,ids.length);
      return ids;
    }catch(error){throw storageFailure(error,'read','read conversation IDs');}
    finally{closeResult(rows);}
  }
  private async readConversationsUnlocked():Promise<string>{
    const meta=await this.readUnlocked('conversation_meta');
    if(!meta){
      const existing=await (await this.writer()).query('SELECT id FROM conversations LIMIT 1');
      if(existing.length)throw storageFailure(Error('旧会话目录缺失'),'read','missing conversation metadata');
      return '';
    }
    const document=JSON.parse(meta) as ConversationDocument;
    document.conversations=[];
    const ids=await this.conversationIds(true);
    for(const id of ids){
      const chat=JSON.parse(await this.readPayload(id,true)) as Conversation;
      if(chat.id!==id)throw Error('会话标识不匹配，原记录已保留');
      document.conversations.push(chat);
    }
    return JSON.stringify(document);
  }
  private async writeConversationsUnlocked(raw:string):Promise<void>{
    const document=parseConversationDocument(raw);
    const existing=new Set<string>(await this.conversationIds(false));
    await this.documentTransaction(async(db:HarmonyConversationConnection):Promise<void>=>{
      for(const c of document.conversations){const payload=JSON.stringify(c);if(!existing.has(c.id)||await this.readPayload(c.id,true)!==payload)await db.execute('INSERT OR REPLACE INTO conversations(id,payload) VALUES(?,?)',[c.id,payload]);existing.delete(c.id);}
      for(const id of existing.keys())await db.execute('DELETE FROM conversations WHERE id=?',[id]);
      await db.execute('INSERT OR REPLACE INTO documents(id,payload) VALUES(?,?)',['conversation_meta',localProjectConversationMeta(document)]);
    });
  }
}

export class DatabaseDocumentStorage implements ConversationStorage {
  private db:RuntimeDatabase;private key:string;
  constructor(db:RuntimeDatabase,key:string){this.db=db;this.key=key;}
  read():Promise<string>{return this.db.read(this.key);}
  write(raw:string):Promise<void>{return this.db.write(this.key,raw);}
}
export class DatabaseConversationStorage implements ConversationStorage {
  private db:RuntimeDatabase;private filesDir:string;
  constructor(db:RuntimeDatabase,filesDir:string){this.db=db;this.filesDir=filesDir;}
  readDocument():Promise<ConversationDocument>{return this.db.readConversationDocument(this.filesDir);}
  writeChanges(before:ConversationDocument,after:ConversationDocument):Promise<void>{return this.db.writeChanges(before,after);}
  searchMessages(query:string,codes:SystemNoticeCode[],check:()=>void):Promise<Set<string>|null>{
    return this.db.searchMessages(query,codes,check);
  }
  async read():Promise<string>{return JSON.stringify(await this.readDocument());}
  async write(raw:string):Promise<void>{
    const after=parseConversationDocument(raw);
    await this.writeChanges(await this.readDocument(),after);
  }
}

export class DatabaseProfileStorage implements ProfileStorage {
  private db:RuntimeDatabase;private filesDir:string;
  constructor(db:RuntimeDatabase,filesDir:string){this.db=db;this.filesDir=filesDir;}
  async read():Promise<string>{
    const current=await this.db.read('profiles');
    if(current)return current;
    const path=this.filesDir+'/model-profiles.json';
    const raw=await legacyDocument(path);
    if(raw===undefined)return '';
    parseProfileDocument(raw);
    await this.db.write('profiles',raw);
    return raw;
  }
  write(raw:string):Promise<void>{parseProfileDocument(raw);return this.db.write('profiles',raw);}
}
